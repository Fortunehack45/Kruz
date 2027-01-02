import React, { useEffect, useRef } from 'react';
import {
  CUSTOM_EMOJI_TOKEN_RE,
  getCachedEmojiById,
  requestEmojiById,
  useCustomEmojis,
} from '../services/customEmojiStore';

interface RichEmojiInputProps {
  value: string;
  onChange: (next: string) => void;
  placeholder?: string;
  singleLine?: boolean;
  maxLength?: number;
  className?: string;
  style?: React.CSSProperties;
  ariaLabel?: string;
  disabled?: boolean;
  onKeyDown?: (e: React.KeyboardEvent<HTMLDivElement>) => void;
  onFocus?: () => void;
  onBlur?: () => void;
  inputRef?: React.RefCallback<HTMLDivElement> | React.MutableRefObject<HTMLDivElement | null>;
}

function serializeEditable(root: HTMLElement): string {
  const parts: string[] = [];
  const walk = (node: Node) => {
    if (node.nodeType === Node.TEXT_NODE) {
      parts.push(node.nodeValue || '');
      return;
    }
    if (node.nodeType === Node.ELEMENT_NODE) {
      const el = node as HTMLElement;
      const tok = el.getAttribute('data-kruz-emoji-token');
      if (tok) {
        parts.push(tok);
        return;
      }
      if (el.tagName === 'BR') {
        parts.push('\n');
        return;
      }
      const isBlock = el !== root && (el.tagName === 'DIV' || el.tagName === 'P');
      if (isBlock && parts.length > 0 && !parts[parts.length - 1].endsWith('\n')) {
        parts.push('\n');
      }
      el.childNodes.forEach(walk);
    }
  };
  root.childNodes.forEach(walk);
  return parts.join('').replace(/\u00a0/g, ' ');
}

function renderRawIntoEditable(root: HTMLElement, raw: string) {
  const frag = document.createDocumentFragment();
  const re = new RegExp(CUSTOM_EMOJI_TOKEN_RE.source, 'gi');
  let cursor = 0;
  let m: RegExpExecArray | null;
  while ((m = re.exec(raw)) !== null) {
    if (m.index > cursor) {
      const chunk = raw.slice(cursor, m.index);
      const lines = chunk.split('\n');
      lines.forEach((line, idx) => {
        if (idx > 0) frag.appendChild(document.createElement('br'));
        if (line) frag.appendChild(document.createTextNode(line));
      });
    }
    const token = m[0];
    const code = m[2];
    const id = m[3];
    const found = getCachedEmojiById(id);
    if (!found) requestEmojiById(id);
    if (found?.imageUrl) {
      const img = document.createElement('img');
      img.src = found.imageUrl;
      img.alt = code;
      img.title = code;
      img.className = 'kruz-inline-emoji';
      img.contentEditable = 'false';
      img.setAttribute('data-kruz-emoji-token', token);
      img.draggable = false;
      frag.appendChild(img);
    } else {
      const span = document.createElement('span');
      span.className = 'kruz-inline-emoji';
      span.contentEditable = 'false';
      span.setAttribute('data-kruz-emoji-token', token);
      span.textContent = `:${code}:`;
      span.style.fontSize = '11px';
      span.style.color = 'var(--ink-muted)';
      span.style.width = 'auto';
      frag.appendChild(span);
    }
    cursor = m.index + token.length;
  }
  if (cursor < raw.length) {
    const tail = raw.slice(cursor);
    const lines = tail.split('\n');
    lines.forEach((line, idx) => {
      if (idx > 0) frag.appendChild(document.createElement('br'));
      if (line) frag.appendChild(document.createTextNode(line));
    });
  }
  root.innerHTML = '';
  root.appendChild(frag);
}

function placeCaretAtEnd(root: HTMLElement) {
  try {
    const sel = window.getSelection();
    if (!sel) return;
    const range = document.createRange();
    range.selectNodeContents(root);
    range.collapse(false);
    sel.removeAllRanges();
    sel.addRange(range);
  } catch {}
}

/**
 * contentEditable rich composer that renders custom emoji tokens (<a:name:uuid>)
 * inline as static or animated emoji images so raw markup never appears while typing.
 */
export function RichEmojiInput({
  value,
  onChange,
  placeholder = '',
  singleLine = false,
  maxLength,
  className = '',
  style,
  ariaLabel,
  disabled = false,
  onKeyDown,
  onFocus,
  onBlur,
  inputRef,
}: RichEmojiInputProps) {
  const ref = useRef<HTMLDivElement | null>(null);
  const lastRawRef = useRef<string>('');
  const emojisState = useCustomEmojis();

  // Sync external value changes (clear on send, emoji/mention pick, draft restore)
  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    if (value !== lastRawRef.current) {
      const hadFocus = document.activeElement === el;
      renderRawIntoEditable(el, value || '');
      lastRawRef.current = value || '';
      if (hadFocus) placeCaretAtEnd(el);
    }
  }, [value]);

  // Refresh inline emoji images once async emoji metadata arrives
  useEffect(() => {
    const el = ref.current;
    if (!el || !value) return;
    if (!CUSTOM_EMOJI_TOKEN_RE.test(value)) return;
    CUSTOM_EMOJI_TOKEN_RE.lastIndex = 0;
    const hasMissingImg = el.querySelectorAll('span[data-kruz-emoji-token]').length > 0;
    if (hasMissingImg) {
      const hadFocus = document.activeElement === el;
      renderRawIntoEditable(el, value);
      if (hadFocus) placeCaretAtEnd(el);
    }
  }, [emojisState.all.length, value]);

  const handleInput = () => {
    const el = ref.current;
    if (!el) return;
    let raw = serializeEditable(el);
    if (singleLine) raw = raw.replace(/\n+/g, ' ');
    if (maxLength && raw.length > maxLength) {
      raw = raw.slice(0, maxLength);
      renderRawIntoEditable(el, raw);
      placeCaretAtEnd(el);
    }
    lastRawRef.current = raw;
    onChange(raw);
  };

  const handlePaste = (e: React.ClipboardEvent<HTMLDivElement>) => {
    e.preventDefault();
    const txt = e.clipboardData.getData('text/plain');
    const clean = singleLine ? txt.replace(/\n+/g, ' ') : txt;
    document.execCommand('insertText', false, clean);
  };

  return (
    <div
      ref={(node) => {
        ref.current = node;
        if (typeof inputRef === 'function') inputRef(node);
        else if (inputRef) inputRef.current = node;
      }}
      role="textbox"
      aria-label={ariaLabel || placeholder}
      aria-multiline={!singleLine}
      contentEditable={!disabled}
      suppressContentEditableWarning
      data-placeholder={placeholder}
      className={`kruz-rich-emoji-input ${className}`.trim()}
      onInput={handleInput}
      onPaste={handlePaste}
      onFocus={onFocus}
      onBlur={onBlur}
      onKeyDown={(e) => {
        if (singleLine && e.key === 'Enter' && !e.shiftKey) {
          onKeyDown?.(e);
          if (!e.defaultPrevented) e.preventDefault();
          return;
        }
        onKeyDown?.(e);
      }}
      style={{
        minHeight: singleLine ? 22 : 44,
        cursor: disabled ? 'default' : 'text',
        ...style,
      }}
    />
  );
}
