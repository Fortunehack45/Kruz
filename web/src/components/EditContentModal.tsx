import { useEffect, useRef, useState } from 'react';
import { At, Hash, Image as ImageIcon, MusicNotes, VideoCamera, X } from '@phosphor-icons/react';
import type { PostMediaItem } from '../types';
import { editOwnComment, editOwnPost } from '../services/kruzApi';
import { friendlyError } from '../utils/friendlyError';
import { extractFirstUrl, fetchLinkPreviewClient, shouldAutoFetchPreview, type LinkPreviewData } from '../utils/linkPreview';
import { LinkPreviewCard } from './LinkPreviewCard';
import { MediaGrid } from './MediaGrid';
import { activeMentionQuery, insertMentionHandle, MentionSuggestions } from './RichText';

export interface EditContentTarget {
  kind: 'pulse' | 'squad' | 'reel' | 'comment';
  id: string;
  postId?: string;
  body: string;
  title?: string | null;
  flair?: string | null;
  soundTitle?: string | null;
  mediaItems?: PostMediaItem[];
  linkPreview?: LinkPreviewData | null;
  editCount?: number;
  campus?: string;
}

export interface EditContentSavedPayload {
  kind: EditContentTarget['kind'];
  id: string;
  postId?: string;
  body: string;
  title?: string | null;
  flair?: string | null;
  soundTitle?: string | null;
  mediaItems?: PostMediaItem[];
  linkPreview?: LinkPreviewData | null;
  editedAt?: string;
  editCount?: number;
}

interface EditContentModalProps {
  target: EditContentTarget;
  onSaved: (updated: EditContentSavedPayload) => void;
  onClose: () => void;
  onToast: (msg: string) => void;
}

const REEL_SOUNDS = ['Original audio', 'Trending Lagos beat', 'Campus vibes', 'Chill lo-fi'];

