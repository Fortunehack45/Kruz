import { useState } from 'react';
import {
  ArrowLeft,
  BookmarkSimple,
  MagnifyingGlass,
  MusicNotes,
  X,
} from '@phosphor-icons/react';
import type { PulsePost, ReelItem, SquadPost } from '../types';
import { Avatar } from './Avatar';
import { VerifiedSeal } from './Icons';
import { KruzMoreMenu } from './KruzMoreMenu';

interface BookmarksPageProps {
  posts: PulsePost[];
  squads: SquadPost[];
  reels: ReelItem[];
  onOpenPulsePost: (postId: string) => void;
  onOpenSquadPost: (postId: string) => void;
  onOpenReels: () => void;
  onToggleBookmarkPulse: (postId: string) => void;
  onToggleBookmarkSquad: (postId: string) => void;
  onToggleBookmarkReel: (reelId: string) => void;
  onClearAll: () => void;
  onBack: () => void;
}

/** Full-screen Bookmarks hub across saved Pulse posts, Squad threads & Reels. */
export function BookmarksPage({
  posts,
  squads,
  reels,
  onOpenPulsePost,
  onOpenSquadPost,
  onOpenReels,
  onToggleBookmarkPulse,
  onToggleBookmarkSquad,
  onToggleBookmarkReel,
  onClearAll,
  onBack,
}: BookmarksPageProps) {
  const [tab, setTab] = useState<'all' | 'posts' | 'squads' | 'reels'>('all');
  const [query, setQuery] = useState('');

  const q = query.trim().toLowerCase();
  const savedPosts = posts.filter(
    (p) => p.bookmarked && (!q || p.body.toLowerCase().includes(q) || p.author.name.toLowerCase().includes(q)),
  );
  const savedSquads = squads.filter(
    (s) => s.bookmarked && (!q || s.title.toLowerCase().includes(q) || s.community.toLowerCase().includes(q)),
  );
  const savedReels = reels.filter(
    (r) => r.bookmarked && (!q || r.caption.toLowerCase().includes(q) || r.creator.handle.toLowerCase().includes(q)),
  );

  const totalCount = savedPosts.length + savedSquads.length + savedReels.length;
  const visibleEmpty =
    (tab === 'all' && totalCount === 0) ||
    (tab === 'posts' && savedPosts.length === 0) ||
    (tab === 'squads' && savedSquads.length === 0) ||
    (tab === 'reels' && savedReels.length === 0);

  return (
    <div className="full-page-overlay">
      <header className="full-page-header">
        <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
          <button className="top-circle-btn" onClick={onBack} aria-label="Back">
            <ArrowLeft size={18} weight="bold" />
          </button>
          <div>
            <div className="full-page-title">Bookmarks</div>
            <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{totalCount} saved</div>
          </div>
        </div>
        <KruzMoreMenu
          iconSize={20}
          ariaLabel="Bookmark options"
          items={[
            {
              label: 'Clear all bookmarks',
              icon: <X size={16} weight="bold" />,
              destructive: true,
              onClick: onClearAll,
            },
          ]}
        />
      </header>

      <div style={{ padding: '10px 16px 6px', background: 'var(--bg-canvas)' }}>
        <div className="search-pill" style={{ background: 'var(--bg-subtle)', border: '1px solid var(--border-hairline)' }}>
          <MagnifyingGlass size={15} color="var(--ink-muted)" />
          <input
            placeholder="Search Bookmarks"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
          />
        </div>
      </div>

      {/* Flat underline tabs */}
      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, 1fr)', borderBottom: '1px solid var(--border-hairline)', background: 'var(--bg-canvas)' }}>
        {([
          { id: 'all', label: `All (${totalCount})` },
          { id: 'posts', label: `Posts (${savedPosts.length})` },
          { id: 'squads', label: `Squads (${savedSquads.length})` },
          { id: 'reels', label: `Reels (${savedReels.length})` },
        ] as const).map((t) => {
          const active = tab === t.id;
          return (
            <button
              key={t.id}
              onClick={() => setTab(t.id)}
              style={{
                height: 42,
                fontSize: 12.5,
                fontWeight: active ? 700 : 500,
                color: active ? 'var(--ink-primary)' : 'var(--ink-muted)',
                position: 'relative',
              }}
            >
              {t.label}
              {active && (
                <span style={{ position: 'absolute', left: '18%', right: '18%', bottom: 0, height: 2, borderRadius: 99, background: 'var(--ink-primary)' }} />
              )}
            </button>
          );
        })}
      </div>

      <div className="full-page-scroll" style={{ paddingBottom: 28 }}>
        {visibleEmpty ? (
          <div style={{ padding: '56px 28px', textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 10 }}>
            <BookmarkSimple size={34} color="var(--ink-muted)" />
            <strong style={{ fontSize: 16, color: 'var(--ink-primary)' }}>Save posts, Squads & Reels for later</strong>
            <span style={{ fontSize: 13.5, color: 'var(--ink-muted)', lineHeight: 1.45 }}>
              Bookmark anything you want to revisit. Only you can see what you save.
            </span>
          </div>
        ) : (
          <>
            {(tab === 'all' || tab === 'posts') &&
              savedPosts.map((post) => (
                <div
                  key={post.id}
                  onClick={() => onOpenPulsePost(post.id)}
                  style={{
                    padding: '14px 16px',
                    borderBottom: '1px solid var(--border-hairline)',
                    display: 'flex',
                    flexDirection: 'column',
                    gap: 8,
                    cursor: 'pointer',
                  }}
                >
                  <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 10 }}>
                    <div style={{ display: 'flex', alignItems: 'center', gap: 9, minWidth: 0 }}>
                      <Avatar initials={post.author.initials} color={post.author.accentColor} src={post.author.avatarUrl} size={34} />
                      <div style={{ minWidth: 0 }}>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
                          <strong style={{ fontSize: 14 }}>{post.author.name}</strong>
                          {post.author.verified && <VerifiedSeal size={12.5} />}
                        </div>
                        <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>@{post.author.handle} · {post.timeAgo}</div>
                      </div>
                    </div>
                    <button
                      type="button"
                      className="icon-btn"
                      aria-label="Remove bookmark"
                      onClick={(e) => {
                        e.stopPropagation();
                        onToggleBookmarkPulse(post.id);
                      }}
                    >
                      <BookmarkSimple size={18} weight="fill" color="var(--brand)" />
                    </button>
                  </div>
                  <div style={{ fontSize: 14.5, lineHeight: 1.42, color: 'var(--ink-primary)' }}>{post.body}</div>
                  {post.imageUrl && (
                    <img src={post.imageUrl} alt="" style={{ width: '100%', maxHeight: 170, objectFit: 'cover', borderRadius: 12 }} />
                  )}
                </div>
              ))}

            {(tab === 'all' || tab === 'squads') &&
              savedSquads.map((sq) => (
                <div
                  key={sq.id}
                  onClick={() => onOpenSquadPost(sq.id)}
                  style={{
                    padding: '14px 16px',
                    borderBottom: '1px solid var(--border-hairline)',
                    display: 'flex',
                    alignItems: 'flex-start',
                    justifyContent: 'space-between',
                    gap: 12,
                    cursor: 'pointer',
                  }}
                >
                  <div style={{ minWidth: 0 }}>
                    <div style={{ fontSize: 12, color: 'var(--ink-muted)', marginBottom: 4 }}>
                      <strong style={{ color: 'var(--ink-primary)' }}>{sq.community}</strong> · {sq.flair} · {sq.timeAgo}
                    </div>
                    <div style={{ fontSize: 15, fontWeight: 700, color: 'var(--ink-primary)', lineHeight: 1.32 }}>{sq.title}</div>
                    <div style={{ fontSize: 12.5, color: 'var(--ink-secondary)', marginTop: 4 }}>{sq.score} upvotes · {sq.campus}</div>
                  </div>
                  <button
                    type="button"
                    className="icon-btn"
                    aria-label="Remove saved thread"
                    onClick={(e) => {
                      e.stopPropagation();
                      onToggleBookmarkSquad(sq.id);
                    }}
                  >
                    <BookmarkSimple size={18} weight="fill" color="var(--brand)" />
                  </button>
                </div>
              ))}

            {(tab === 'all' || tab === 'reels') &&
              savedReels.map((r) => (
                <div
                  key={r.id}
                  onClick={onOpenReels}
                  style={{
                    padding: '14px 16px',
                    borderBottom: '1px solid var(--border-hairline)',
                    display: 'flex',
                    alignItems: 'center',
                    gap: 12,
                    cursor: 'pointer',
                  }}
                >
                  <img src={r.videoPosterUrl} alt="" style={{ width: 56, height: 74, objectFit: 'cover', borderRadius: 10, flexShrink: 0 }} />
                  <div style={{ flex: 1, minWidth: 0 }}>
                    <strong style={{ fontSize: 13.5, color: 'var(--ink-primary)' }}>@{r.creator.handle}</strong>
                    <div style={{ fontSize: 13, color: 'var(--ink-secondary)', marginTop: 2 }}>{r.caption}</div>
                    <div style={{ fontSize: 11.5, color: 'var(--ink-muted)', marginTop: 4, display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                      <MusicNotes size={12} weight="fill" /> {r.soundTitle}
                    </div>
                  </div>
                  <button
                    type="button"
                    className="icon-btn"
                    aria-label="Remove saved reel"
                    onClick={(e) => {
                      e.stopPropagation();
                      onToggleBookmarkReel(r.id);
                    }}
                  >
                    <BookmarkSimple size={18} weight="fill" color="var(--brand)" />
                  </button>
                </div>
              ))}
          </>
        )}
      </div>
    </div>
  );
}
