import { type CSSProperties, useEffect, useState } from 'react';

const CDN_PRIMARY = 'https://cdn.jsdelivr.net/npm/emoji-datasource-apple@15.1.2/img/apple/64/';
const CDN_FALLBACK = 'https://unpkg.com/emoji-datasource-apple@15.1.2/img/apple/64/';

export function emojiToAppleCodepoint(emoji: string): string {
  const parts: string[] = [];
  for (const ch of Array.from(emoji)) {
    const cp = ch.codePointAt(0);
    if (cp !== undefined) parts.push(cp.toString(16).padStart(4, '0'));
  }
  return parts.join('-');
}

function buildEmojiRegex(): RegExp {
  try {
    return new RegExp('\\p{RGI_Emoji}', 'gu');
  } catch {
    return /(?:[\u{1F1E6}-\u{1F1FF}]{2}|[0-9#*]\uFE0F?\u20E3|\p{Extended_Pictographic}(?:\uFE0F|[\u{1F3FB}-\u{1F3FF}])?(?:\u200D\p{Extended_Pictographic}(?:\uFE0F|[\u{1F3FB}-\u{1F3FF}])?)*)/gu;
  }
}

const UNICODE_EMOJI_RE = buildEmojiRegex();

export function splitTextWithUnicodeEmojis(text: string): Array<{ type: 'text' | 'emoji'; value: string }> {
  if (!text) return [];
  const out: Array<{ type: 'text' | 'emoji'; value: string }> = [];
  UNICODE_EMOJI_RE.lastIndex = 0;
  let lastIdx = 0;
  let m: RegExpExecArray | null;
  while ((m = UNICODE_EMOJI_RE.exec(text)) !== null) {
    if (m.index > lastIdx) {
      out.push({ type: 'text', value: text.slice(lastIdx, m.index) });
    }
    out.push({ type: 'emoji', value: m[0] });
    lastIdx = m.index + m[0].length;
    if (m[0].length === 0) UNICODE_EMOJI_RE.lastIndex += 1;
  }
  if (lastIdx < text.length) {
    out.push({ type: 'text', value: text.slice(lastIdx) });
  }
  return out;
}

export function AppleEmoji({
  emoji,
  size = 20,
  className,
  style,
}: {
  emoji: string;
  size?: number;
  className?: string;
  style?: CSSProperties;
}) {
  const code = emojiToAppleCodepoint(emoji);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    setAttempt(0);
  }, [code]);

  const candidates = (() => {
    if (!code) return [];
    const list = [`${CDN_PRIMARY}${code}.png`];
    if (code.includes('-fe0f')) {
      list.push(`${CDN_PRIMARY}${code.replace(/-fe0f/g, '')}.png`);
    } else if (!code.includes('-')) {
      list.push(`${CDN_PRIMARY}${code}-fe0f.png`);
    }
    list.push(`${CDN_FALLBACK}${code}.png`);
    return list;
  })();

  if (attempt >= candidates.length) {
    return (
      <span
        className={className}
        style={{
          fontSize: Math.round(size * 0.85),
          lineHeight: 1,
          display: 'inline-block',
          verticalAlign: 'middle',
          ...style,
        }}
      >
        {emoji}
      </span>
    );
  }

  return (
    <img
      src={candidates[attempt]}
      alt={emoji}
      loading="lazy"
      decoding="async"
      draggable={false}
      onError={() => setAttempt((prev) => prev + 1)}
      className={className}
      style={{
        width: size,
        height: size,
        display: 'inline-block',
        objectFit: 'contain',
        verticalAlign: size >= 32 ? 'middle' : '-0.2em',
        margin: size >= 32 ? '0 2px' : '0 0.06em',
        userSelect: 'none',
        ...style,
      }}
    />
  );
}
