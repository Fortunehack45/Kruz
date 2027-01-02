import { useEffect, useMemo, useState } from 'react';
import { MagnifyingGlass, Plus, Smiley, Sparkle, Trash, X } from '@phosphor-icons/react';
import {
  deleteCustomEmoji,
  fetchGifs,
  formatCustomEmojiToken,
  getRecentGifs,
  getRecentStandardEmojis,
  saveRecentGif,
  saveRecentStandardEmoji,
  useCustomEmojis,
  type CustomEmojiItem,
  type KruzGifItem,
} from '../services/customEmojiStore';
import { CustomEmojiStudioModal } from './CustomEmojiStudioModal';

const GIF_CATS = [
  { id: 'trending', label: 'Trending' },
  { id: 'reactions', label: 'Reactions' },
  { id: 'laughing', label: 'Laughing' },
  { id: 'hype', label: 'Hype' },
  { id: 'love', label: 'Love' },
  { id: 'shook', label: 'Shook' },
  { id: 'dance', label: 'Dance' },
  { id: 'campus', label: 'Campus' },
  { id: 'sad', label: 'Sad' },
  { id: 'applause', label: 'Applause' },
];

const STD_EMOJI_GROUPS: Array<{ label: string; items: string[] }> = [
  { label: 'Popular', items: ['😂', '🔥', '❤️', '😭', '💀', '😍', '🙏', '✨', '👀', '💯', '🤝', '😮', '🥹', '🤣', '😩', '🎉'] },
  { label: 'Faces', items: ['😀', '😃', '😄', '😁', '😆', '😅', '😊', '😇', '🙂', '😉', '😌', '🥰', '😘', '😋', '😜', '🤪', '😎', '🤩', '🥳', '😏', '😒', '😔', '😢', '😡', '🤯', '😱', '😳', '🥺', '😴', '🤔', '🫡', '🫠'] },
  { label: 'Hands & Vibes', items: ['👍', '👎', '👏', '🙌', '🫶', '💪', '🤞', '✌️', '🤙', '👋', '🤌', '🤦', '🤷', '🚀', '⚡', '💎', '🎵', '🎮', '🏆', '🎓', '☕', '🍕', '🌹', '🦋'] },
];

export function EmojiShortcodeSuggestions({
  query,
  onSelect,
}: {
  query: string;
  onSelect: (emoji: CustomEmojiItem) => void;
}) {
  const { all } = useCustomEmojis();
  const q = query.trim().toLowerCase();
  const matches = useMemo(() => {
    if (!q) return all.slice(0, 6);
    return all.filter((e) => e.shortcode.toLowerCase().includes(q)).slice(0, 6);
  }, [all, q]);

  if (!matches.length) return null;
  return (
    <div
      style={{
        margin: '4px 12px',
        borderRadius: 14,
        background: 'var(--sheet-bg, var(--bg-subtle))',
        border: '1px solid var(--border-hairline)',
        overflow: 'hidden',
      }}
    >
      {matches.map((em, i) => (
        <button
          key={em.id}
          type="button"
          onClick={() => onSelect(em)}
          style={{
            width: '100%',
            display: 'flex',
            alignItems: 'center',
            gap: 10,
            padding: '8px 12px',
            textAlign: 'left',
            borderTop: i === 0 ? 'none' : '0.5px solid var(--border-hairline)',
          }}
        >
          <img src={em.imageUrl} alt={em.shortcode} style={{ width: 26, height: 26, objectFit: 'contain', flexShrink: 0 }} />
          <div style={{ flex: 1, minWidth: 0 }}>
            <strong style={{ fontSize: 13, color: 'var(--ink-primary)' }}>:{em.shortcode}:</strong>
            <div style={{ fontSize: 11, color: 'var(--ink-muted)' }}>
              {em.isAnimated ? 'GIF emoji' : 'Custom'} · @{em.creatorHandle}
            </div>
          </div>
        </button>
      ))}
    </div>
  );
}

interface GifAndEmojiPickerProps {
  initialTab?: 'gif' | 'custom' | 'emoji';
  onSelectGif?: (gif: KruzGifItem) => void;
  onSelectEmoji?: (emojiText: string) => void;
  onSelectCustomEmoji?: (emoji: CustomEmojiItem) => void;
  onClose: () => void;
  onToast?: (msg: string) => void;
  allowGif?: boolean;
}

