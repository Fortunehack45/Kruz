import { useEffect, useState } from 'react';
import { ClockCounterClockwise, MusicNotes, X } from '@phosphor-icons/react';
import type { EditHistoryPayload, PostMediaItem } from '../types';
import { fetchCommentEditHistory, fetchPostEditHistory } from '../services/kruzApi';
import { MediaGrid } from './MediaGrid';
import { RichText } from './RichText';

export interface EditHistoryTarget {
  kind: 'post' | 'comment';
  id: string;
  label?: string;
}

interface EditHistoryModalProps {
  target: EditHistoryTarget;
  onClose: () => void;
  onOpenProfile?: (handle: string) => void;
  onSearchHashtag?: (tag: string) => void;
}

function fmtVersionDate(iso: string): string {
  if (!iso) return '';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '';
  return d.toLocaleString(undefined, {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
    hour: 'numeric',
    minute: '2-digit',
  });
}

function normalizeMedia(items?: PostMediaItem[] | null, singleUrl?: string | null): PostMediaItem[] {
  if (Array.isArray(items) && items.length > 0) {
    return items
      .filter((m) => m && m.url)
      .map((m) => ({
        url: String(m.url),
        type: m.type === 'video' || /\.(mp4|mov|webm|mkv|m4v)(\?|$)/i.test(String(m.url)) ? 'video' : 'image',
        thumbnailUrl: (m as any).thumbnailUrl || (m as any).thumbnail_url || undefined,
      }));
  }
  if (singleUrl) return [{ url: singleUrl, type: 'image' }];
  return [];
}

/** X-style Version History viewer for edited posts, squads, reels, comments, and replies. */
export function EditHistoryModal({ target, onClose, onOpenProfile, onSearchHashtag }: EditHistoryModalProps) {
  const [loading, setLoading] = useState(true);
  const [data, setData] = useState<EditHistoryPayload | null>(null);

  useEffect(() => {
    let active = true;
    setLoading(true);
    const req = target.kind === 'comment'
      ? fetchCommentEditHistory(target.id)
      : fetchPostEditHistory(target.id);
    void req
      .then((res) => { if (active) setData(res); })
      .finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [target.kind, target.id]);

  return (
    <div
      className="sheet-backdrop"
      style={{ zIndex: 1260, display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 16 }}
      onClick={onClose}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        style={{
          width: '100%',
          maxWidth: 480,
          maxHeight: '86vh',
          display: 'flex',
          flexDirection: 'column',
          background: 'var(--bg-canvas)',
          border: '1px solid var(--border-hairline)',
          borderRadius: 20,
          overflow: 'hidden',
        }}
      >
        <header
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            padding: '13px 16px',
            borderBottom: '1px solid var(--border-hairline)',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <ClockCounterClockwise size={19} weight="bold" color="var(--brand)" />
            <strong style={{ fontSize: 16, fontWeight: 800, color: 'var(--ink-primary)' }}>
              Version history
            </strong>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close version history"
            style={{
              width: 30,
              height: 30,
              borderRadius: '50%',
              background: 'var(--bg-card)',
              display: 'inline-flex',
              alignItems: 'center',
              justifyContent: 'center',
              color: 'var(--ink-secondary)',
            }}
          >
            <X size={14} weight="bold" />
          </button>
        </header>

        <div style={{ overflowY: 'auto', padding: 16, display: 'flex', flexDirection: 'column', gap: 12 }}>
          {loading ? (
            <div style={{ padding: 36, textAlign: 'center', fontSize: 13.5, color: 'var(--ink-muted)' }}>
              Loading versions…
            </div>
          ) : !data || data.versions.length === 0 ? (
            <div style={{ padding: 36, textAlign: 'center', fontSize: 13.5, color: 'var(--ink-muted)' }}>
              No edit history available for this {target.kind}.
            </div>
          ) : (
            data.versions.map((v) => {
              const media = normalizeMedia(v.media_json, v.media_url);
              return (
                <article
                  key={`${v.version_number}-${v.is_latest ? 'latest' : 'hist'}`}
                  style={{
                    borderRadius: 16,
                    padding: 14,
                    background: v.is_latest ? 'var(--bg-subtle)' : 'var(--bg-card)',
                    border: `1px solid ${v.is_latest ? 'rgba(255,79,4,0.35)' : 'var(--border-hairline)'}`,
                    display: 'flex',
                    flexDirection: 'column',
                    gap: 8,
                  }}
                >
                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 8 }}>
                    <span
                      style={{
                        fontSize: 11,
                        fontWeight: 800,
                        letterSpacing: '0.02em',
                        padding: '3px 9px',
                        borderRadius: 99,
                        background: v.is_latest ? 'rgba(255,79,4,0.16)' : 'rgba(255,255,255,0.06)',
                        color: v.is_latest ? 'var(--brand)' : 'var(--ink-secondary)',
                      }}
                    >
                      {v.is_latest ? 'Latest version' : v.is_original ? 'Original' : `Version ${v.version_number}`}
                    </span>
                    <span style={{ fontSize: 11.5, color: 'var(--ink-muted)', fontVariantNumeric: 'tabular-nums' }}>
                      {fmtVersionDate(v.created_at)}
                    </span>
                  </div>

                  {v.title && (
                    <div style={{ fontSize: 15, fontWeight: 800, color: 'var(--ink-primary)' }}>{v.title}</div>
                  )}

                  {v.flair && (
                    <span
                      style={{
                        alignSelf: 'flex-start',
                        padding: '2px 8px',
                        borderRadius: 99,
                        fontSize: 11,
                        fontWeight: 700,
                        background: v.flair_color || 'var(--bg-canvas)',
                        color: v.flair_text_color || 'var(--ink-secondary)',
                      }}
                    >
                      {v.flair}
                    </span>
                  )}

                  {v.body ? (
                    <div style={{ fontSize: 14, lineHeight: 1.45, color: 'var(--ink-primary)', whiteSpace: 'pre-wrap' }}>
                      <RichText
                        text={v.body}
                        onMentionClick={(h) => { onClose(); onOpenProfile?.(h); }}
                        onHashtagClick={(t) => { onClose(); onSearchHashtag?.(`#${t}`); }}
                      />
                    </div>
                  ) : (
                    <div style={{ fontSize: 12.5, fontStyle: 'italic', color: 'var(--ink-muted)' }}>
                      No caption
                    </div>
                  )}

                  {v.sound_title && (
                    <div style={{ display: 'inline-flex', alignItems: 'center', gap: 5, fontSize: 12, color: 'var(--ink-secondary)' }}>
                      <MusicNotes size={13} weight="fill" color="var(--brand)" />
                      <span>{v.sound_title}</span>
                    </div>
                  )}

                  {media.length > 0 && <MediaGrid media={media} maxHeight={190} />}
                </article>
              );
            })
          )}
        </div>
      </div>
    </div>
  );
}

export default EditHistoryModal;
