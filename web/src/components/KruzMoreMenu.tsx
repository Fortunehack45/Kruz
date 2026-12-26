import { useState, type ReactNode } from 'react';
import { DotsThree } from '@phosphor-icons/react';

export interface KruzMenuAction {
  label: string;
  icon: ReactNode;
  destructive?: boolean;
  onClick: () => void;
}

interface KruzMoreMenuProps {
  items: KruzMenuAction[];
  iconSize?: number;
  ariaLabel?: string;
}

/** X/Twitter-style compact floating popover card anchored right below the three-dots trigger. */
export function KruzMoreMenu({
  items,
  iconSize = 19,
  ariaLabel = 'More options',
}: KruzMoreMenuProps) {
  const [open, setOpen] = useState(false);

  return (
    <div style={{ position: 'relative', display: 'inline-flex', alignItems: 'center' }}>
      <button
        type="button"
        className="icon-btn"
        style={{ width: 28, height: 28, color: 'var(--ink-muted)' }}
        onClick={(e) => {
          e.stopPropagation();
          setOpen((v) => !v);
        }}
        aria-label={ariaLabel}
        aria-expanded={open}
      >
        <DotsThree size={iconSize} weight="bold" />
      </button>

      {open && (
        <>
          <div
            onClick={(e) => {
              e.stopPropagation();
              setOpen(false);
            }}
            style={{ position: 'fixed', inset: 0, zIndex: 94 }}
            aria-hidden="true"
          />
          <div
            role="menu"
            onClick={(e) => e.stopPropagation()}
            style={{
              position: 'absolute',
              top: 'calc(100% + 6px)',
              right: 0,
              width: 212,
              borderRadius: 14,
              background: 'var(--bg-subtle)',
              border: '1px solid var(--border-strong)',
              boxShadow: '0 12px 32px rgba(0, 0, 0, 0.52)',
              zIndex: 95,
              overflow: 'hidden',
              display: 'flex',
              flexDirection: 'column',
            }}
          >
            {items.map((item, idx) => (
              <button
                key={item.label}
                type="button"
                role="menuitem"
                onClick={(e) => {
                  e.stopPropagation();
                  setOpen(false);
                  item.onClick();
                }}
                style={{
                  width: '100%',
                  display: 'flex',
                  alignItems: 'center',
                  gap: 11,
                  padding: '11px 14px',
                  fontSize: 13.5,
                  fontWeight: 600,
                  textAlign: 'left',
                  color: item.destructive ? 'var(--crimson)' : 'var(--ink-primary)',
                  background: 'transparent',
                  borderBottom: idx < items.length - 1 ? '1px solid var(--border-hairline)' : 'none',
                }}
              >
                <span style={{ display: 'inline-flex', alignItems: 'center', flexShrink: 0, opacity: 0.92 }}>
                  {item.icon}
                </span>
                <span>{item.label}</span>
              </button>
            ))}
          </div>
        </>
      )}
    </div>
  );
}