export function GifAndEmojiPicker({
  initialTab = 'gif',
  onSelectGif,
  onSelectEmoji,
  onSelectCustomEmoji,
  onClose,
  onToast,
  allowGif = true,
}: GifAndEmojiPickerProps) {
  const [tab, setTab] = useState<'gif' | 'custom' | 'emoji'>(allowGif ? initialTab : initialTab === 'gif' ? 'custom' : initialTab);
  const [gifQuery, setGifQuery] = useState('');
  const [gifCategory, setGifCategory] = useState('trending');
  const [gifs, setGifs] = useState<KruzGifItem[]>([]);
  const [gifLoading, setGifLoading] = useState(false);
  const [emojiQuery, setEmojiQuery] = useState('');
  const [showStudio, setShowStudio] = useState(false);
  const { mine, saved, community, refresh } = useCustomEmojis();

  useEffect(() => {
    if (tab !== 'gif' || !allowGif) return;
    let active = true;
    setGifLoading(true);
    const t = window.setTimeout(() => {
      void fetchGifs(gifQuery, gifCategory, 28).then((rows) => {
        if (!active) return;
        setGifs(rows);
        setGifLoading(false);
      });
    }, gifQuery.trim() ? 220 : 0);
    return () => {
      active = false;
      window.clearTimeout(t);
    };
  }, [tab, gifQuery, gifCategory, allowGif]);

  const recentGifs = useMemo(() => (tab === 'gif' ? getRecentGifs() : []), [tab]);
  const recentStd = useMemo(() => (tab === 'emoji' ? getRecentStandardEmojis() : []), [tab]);

  const filterEmojis = (list: CustomEmojiItem[]) => {
    const q = emojiQuery.trim().toLowerCase();
    if (!q) return list;
    return list.filter((e) => e.shortcode.toLowerCase().includes(q));
  };

  const fMine = filterEmojis(mine);
  const fSaved = filterEmojis(saved);
  const fCommunity = filterEmojis(community);

  const pickCustom = (em: CustomEmojiItem) => {
    if (onSelectCustomEmoji) onSelectCustomEmoji(em);
    else onSelectEmoji?.(formatCustomEmojiToken(em));
  };

  return (
    <>
      <div className="sheet-backdrop" style={{ zIndex: 270 }} onClick={onClose}>
        <div
          className="sheet-panel"
          style={{ maxWidth: 560, margin: '0 auto', height: '72vh', maxHeight: '86%' }}
          onClick={(e) => e.stopPropagation()}
        >
          <div className="sheet-handle" />
          <div className="sheet-header" style={{ gap: 10 }}>
            <div style={{ display: 'flex', gap: 4, flex: 1, background: 'var(--bg-subtle)', padding: 3, borderRadius: 11 }}>
              {(allowGif ? (['gif', 'custom', 'emoji'] as const) : (['custom', 'emoji'] as const)).map((id) => {
                const active = tab === id;
                return (
                  <button
                    key={id}
                    type="button"
                    onClick={() => setTab(id)}
                    style={{
                      flex: 1,
                      height: 32,
                      borderRadius: 8,
                      fontSize: 12.5,
                      fontWeight: active ? 700 : 600,
                      background: active ? 'var(--bg-card)' : 'transparent',
                      color: active ? 'var(--ink-primary)' : 'var(--ink-muted)',
                      display: 'inline-flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      gap: 5,
                    }}
                  >
                    {id === 'gif' ? 'GIFs' : id === 'custom' ? <><Sparkle size={13} weight="fill" /> Custom</> : <><Smiley size={13} weight="bold" /> Emoji</>}
                  </button>
                );
              })}
            </div>
            <button type="button" className="icon-btn" onClick={onClose} aria-label="Close">
              <X size={18} weight="bold" />
            </button>
          </div>

          <div className="sheet-body" style={{ paddingTop: 10 }}>
            {tab === 'gif' && allowGif && (
              <>
                <div className="search-pill" style={{ background: 'var(--bg-subtle)', height: 38 }}>
                  <MagnifyingGlass size={15} weight="bold" />
                  <input
                    value={gifQuery}
                    onChange={(e) => setGifQuery(e.target.value)}
                    placeholder="Search GIFs..."
                    style={{ fontSize: 13.5 }}
                  />
                  {gifQuery && (
                    <button type="button" onClick={() => setGifQuery('')} style={{ color: 'var(--ink-muted)' }}>
                      <X size={13} weight="bold" />
                    </button>
                  )}
                </div>

                {!gifQuery.trim() && (
                  <div className="h-scroll" style={{ gap: 6, flexShrink: 0 }}>
                    {GIF_CATS.map((cat) => (
                      <button
                        key={cat.id}
                        type="button"
                        className={`chip ${gifCategory === cat.id ? 'active' : ''}`}
                        onClick={() => setGifCategory(cat.id)}
                      >
                        {cat.label}
                      </button>
                    ))}
                  </div>
                )}

                {!gifQuery.trim() && gifCategory === 'trending' && recentGifs.length > 0 && (
                  <div>
                    <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--ink-muted)', marginBottom: 6, textTransform: 'uppercase', letterSpacing: '0.05em' }}>
                      Recent
                    </div>
                    <div className="h-scroll" style={{ gap: 8 }}>
                      {recentGifs.map((g) => (
                        <button
                          key={`rec-${g.id}`}
                          type="button"
                          onClick={() => { saveRecentGif(g); onSelectGif?.(g); onClose(); }}
                          style={{ width: 92, height: 64, borderRadius: 10, overflow: 'hidden', flexShrink: 0, padding: 0, background: 'var(--bg-subtle)' }}
                        >
                          <img src={g.previewUrl || g.url} alt={g.title} style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }} />
                        </button>
                      ))}
                    </div>
                  </div>
                )}

                {gifLoading ? (
                  <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
                    {[0, 1, 2, 3, 4, 5].map((i) => (
                      <div key={i} style={{ height: 118, borderRadius: 12, background: 'var(--bg-subtle)' }} />
                    ))}
                  </div>
                ) : gifs.length === 0 ? (
                  <div style={{ textAlign: 'center', color: 'var(--ink-muted)', fontSize: 13.5, padding: 28 }}>
                    No GIFs found for &ldquo;{gifQuery}&rdquo;.
                  </div>
                ) : (
                  <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 8 }}>
                    {gifs.map((g) => (
                      <button
                        key={g.id}
                        type="button"
                        onClick={() => { saveRecentGif(g); onSelectGif?.(g); onClose(); }}
                        style={{
                          position: 'relative',
                          height: 118,
                          borderRadius: 12,
                          overflow: 'hidden',
                          padding: 0,
                          background: 'var(--bg-subtle)',
                        }}
                      >
                        <img
                          src={g.previewUrl || g.url}
                          alt={g.title}
                          loading="lazy"
                          style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }}
                        />
                        <span
                          style={{
                            position: 'absolute',
                            left: 6,
                            bottom: 6,
                            background: 'rgba(10,11,14,0.72)',
                            color: '#FFFFFF',
                            fontSize: 9.5,
                            fontWeight: 800,
                            padding: '2px 5px',
                            borderRadius: 5,
                            letterSpacing: '0.04em',
                          }}
                        >
                          GIF
                        </span>
                      </button>
                    ))}
                  </div>
                )}
              </>
            )}

            {tab === 'custom' && (
              <>
                <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
                  <div className="search-pill" style={{ background: 'var(--bg-subtle)', height: 38, flex: 1 }}>
                    <MagnifyingGlass size={15} weight="bold" />
                    <input
                      value={emojiQuery}
                      onChange={(e) => setEmojiQuery(e.target.value)}
                      placeholder="Search :shortcode:"
                      style={{ fontSize: 13.5 }}
                    />
                  </div>
                  <button
                    type="button"
                    className="btn-primary"
                    onClick={() => setShowStudio(true)}
                    style={{ height: 38, padding: '0 13px', borderRadius: 999, fontSize: 12.5, display: 'inline-flex', alignItems: 'center', gap: 5, flexShrink: 0 }}
                  >
                    <Plus size={14} weight="bold" /> Create
                  </button>
                </div>

                {fMine.length > 0 && (
                  <CustomEmojiSection
                    title="Your emojis"
                    items={fMine}
                    onPick={pickCustom}
                    onDelete={async (id) => {
                      const ok = await deleteCustomEmoji(id);
                      if (ok) onToast?.('Deleted emoji');
                    }}
                  />
                )}
                {fSaved.length > 0 && (
                  <CustomEmojiSection title="Saved" items={fSaved} onPick={pickCustom} />
                )}
                <CustomEmojiSection
                  title="Campus community"
                  items={fCommunity}
                  emptyHint="No custom emojis yet. Tap Create to upload an image or animated GIF."
                  onPick={pickCustom}
                />
              </>
            )}

            {tab === 'emoji' && (
              <>
                {recentStd.length > 0 && (
                  <div>
                    <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--ink-muted)', marginBottom: 6, textTransform: 'uppercase', letterSpacing: '0.05em' }}>
                      Recent
                    </div>
                    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(8, 1fr)', gap: 4 }}>
                      {recentStd.map((em) => (
                        <button
                          key={`re-${em}`}
                          type="button"
                          onClick={() => { saveRecentStandardEmoji(em); onSelectEmoji?.(em); }}
                          style={{ height: 40, borderRadius: 10, fontSize: 22 }}
                        >
                          {em}
                        </button>
                      ))}
                    </div>
                  </div>
                )}
                {STD_EMOJI_GROUPS.map((grp) => (
                  <div key={grp.label}>
                    <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--ink-muted)', marginBottom: 6, textTransform: 'uppercase', letterSpacing: '0.05em' }}>
                      {grp.label}
                    </div>
                    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(8, 1fr)', gap: 4 }}>
                      {grp.items.map((em) => (
                        <button
                          key={em}
                          type="button"
                          onClick={() => { saveRecentStandardEmoji(em); onSelectEmoji?.(em); }}
                          style={{ height: 40, borderRadius: 10, fontSize: 22 }}
                        >
                          {em}
                        </button>
                      ))}
                    </div>
                  </div>
                ))}
              </>
            )}
          </div>
        </div>
      </div>

      {showStudio && (
        <CustomEmojiStudioModal
          onClose={() => setShowStudio(false)}
          onCreated={(em) => {
            void refresh('');
            pickCustom(em);
          }}
          onToast={(msg) => onToast?.(msg)}
        />
      )}
    </>
  );
}

