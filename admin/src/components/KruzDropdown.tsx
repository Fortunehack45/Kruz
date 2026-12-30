import React, { useEffect, useRef, useState } from 'react';
import { CaretDown, Check, DotsThreeVertical, MagnifyingGlass } from '@phosphor-icons/react';

export interface SelectOption {
  value: string;
  label: string;
  description?: string;
  dotColor?: string;
}

interface KruzSelectProps {
  value: string;
  options: SelectOption[];
  onChange: (value: string) => void;
  placeholder?: string;
  ariaLabel?: string;
  searchable?: boolean;
  compact?: boolean;
  className?: string;
  disabled?: boolean;
}

export function KruzSelect({
  value,
  options,
  onChange,
  placeholder = 'Select...',
  ariaLabel,
  searchable = false,
  compact = false,
  className = '',
  disabled = false,
}: KruzSelectProps) {
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState('');
  const [activeIdx, setActiveIdx] = useState(0);
  const rootRef = useRef<HTMLDivElement>(null);
  const searchRef = useRef<HTMLInputElement>(null);

  const selected = options.find((o) => o.value === value);
  const filtered = searchable && query.trim()
    ? options.filter((o) =>
        `${o.label} ${o.description || ''}`.toLowerCase().includes(query.trim().toLowerCase()),
      )
    : options;

  useEffect(() => {
    if (!open) return;
    setQuery('');
    const idx = options.findIndex((o) => o.value === value);
    setActiveIdx(idx >= 0 ? idx : 0);
    if (searchable) {
      window.setTimeout(() => searchRef.current?.focus(), 20);
    }
    const onDocClick = (e: MouseEvent) => {
      if (rootRef.current && !rootRef.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    const onEsc = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setOpen(false);
    };
    document.addEventListener('mousedown', onDocClick);
    document.addEventListener('keydown', onEsc);
    return () => {
      document.removeEventListener('mousedown', onDocClick);
      document.removeEventListener('keydown', onEsc);
    };
  }, [open, options, value, searchable]);

  const handleKeyDown = (e: React.KeyboardEvent) => {
    if (disabled) return;
    if (!open && (e.key === 'Enter' || e.key === ' ' || e.key === 'ArrowDown')) {
      e.preventDefault();
      setOpen(true);
      return;
    }
    if (!open) return;
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      setActiveIdx((i) => Math.min(filtered.length - 1, i + 1));
    } else if (e.key === 'ArrowUp') {
      e.preventDefault();
      setActiveIdx((i) => Math.max(0, i - 1));
    } else if (e.key === 'Enter' && filtered[activeIdx]) {
      e.preventDefault();
      onChange(filtered[activeIdx].value);
      setOpen(false);
    }
  };

  return (
    <div ref={rootRef} className={`kruz-select ${className}`}>
      <button
        type="button"
        disabled={disabled}
        aria-label={ariaLabel || placeholder}
        aria-haspopup="listbox"
        aria-expanded={open}
        onClick={() => !disabled && setOpen((v) => !v)}
        onKeyDown={handleKeyDown}
        className={`kruz-select-trigger ${compact ? 'is-compact' : ''} ${open ? 'is-open' : ''}`}
      >
        <span className="kruz-select-value">
          {selected?.dotColor && (
            <span className="kruz-select-dot" style={{ background: selected.dotColor }} />
          )}
          <span className="kruz-select-text">
            {selected ? selected.label : placeholder}
          </span>
        </span>
        <CaretDown size={compact ? 13 : 14} weight="bold" className={`kruz-select-caret ${open ? 'is-open' : ''}`} />
      </button>

      {open && (
        <div role="listbox" className="kruz-select-menu">
          {searchable && (
            <div className="kruz-select-search">
              <MagnifyingGlass size={13} />
              <input
                ref={searchRef}
                type="text"
                value={query}
                onChange={(e) => {
                  setQuery(e.target.value);
                  setActiveIdx(0);
                }}
                onKeyDown={handleKeyDown}
                placeholder="Filter..."
              />
            </div>
          )}
          <div className="kruz-select-list">
            {filtered.length === 0 ? (
              <div className="kruz-select-empty">No matching options</div>
            ) : (
              filtered.map((opt, idx) => {
                const isSelected = opt.value === value;
                const isActive = idx === activeIdx;
                return (
                  <button
                    key={opt.value}
                    type="button"
                    role="option"
                    aria-selected={isSelected}
                    onMouseEnter={() => setActiveIdx(idx)}
                    onClick={() => {
                      onChange(opt.value);
                      setOpen(false);
                    }}
                    className={`kruz-select-option ${isSelected ? 'is-selected' : ''} ${isActive ? 'is-active' : ''}`}
                  >
                    <span className="kruz-select-opt-main">
                      {opt.dotColor && (
                        <span className="kruz-select-dot" style={{ background: opt.dotColor }} />
                      )}
                      <span>
                        <span className="kruz-select-opt-label">{opt.label}</span>
                        {opt.description && (
                          <span className="kruz-select-opt-desc">{opt.description}</span>
                        )}
                      </span>
                    </span>
                    {isSelected && <Check size={14} weight="bold" />}
                  </button>
                );
              })
            )}
          </div>
        </div>
      )}
    </div>
  );
}

export interface ActionMenuItem {
  label: string;
  onClick: () => void;
  danger?: boolean;
  icon?: React.ReactNode;
  disabled?: boolean;
}

export function KruzActionMenu({
  items,
  ariaLabel = 'More actions',
  align = 'right',
}: {
  items: ActionMenuItem[];
  ariaLabel?: string;
  align?: 'left' | 'right';
}) {
  const [open, setOpen] = useState(false);
  const rootRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    const onDocClick = (e: MouseEvent) => {
      if (rootRef.current && !rootRef.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    const onEsc = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setOpen(false);
    };
    document.addEventListener('mousedown', onDocClick);
    document.addEventListener('keydown', onEsc);
    return () => {
      document.removeEventListener('mousedown', onDocClick);
      document.removeEventListener('keydown', onEsc);
    };
  }, [open]);

  return (
    <div ref={rootRef} className="kruz-menu">
      <button
        type="button"
        aria-label={ariaLabel}
        aria-haspopup="menu"
        aria-expanded={open}
        onClick={(e) => {
          e.stopPropagation();
          setOpen((v) => !v);
        }}
        className={`kruz-menu-trigger ${open ? 'is-open' : ''}`}
      >
        <DotsThreeVertical size={16} weight="bold" />
      </button>

      {open && (
        <div
          role="menu"
          className={`kruz-menu-popover ${align === 'left' ? 'is-left' : 'is-right'}`}
        >
          {items.map((item) => (
            <button
              key={item.label}
              type="button"
              role="menuitem"
              disabled={item.disabled}
              onClick={(e) => {
                e.stopPropagation();
                setOpen(false);
                item.onClick();
              }}
              className={`kruz-menu-item ${item.danger ? 'is-danger' : ''}`}
            >
              {item.icon}
              <span>{item.label}</span>
            </button>
          ))}
        </div>
      )}
    </div>
  );
}