export function EditContentModal({ target, onSaved, onClose, onToast }: EditContentModalProps) {
  const [body, setBody] = useState(target.body || '');
  const [title, setTitle] = useState(target.title || '');
  const [flair, setFlair] = useState(target.flair || '');
  const [soundTitle, setSoundTitle] = useState(target.soundTitle || 'Original audio');
  const [media, setMedia] = useState<PostMediaItem[]>(target.mediaItems ? [...target.mediaItems] : []);
  const [linkPreview, setLinkPreview] = useState<LinkPreviewData | null>(target.linkPreview ?? null);
  const [dismissedUrls, setDismissedUrls] = useState<Set<string>>(() => new Set());
  const [fetchingPreview, setFetchingPreview] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const photoRef = useRef<HTMLInputElement | null>(null);
  const videoRef = useRef<HTMLInputElement | null>(null);

  const isComment = target.kind === 'comment';
  const isSquad = target.kind === 'squad';
  const isReel = target.kind === 'reel';
  const maxChars = isComment ? 1200 : 2000;
  const editsRemaining = Math.max(0, 10 - (target.editCount ?? 0));
  const mentionQ = activeMentionQuery(body);

  useEffect(() => {
    if (isComment || isReel) return;
    const detected = extractFirstUrl(body);
    if (!detected || !shouldAutoFetchPreview(detected)) return;
    if (dismissedUrls.has(detected)) return;
    if (linkPreview?.url === detected) return;
    const controller = new AbortController();
    const timer = window.setTimeout(() => {
      setFetchingPreview(true);
      void fetchLinkPreviewClient(detected, controller.signal)
        .then((res) => {
          if (res) setLinkPreview(res);
        })
        .finally(() => setFetchingPreview(false));
    }, 550);
    return () => {
      window.clearTimeout(timer);
      controller.abort();
    };
  }, [body, dismissedUrls, isComment, isReel, linkPreview?.url]);

  const canSave = isReel
    ? media.length > 0 || body.trim().length > 0
    : isSquad
      ? title.trim().length > 0 || body.trim().length > 0 || media.length > 0
      : body.trim().length > 0 || media.length > 0;

  const handleSave = async () => {
    if (!canSave || saving) return;
    setSaving(true);
    setError(null);
    try {
      if (isComment) {
        const hadMedia = (target.mediaItems?.length ?? 0) > 0;
        const firstUrl = media[0]?.url || null;
        const res = await editOwnComment(target.id, {
          body: body.trim(),
          mediaUrl: firstUrl,
          clearMedia: hadMedia && !firstUrl,
        });
        if (!res.ok) {
          setError(friendlyError(res.error, 'Could not update comment.'));
          return;
        }
        onSaved({
          kind: 'comment',
          id: target.id,
          postId: target.postId,
          body: res.body ?? body.trim(),
          mediaItems: res.mediaUrl ? [{ url: res.mediaUrl, type: 'image' }] : [],
          editedAt: res.editedAt,
          editCount: res.editCount,
        });
        onToast('Updated');
        onClose();
      } else {
        const res = await editOwnPost(target.id, {
          body: body.trim(),
          title: isSquad ? title.trim() : null,
          mediaItems: media,
          flair: isSquad ? flair.trim() : null,
          soundTitle: isReel ? soundTitle : null,
          linkPreview: linkPreview ?? null,
          clearLinkPreview: !linkPreview && Boolean(target.linkPreview),
        });
        if (!res.ok) {
          setError(friendlyError(res.error, 'Could not update post.'));
          return;
        }
        onSaved({
          kind: target.kind,
          id: target.id,
          body: res.body ?? body.trim(),
          title: res.title ?? (isSquad ? title.trim() : null),
          flair: res.flair ?? (isSquad ? flair.trim() : null),
          soundTitle: res.soundTitle ?? (isReel ? soundTitle : null),
          mediaItems: res.mediaItems ?? media,
          linkPreview: res.linkPreview !== undefined ? res.linkPreview : linkPreview,
          editedAt: res.editedAt,
          editCount: res.editCount,
        });
        onToast('Post updated');
        onClose();
      }
    } finally {
      setSaving(false);
    }
  };

  return (
    <div
      className="sheet-backdrop"
      style={{ zIndex: 1250, display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 16 }}
      onClick={onClose}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        style={{
          width: '100%',
          maxWidth: 520,
          maxHeight: '90vh',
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
            padding: '12px 16px',
            borderBottom: '1px solid var(--border-hairline)',
          }}
        >
          <button
            type="button"
            onClick={onClose}
            style={{ fontSize: 14.5, color: 'var(--ink-secondary)', fontWeight: 600 }}
          >
            Cancel
          </button>
          <div style={{ textAlign: 'center' }}>
            <strong style={{ fontSize: 15.5, color: 'var(--ink-primary)' }}>
              Edit {isComment ? 'reply' : isReel ? 'reel' : isSquad ? 'squad post' : 'post'}
            </strong>
            <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>
              {editsRemaining} {editsRemaining === 1 ? 'edit' : 'edits'} left · Version history saved
            </div>
          </div>
          <button
            type="button"
            className="composer-cta"
            disabled={!canSave || saving}
            onClick={() => void handleSave()}
          >
            {saving ? 'Saving…' : 'Update'}
          </button>
        </header>

        <div style={{ padding: 16, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: 12 }}>
          {isSquad && (
            <>
              <input
                className="composer-title-input"
                placeholder="Title"
                value={title}
                maxLength={240}
                onChange={(e) => setTitle(e.target.value)}
              />
              <input
                className="input-field"
                placeholder="Tag / flair (optional)"
                value={flair}
                maxLength={64}
                onChange={(e) => setFlair(e.target.value)}
                style={{ fontSize: 13 }}
              />
            </>
          )}

          {isReel && (
            <button
              type="button"
              onClick={() => {
                const idx = REEL_SOUNDS.indexOf(soundTitle);
                setSoundTitle(REEL_SOUNDS[(idx + 1) % REEL_SOUNDS.length]);
              }}
              style={{
                alignSelf: 'flex-start',
                display: 'inline-flex',
                alignItems: 'center',
                gap: 6,
                padding: '6px 12px',
                borderRadius: 99,
                background: 'var(--bg-card)',
                border: '1px solid var(--border-hairline)',
                color: 'var(--ink-primary)',
                fontSize: 12.5,
                fontWeight: 600,
              }}
            >
              <MusicNotes size={14} weight="fill" color="var(--brand)" />
              {soundTitle}
            </button>
          )}

          <textarea
            className="composer-textarea"
            rows={isReel ? 3 : 5}
            maxLength={maxChars}
            placeholder={
              isReel
                ? 'Reel caption (optional — leave blank for no caption)'
                : isComment
                  ? 'Update your reply...'
                  : 'Update your post...'
            }
            value={body}
            onChange={(e) => setBody(e.target.value)}
          />

          {mentionQ !== null && (
            <div style={{ border: '1px solid var(--border-hairline)', borderRadius: 12, overflow: 'hidden' }}>
              <MentionSuggestions
                query={mentionQ}
                onSelect={(handle) => setBody((prev) => insertMentionHandle(prev, handle))}
              />
            </div>
          )}

          {media.length > 0 && (
            <MediaGrid
              media={media}
              maxHeight={220}
              onRemoveAt={(idx) => setMedia((prev) => prev.filter((_, i) => i !== idx))}
            />
          )}

          {!isComment && !isReel && fetchingPreview && !linkPreview && (
            <div style={{ fontSize: 12, color: 'var(--ink-muted)', padding: '6px 2px' }}>Loading link preview…</div>
          )}

          {!isComment && !isReel && linkPreview && (
            <LinkPreviewCard
              preview={linkPreview}
              compact
              onRemove={() => {
                const url = linkPreview.url;
                const typed = extractFirstUrl(body);
                setDismissedUrls((prev) => {
                  const next = new Set(prev);
                  next.add(url);
                  if (typed) next.add(typed);
                  return next;
                });
                setLinkPreview(null);
              }}
            />
          )}

          {error && (
            <div style={{ fontSize: 13, color: 'var(--crimson)', fontWeight: 600 }}>{error}</div>
          )}

          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', paddingTop: 6, borderTop: '1px solid var(--border-hairline)' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
              <input
                ref={photoRef}
                type="file"
                accept="image/*"
                multiple={!isComment && !isReel}
                style={{ display: 'none' }}
                onChange={(e) => {
                  const files = Array.from(e.target.files || []);
                  if (!files.length) return;
                  const limit = isComment ? 1 : 4;
                  Promise.all(
                    files.slice(0, limit).map(
                      (file) =>
                        new Promise<PostMediaItem>((resolve) => {
                          const r = new FileReader();
                          r.onload = () => resolve({ type: 'image', url: String(r.result || ''), alt: file.name });
                          r.readAsDataURL(file);
                        }),
                    ),
                  ).then((items) => {
                    const clean = items.filter((i) => i.url);
                    setMedia((prev) =>
                      isComment ? clean.slice(0, 1) : [...prev.filter((m) => m.type === 'image'), ...clean].slice(0, limit),
                    );
                  });
                  e.target.value = '';
                }}
              />
              <input
                ref={videoRef}
                type="file"
                accept="video/*"
                style={{ display: 'none' }}
                onChange={(e) => {
                  const file = e.target.files?.[0];
                  if (!file) return;
                  const url = URL.createObjectURL(file);
                  setMedia([{ type: 'video', url, alt: file.name }]);
                  e.target.value = '';
                }}
              />
              {!isReel && (
                <button
                  type="button"
                  className="icon-btn"
                  onClick={() => photoRef.current?.click()}
                  aria-label="Add or replace photo"
                >
                  <ImageIcon size={20} color="var(--ink-secondary)" />
                </button>
              )}
              {!isComment && (
                <button
                  type="button"
                  className="icon-btn"
                  onClick={() => videoRef.current?.click()}
                  aria-label={isReel ? 'Replace reel video' : 'Attach or replace video'}
                >
                  <VideoCamera size={20} color="var(--ink-secondary)" />
                </button>
              )}
              <button
                type="button"
                className="icon-btn"
                onClick={() => setBody((prev) => `${prev}${prev && !prev.endsWith(' ') ? ' ' : ''}@`)}
                aria-label="Mention someone"
              >
                <At size={19} color="var(--ink-secondary)" />
              </button>
              <button
                type="button"
                className="icon-btn"
                onClick={() => setBody((prev) => `${prev}${prev && !prev.endsWith(' ') ? ' ' : ''}#${target.campus || 'Kruz'} `)}
                aria-label="Insert hashtag"
              >
                <Hash size={19} color="var(--ink-secondary)" />
              </button>
            </div>
            <span style={{ fontSize: 12, color: 'var(--ink-muted)', fontVariantNumeric: 'tabular-nums' }}>
              {body.length}/{maxChars}
            </span>
          </div>
        </div>
      </div>
    </div>
  );
}

export default EditContentModal;
