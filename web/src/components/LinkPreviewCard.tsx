import { useState } from 'react';
import { Globe, X } from '@phosphor-icons/react';
import type { LinkPreviewData } from '../utils/linkPreview';

interface LinkPreviewCardProps {
  preview: LinkPreviewData;
  onRemove?: () => void;
  onOpen?: (url: string) => void;
  compact?: boolean;
}

export function LinkPreviewCard({ preview, onRemove, onOpen, compact = false }: LinkPreviewCardProps) {
  const [imgFailed, setImgFailed] = useState(false);
  const host = (() => {
    try {
      return new URL(preview.url).hostname.replace(/^www\./, '');
    } catch {
      return preview.siteName || preview.url;
    }
  })();
  const showImage = Boolean(preview.image && !imgFailed);

  const handleOpen = (e: React.MouseEvent) => {
    e.stopPropagation();
    if (onOpen) {
      onOpen(preview.url);
    } else if (typeof window !== 'undefined') {
      window.open(preview.url, '_blank', 'noopener,noreferrer');
    }
  };

  return (
    <div
      role={onOpen ? 'button' : undefined}
      tabIndex={onOpen ? 0 : undefined}
      onClick={onRemove ? undefined : handleOpen}
      onKeyDown={onRemove ? undefined : (e) => { if (e.key === 'Enter' || e.key === ' ') handleOpen(e as unknown as React.MouseEvent); }}
      style={{
        position: 'relative',
        marginTop: 8,
        borderRadius: 14,
        border: '1px solid var(--border-hairline)',
        background: 'var(--bg-subtle)',
        overflow: 'hidden',
        cursor: onRemove ? 'default' : 'pointer',
      }}
    >
      {onRemove && (
        <button
          type="button"
          aria-label="Remove link preview"
          onClick={(e) => {
            e.stopPropagation();
            onRemove();
          }}
          style={{
            position: 'absolute',
            top: 8,
            right: 8,
            zIndex: 3,
            width: 28,
            height: 28,
            borderRadius: '50%',
            background: 'rgba(12, 12, 14, 0.78)',
            color: '#FFFFFF',
            display: 'inline-flex',
            alignItems: 'center',
            justifyContent: 'center',
            border: '1px solid rgba(255,255,255,0.16)',
            cursor: 'pointer',
          }}
        >
          <X size={14} weight="bold" />
        </button>
      )}
      {showImage && (
        <div
          style={{
            width: '100%',
            height: compact ? 140 : 196,
            background: 'var(--bg-card)',
            overflow: 'hidden',
          }}
        >
          <img
            src={preview.image}
            alt={preview.title || host}
            loading="lazy"
            referrerPolicy="no-referrer"
            onError={() => setImgFailed(true)}
            style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }}
          />
        </div>
      )}
      <div style={{ padding: compact ? '9px 12px' : '11px 13px', display: 'flex', flexDirection: 'column', gap: 2 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 5, fontSize: 11.5, color: 'var(--ink-muted)', fontWeight: 600 }}>
          <Globe size={12} weight="bold" />
          <span style={{ overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
            {preview.siteName || host}
          </span>
        </div>
        {preview.title && (
          <div
            style={{
              fontSize: compact ? 13.5 : 14.5,
              fontWeight: 700,
              color: 'var(--ink-primary)',
              lineHeight: 1.3,
              display: '-webkit-box',
              WebkitLineClamp: 2,
              WebkitBoxOrient: 'vertical',
              overflow: 'hidden',
            }}
          >
            {preview.title}
          </div>
        )}
        {preview.description && !compact && (
          <div
            style={{
              fontSize: 12.5,
              color: 'var(--ink-secondary)',
              lineHeight: 1.35,
              display: '-webkit-box',
              WebkitLineClamp: 2,
              WebkitBoxOrient: 'vertical',
              overflow: 'hidden',
              marginTop: 1,
            }}
          >
            {preview.description}
          </div>
        )}
      </div>
    </div>
  );
}