function CustomEmojiSection({
  title,
  items,
  emptyHint,
  onPick,
  onDelete,
}: {
  title: string;
  items: CustomEmojiItem[];
  emptyHint?: string;
  onPick: (em: CustomEmojiItem) => void;
  onDelete?: (id: string) => void;
}) {
  return (
    <div>
      <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--ink-muted)', marginBottom: 8, textTransform: 'uppercase', letterSpacing: '0.05em' }}>
        {title}
      </div>
      {items.length === 0 ? (
        emptyHint ? (
          <div style={{ fontSize: 13, color: 'var(--ink-muted)', padding: '14px 8px', textAlign: 'center' }}>{emptyHint}</div>
        ) : null
      ) : (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(5, 1fr)', gap: 8 }}>
          {items.map((em) => (
            <div key={em.id} style={{ position: 'relative' }}>
              <button
                type="button"
                onClick={() => onPick(em)}
                title={`:${em.shortcode}:`}
                style={{
                  width: '100%',
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  gap: 4,
                  padding: '8px 4px',
                  borderRadius: 12,
                  background: 'var(--bg-subtle)',
                }}
              >
                <img src={em.imageUrl} alt={em.shortcode} style={{ width: 34, height: 34, objectFit: 'contain' }} />
                <span style={{ fontSize: 10, color: 'var(--ink-muted)', maxWidth: '100%', overflow: 'hidden', textOverflow: 'ellipsis', whiteSpace: 'nowrap' }}>
                  :{em.shortcode}:
                </span>
              </button>
              {em.isAnimated && (
                <span style={{ position: 'absolute', top: 4, left: 4, width: 6, height: 6, borderRadius: '50%', background: 'var(--brand)' }} title="Animated" />
              )}
              {onDelete && em.isMine && (
                <button
                  type="button"
                  onClick={(e) => { e.stopPropagation(); onDelete(em.id); }}
                  aria-label="Delete emoji"
                  style={{
                    position: 'absolute',
                    top: 2,
                    right: 2,
                    width: 18,
                    height: 18,
                    borderRadius: '50%',
                    background: 'rgba(10,11,14,0.72)',
                    color: '#FFFFFF',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                  }}
                >
                  <Trash size={10} weight="bold" />
                </button>
              )}
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
