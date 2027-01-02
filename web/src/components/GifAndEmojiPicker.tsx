import { useEffect, useMemo, useRef, useState } from 'react';
import {
  Buildings,
  Clock,
  Flag,
  Heart,
  Lightbulb,
  Lightning,
  MagnifyingGlass,
  Plus,
  Smiley,
  Sparkle,
  Trash,
  UsersThree,
  X,
} from '@phosphor-icons/react';
import emojiCatalogRaw from '../data/kruzEmojis.json';
import {
  deleteCustomEmoji,
  fetchGifAutocomplete,
  fetchGifCategories,
  fetchGifsPage,
  fetchGiphyEmojis,
  formatCustomEmojiToken,
  getRecentGifs,
  getRecentStandardEmojis,
  saveRecentGif,
  saveRecentStandardEmoji,
  useCustomEmojis,
  type CustomEmojiItem,
  type KruzGifCategory,
  type KruzGifItem,
} from '../services/customEmojiStore';
import {
  deleteUserSearchItem,
  fetchUserSearchHistory,
  loadLocalSearchHistory,
  recordUserSearch,
  type UserSearchHistoryItem,
} from '../services/searchHistoryStore';
import { supabase } from '../services/supabase';
import { AppleEmoji } from '../utils/appleEmoji';
import { CustomEmojiStudioModal } from './CustomEmojiStudioModal';
import { StickerCreatorModal } from './StickerCreatorModal';
import { saveStickerToCollection, useStickers, type KruzStickerItem } from '../services/stickerStore';

interface RawEmojiCat {
  id: string;
  label: string;
  i: Array<[string, string, number?]>;
}

const EMOJI_CATEGORIES: RawEmojiCat[] = ((emojiCatalogRaw as unknown as { c?: RawEmojiCat[] }).c || []);
const SKIN_TONES = ['', '\u{1F3FB}', '\u{1F3FC}', '\u{1F3FD}', '\u{1F3FE}', '\u{1F3FF}'];

function applySkinTone(base: string, tone: string): string {
  if (!tone) return base;
  const clean = base.replace(/\uFE0F/g, '');
  if (clean.includes('\u200D')) {
    const idx = clean.indexOf('\u200D');
    return `${clean.slice(0, idx)}${tone}${clean.slice(idx)}`;
  }
  return `${clean}${tone}`;
}

function CategoryGlyph({ id, size = 17 }: { id: string; size?: number }) {
  switch (id) {
    case 'recent': return <Clock size={size} weight="bold" />;
    case 'smileys': return <Smiley size={size} weight="bold" />;
    case 'people': return <UsersThree size={size} weight="bold" />;
    case 'animals': return <Sparkle size={size} weight="bold" />;
    case 'food': return <Heart size={size} weight="bold" />;
    case 'travel': return <Buildings size={size} weight="bold" />;
    case 'activities': return <Lightning size={size} weight="bold" />;
    case 'objects': return <Lightbulb size={size} weight="bold" />;
    case 'symbols': return <Heart size={size} weight="fill" />;
    case 'flags': return <Flag size={size} weight="fill" />;
    default: return <Smiley size={size} weight="bold" />;
  }
}

export function EmojiShortcodeSuggestions({
  query,
  onSelect,
  dmPeerUserId,
}: {
  query: string;
  onSelect: (emoji: CustomEmojiItem) => void;
  dmPeerUserId?: string;
}) {
  const { isPremium, all } = useCustomEmojis(dmPeerUserId);
  const q = query.trim().toLowerCase();
  const matches = useMemo(() => {
    if (!isPremium) return [];
    if (!q) return all.slice(0, 6);
    return all.filter((e) => e.shortcode.toLowerCase().includes(q)).slice(0, 6);
  }, [isPremium, all, q]);

  if (!isPremium || !matches.length) return null;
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
            <strong style={{ fontSize: 13, color: 'var(--ink-primary)' }}>{em.shortcode}</strong>
            <div style={{ fontSize: 11, color: 'var(--ink-muted)' }}>
              {em.isAnimated ? 'GIF emoji' : 'Custom'} · @{em.creatorHandle}
            </div>
          </div>
        </button>
      ))}
    </div>
  );
}

const EMOJI_CAT_SHORT_LABEL: Record<string, string> = {
  recent: 'Recent',
  smileys: 'Smileys',
  people: 'People',
  animals: 'Nature',
  food: 'Food',
  travel: 'Travel',
  activities: 'Activity',
  objects: 'Objects',
  symbols: 'Symbols',
  flags: 'Flags',
};

interface GifAndEmojiPickerProps {
  initialTab?: 'gif' | 'sticker' | 'custom' | 'emoji';
  onSelectGif?: (gif: KruzGifItem) => void;
  onSelectSticker?: (sticker: KruzStickerItem) => void;
  onSelectEmoji?: (emojiText: string) => void;
  onSelectCustomEmoji?: (emoji: CustomEmojiItem) => void;
  onClose: () => void;
  onToast?: (msg: string) => void;
  allowGif?: boolean;
  dmPeerUserId?: string;
  dmPeerLabel?: string;
}

export function GifAndEmojiPicker({
  initialTab = 'gif',
  onSelectGif,
  onSelectSticker,
  onSelectEmoji,
  onSelectCustomEmoji,
  onClose,
  onToast,
  allowGif = true,
  dmPeerUserId,
  dmPeerLabel,
}: GifAndEmojiPickerProps) {
  const [tab, setTab] = useState<'gif' | 'sticker' | 'custom' | 'emoji'>(allowGif ? initialTab : initialTab === 'gif' ? 'custom' : initialTab);
  const [uid, setUid] = useState<string | null>(null);
  const [gifQuery, setGifQuery] = useState('');
  const [gifCategory, setGifCategory] = useState('trending');
  const [gifCats, setGifCats] = useState<KruzGifCategory[]>([
    { id: 'trending', label: 'Trending' },
    { id: 'reactions', label: 'Reactions' },
    { id: 'memes', label: 'Memes' },
    { id: 'campus', label: 'Campus' },
    { id: 'love', label: 'Love' },
    { id: 'laugh', label: 'Laugh' },
    { id: 'anime', label: 'Anime' },
    { id: 'gaming', label: 'Gaming' },
    { id: 'sports', label: 'Sports' },
  ]);
  const [gifs, setGifs] = useState<KruzGifItem[]>([]);
  const [gifNextPos, setGifNextPos] = useState<string | null>(null);
  const [gifProvider, setGifProvider] = useState<string | undefined>(undefined);
  const [gifLoading, setGifLoading] = useState(false);
  const [gifLoadingMore, setGifLoadingMore] = useState(false);
  const [gifSuggestions, setGifSuggestions] = useState<string[]>([]);
  const [gifHistory, setGifHistory] = useState<UserSearchHistoryItem[]>([]);

  const [emojiQuery, setEmojiQuery] = useState('');
  const [unicodeQuery, setUnicodeQuery] = useState('');
  const [activeEmojiCat, setActiveEmojiCat] = useState<string>('smileys');
  const [recentStd, setRecentStd] = useState<string[]>(() => getRecentStandardEmojis());
  const [skinTarget, setSkinTarget] = useState<string | null>(null);

  const [giphyEmojis, setGiphyEmojis] = useState<KruzGifItem[]>([]);
  const [giphyEmojisLoading, setGiphyEmojisLoading] = useState(false);

  const [showStudio, setShowStudio] = useState(false);
  const [showStickerCreator, setShowStickerCreator] = useState(false);
  const [stickerQuery, setStickerQuery] = useState('');
  const { myStickers, discoverStickers, loading: stickersLoading } = useStickers();
  const { isPremium, mine, saved, dmPeer, refresh } = useCustomEmojis(dmPeerUserId);
  const sectionRefs = useRef<Record<string, HTMLDivElement | null>>({});

  useEffect(() => {
    void refresh('', dmPeerUserId);
  }, [dmPeerUserId]);

  useEffect(() => {
    void supabase.auth.getUser().then(({ data }) => {
      const userId = data.user?.id ?? null;
      setUid(userId);
      setGifHistory(loadLocalSearchHistory('gif', userId));
      void fetchUserSearchHistory('gif', 12, userId).then(setGifHistory);
    });
    void fetchGifCategories().then((cats) => {
      if (cats.length) setGifCats(cats);
    });
  }, []);

  // Load GIFs (with debounce on typing + record settled searches)
  useEffect(() => {
    if (tab !== 'gif' || !allowGif) return;
    let active = true;
    const cleanQ = gifQuery.trim();
    setGifLoading(true);
    const t = window.setTimeout(() => {
      void fetchGifsPage(cleanQ, gifCategory, 24).then((page) => {
        if (!active) return;
        setGifs(page.items);
        setGifNextPos(page.nextPos || null);
        setGifProvider(page.provider);
        setGifLoading(false);
      });
      if (cleanQ) {
        void fetchGifAutocomplete(cleanQ).then((s) => {
          if (active) setGifSuggestions(s);
        });
      } else {
        setGifSuggestions([]);
      }
    }, cleanQ ? 220 : 0);

    const histTimer = cleanQ.length >= 2
      ? window.setTimeout(() => {
          void recordUserSearch({ scope: 'gif', query: cleanQ, resultType: 'gif', userId: uid }).then(setGifHistory);
        }, 1200)
      : null;

    return () => {
      active = false;
      window.clearTimeout(t);
      if (histTimer) window.clearTimeout(histTimer);
    };
  }, [tab, gifQuery, gifCategory, allowGif, uid]);

  // Load GIPHY Animated Emojis in Custom tab
  useEffect(() => {
    if (tab !== 'custom') return;
    let active = true;
    setGiphyEmojisLoading(true);
    const t = window.setTimeout(() => {
      void fetchGiphyEmojis(emojiQuery.trim(), 24).then((page) => {
        if (!active) return;
        setGiphyEmojis(page.items);
        setGiphyEmojisLoading(false);
      });
    }, emojiQuery.trim() ? 220 : 0);
    return () => {
      active = false;
      window.clearTimeout(t);
    };
  }, [tab, emojiQuery]);

  const loadMoreGifs = async () => {
    if (!gifNextPos || gifLoadingMore) return;
    setGifLoadingMore(true);
    const page = await fetchGifsPage(gifQuery.trim(), gifCategory, 24, gifNextPos);
    setGifs((prev) => {
      const seen = new Set(prev.map((x) => x.id));
      return [...prev, ...page.items.filter((x) => !seen.has(x.id))];
    });
    setGifNextPos(page.nextPos || null);
    setGifLoadingMore(false);
  };

  const recentGifs = useMemo(() => (tab === 'gif' ? getRecentGifs() : []), [tab]);

  const filterEmojis = (list: CustomEmojiItem[]) => {
    const q = emojiQuery.trim().toLowerCase();
    if (!q) return list;
    return list.filter((e) => e.shortcode.toLowerCase().includes(q));
  };

  const fMine = filterEmojis(mine);
  const fDmPeer = filterEmojis(dmPeer);
  const fSaved = filterEmojis(saved);

  const pickCustom = (em: CustomEmojiItem) => {
    if (onSelectCustomEmoji) onSelectCustomEmoji(em);
    else onSelectEmoji?.(formatCustomEmojiToken(em));
  };

  const pickUnicode = (em: string) => {
    saveRecentStandardEmoji(em);
    setRecentStd(getRecentStandardEmojis());
    onSelectEmoji?.(em);
  };

  const filteredUnicodeCats = useMemo(() => {
    const q = unicodeQuery.trim().toLowerCase();
    if (!q) return EMOJI_CATEGORIES;
    return EMOJI_CATEGORIES.map((cat) => ({
      ...cat,
      i: cat.i.filter(([em, name]) => name.includes(q) || em === q),
    })).filter((cat) => cat.i.length > 0);
  }, [unicodeQuery]);

  return (
    <>
      <div className="sheet-backdrop" style={{ zIndex: 270 }} onClick={onClose}>
        <div
          className="sheet-panel"
          style={{ maxWidth: 560, margin: '0 auto', height: '76dvh', maxHeight: 'min(90dvh, calc(100% - 20px))' }}
          onClick={(e) => e.stopPropagation()}
        >
          <div className="sheet-handle" />
          <div className="sheet-header" style={{ gap: 10 }}>
            <div style={{ display: 'flex', gap: 4, flex: 1, background: 'var(--bg-subtle)', padding: 3, borderRadius: 11 }}>
              {([
                ...(allowGif ? (['gif'] as const) : []),
                ...(onSelectSticker ? (['sticker'] as const) : []),
                'custom',
                'emoji',
              ] as const).map((id) => {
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
                    {id === 'gif' ? 'GIFs' : id === 'sticker' ? 'Stickers' : id === 'custom' ? <><Sparkle size={13} weight="fill" /> Custom</> : <><Smiley size={13} weight="bold" /> Emoji</>}
                  </button>
                );
              })}
            </div>
            <button type="button" className="icon-btn" onClick={onClose} aria-label="Close">
              <X size={18} weight="bold" />
            </button>
          </div>

          <div className="sheet-body" style={{ paddingTop: 10, gap: 10 }}>
            {tab === 'sticker' && onSelectSticker && (() => {
              const q = stickerQuery.trim().toLowerCase();
              const myIds = new Set(myStickers.map((s) => s.id));
              const fMineS = q
                ? myStickers.filter((s) => s.title.toLowerCase().includes(q) || s.packName.toLowerCase().includes(q))
                : myStickers;
              const fDiscS = discoverStickers
                .filter((s) => !myIds.has(s.id))
                .filter((s) => !q || s.title.toLowerCase().includes(q) || s.packName.toLowerCase().includes(q));
              return (
                <>
                  <div className="search-pill" style={{ background: 'var(--bg-subtle)', height: 38, flexShrink: 0 }}>
                    <MagnifyingGlass size={15} weight="bold" />
                    <input
                      value={stickerQuery}
                      onChange={(e) => setStickerQuery(e.target.value)}
                      placeholder="Search stickers..."
                      style={{ fontSize: 13.5 }}
                    />
                    {stickerQuery && (
                      <button type="button" onClick={() => setStickerQuery('')} style={{ color: 'var(--ink-muted)' }}>
                        <X size={13} weight="bold" />
                      </button>
                    )}
                  </div>

                  <button
                    type="button"
                    onClick={() => setShowStickerCreator(true)}
                    style={{
                      width: '100%',
                      display: 'flex',
                      alignItems: 'center',
                      gap: 10,
                      padding: '10px 12px',
                      borderRadius: 14,
                      background: 'rgba(255,79,4,0.12)',
                      border: '1px solid rgba(255,79,4,0.35)',
                      textAlign: 'left',
                      flexShrink: 0,
                    }}
                  >
                    <span style={{ width: 32, height: 32, borderRadius: '50%', background: 'var(--brand)', color: '#fff', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                      <Plus size={17} weight="bold" />
                    </span>
                    <span style={{ display: 'flex', flexDirection: 'column', minWidth: 0 }}>
                      <strong style={{ fontSize: 13.5, color: 'var(--ink-primary)' }}>Create sticker</strong>
                      <span style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>Turn any photo or short video (up to 10s) into a sticker — free for everyone</span>
                    </span>
                  </button>

                  <div style={{ overflowY: 'auto', flex: 1, display: 'flex', flexDirection: 'column', gap: 12, paddingBottom: 16 }}>
                    <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--ink-secondary)' }}>
                      My Stickers ({fMineS.length})
                    </div>
                    {stickersLoading ? (
                      <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', padding: '12px 0' }}>Loading stickers...</div>
                    ) : fMineS.length === 0 ? (
                      <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>
                        No stickers yet. Tap Create sticker above or tap any sticker in chat to save it here.
                      </div>
                    ) : (
                      <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, minmax(0, 1fr))', gap: 10 }}>
                        {fMineS.map((st) => (
                          <button
                            key={st.id}
                            type="button"
                            onClick={() => onSelectSticker(st)}
                            style={{
                              aspectRatio: '1',
                              borderRadius: 12,
                              background: 'var(--bg-card)',
                              padding: 6,
                              display: 'flex',
                              alignItems: 'center',
                              justifyContent: 'center',
                            }}
                          >
                            <img src={st.imageUrl} alt={st.title || 'Sticker'} style={{ width: '100%', height: '100%', objectFit: 'contain' }} />
                          </button>
                        ))}
                      </div>
                    )}

                    {fDiscS.length > 0 && (
                      <>
                        <div style={{ fontSize: 12, fontWeight: 700, color: 'var(--ink-secondary)', marginTop: 4 }}>
                          Community Stickers
                        </div>
                        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(4, minmax(0, 1fr))', gap: 10 }}>
                          {fDiscS.map((st) => (
                            <button
                              key={st.id}
                              type="button"
                              onClick={() => {
                                onSelectSticker(st);
                                void saveStickerToCollection({ stickerId: st.id });
                              }}
                              style={{
                                aspectRatio: '1',
                                borderRadius: 12,
                                background: 'var(--bg-card)',
                                padding: 6,
                                display: 'flex',
                                alignItems: 'center',
                                justifyContent: 'center',
                              }}
                            >
                              <img src={st.imageUrl} alt={st.title || 'Sticker'} style={{ width: '100%', height: '100%', objectFit: 'contain' }} />
                            </button>
                          ))}
                        </div>
                      </>
                    )}
                  </div>

                  {showStickerCreator && (
                    <StickerCreatorModal
                      onCreated={() => setShowStickerCreator(false)}
                      onClose={() => setShowStickerCreator(false)}
                      onToast={onToast}
                    />
                  )}
                </>
              );
            })()}
            {tab === 'gif' && allowGif && (
              <>
                <div className="search-pill" style={{ background: 'var(--bg-subtle)', height: 38, flexShrink: 0 }}>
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

                {gifQuery.trim() && gifSuggestions.length > 0 && (
                  <div className="h-scroll" style={{ gap: 6, flexShrink: 0 }}>
                    {gifSuggestions.map((sug) => (
                      <button
                        key={sug}
                        type="button"
                        className="chip"
                        onClick={() => setGifQuery(sug)}
                      >
                        {sug}
                      </button>
                    ))}
                  </div>
                )}

                {!gifQuery.trim() && (
                  <div className="h-scroll" style={{ gap: 6, flexShrink: 0 }}>
                    {gifCats.map((cat) => {
                      const active = gifCategory === cat.id;
                      return (
                        <button
                          key={cat.id}
                          type="button"
                          onClick={() => setGifCategory(cat.id)}
                          style={{
                            flexShrink: 0,
                            padding: '6px 12px',
                            borderRadius: 99,
                            fontSize: 12.5,
                            fontWeight: 600,
                            border: `1px solid ${active ? 'var(--brand)' : 'var(--border-hairline)'}`,
                            background: active ? 'var(--brand)' : 'var(--bg-card)',
                            color: active ? '#FFFFFF' : 'var(--ink-primary)',
                          }}
                        >
                          {cat.label}
                        </button>
                      );
                    })}
                  </div>
                )}

                {!gifQuery.trim() && gifHistory.length > 0 && (
                  <div className="h-scroll" style={{ gap: 6, flexShrink: 0 }}>
                    {gifHistory.slice(0, 10).map((item) => (
                      <span
                        key={item.id}
                        style={{
                          flexShrink: 0,
                          height: 28,
                          borderRadius: 99,
                          background: 'var(--bg-subtle)',
                          border: '1px solid var(--border-hairline)',
                          display: 'inline-flex',
                          alignItems: 'center',
                          gap: 5,
                          padding: '0 8px 0 10px',
                          fontSize: 12,
                        }}
                      >
                        <button type="button" onClick={() => setGifQuery(item.query)} style={{ color: 'var(--ink-primary)', display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                          <Clock size={11} color="var(--ink-muted)" /> {item.query}
                        </button>
                        <button
                          type="button"
                          aria-label="Remove search"
                          onClick={() => void deleteUserSearchItem('gif', item, uid).then(setGifHistory)}
                          style={{ color: 'var(--ink-muted)', display: 'flex' }}
                        >
                          <X size={10} weight="bold" />
                        </button>
                      </span>
                    ))}
                  </div>
                )}

                {!gifQuery.trim() && gifCategory === 'trending' && recentGifs.length > 0 && (
                  <div style={{ flexShrink: 0 }}>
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
                    No GIFs found{gifQuery.trim() ? ` for “${gifQuery.trim()}”` : ''}.
                  </div>
                ) : (
                  <>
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
                    {gifNextPos && (
                      <button
                        type="button"
                        onClick={() => void loadMoreGifs()}
                        disabled={gifLoadingMore}
                        style={{
                          width: '100%',
                          height: 38,
                          borderRadius: 99,
                          background: 'var(--bg-card)',
                          border: '1px solid var(--border-hairline)',
                          color: 'var(--ink-primary)',
                          fontSize: 13,
                          fontWeight: 700,
                          flexShrink: 0,
                        }}
                      >
                        {gifLoadingMore ? 'Loading...' : 'Load more GIFs'}
                      </button>
                    )}
                    <div style={{ textAlign: 'center', fontSize: 10.5, fontWeight: 700, letterSpacing: '0.06em', color: 'var(--ink-muted)', paddingTop: 2 }}>
                      {gifProvider === 'giphy' ? 'POWERED BY GIPHY' : 'POWERED BY KRUZ · GIPHY READY'}
                    </div>
                  </>
                )}
              </>
            )}

            {tab === 'custom' && (
              <>
                {!isPremium ? (
                  <div
                    style={{
                      padding: 20,
                      borderRadius: 16,
                      background: 'var(--bg-card)',
                      border: '1px solid rgba(255,79,4,0.35)',
                      textAlign: 'center',
                      display: 'flex',
                      flexDirection: 'column',
                      alignItems: 'center',
                      gap: 8,
                    }}
                  >
                    <strong style={{ fontSize: 15.5, fontWeight: 800 }}>Custom Emojis · Kruz Premium</strong>
                    <span style={{ fontSize: 12.5, color: 'var(--ink-secondary)', lineHeight: 1.5 }}>
                      Upgrade to Kruz Premium or above to create static & animated custom emojis, copy emojis you see, and share them in 1:1 DMs.
                    </span>
                  </div>
                ) : (
                  <>
                    <div style={{ display: 'flex', gap: 8, alignItems: 'center', flexShrink: 0 }}>
                      <div className="search-pill" style={{ background: 'var(--bg-subtle)', height: 38, flex: 1 }}>
                        <MagnifyingGlass size={15} weight="bold" />
                        <input
                          value={emojiQuery}
                          onChange={(e) => setEmojiQuery(e.target.value)}
                          placeholder="Search custom or animated emojis"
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
                    {fDmPeer.length > 0 && (
                      <CustomEmojiSection
                        title={`${dmPeerLabel ? `${dmPeerLabel}'s` : 'Shared in this DM'} emojis`}
                        items={fDmPeer}
                        onPick={pickCustom}
                      />
                    )}
                    {fSaved.length > 0 && (
                      <CustomEmojiSection title="Copied emojis" items={fSaved} onPick={pickCustom} />
                    )}
                    {fMine.length === 0 && fDmPeer.length === 0 && fSaved.length === 0 && (
                      <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', padding: '6px 0' }}>
                        No custom emojis yet. Tap Create to upload an image or animated GIF.
                      </div>
                    )}
                  </>
                )}

                <div>
                  <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--ink-muted)', marginBottom: 6, textTransform: 'uppercase', letterSpacing: '0.05em' }}>
                    Animated Emoji · GIPHY
                  </div>
                  {giphyEmojisLoading ? (
                    <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', padding: '6px 0' }}>Loading animated emojis...</div>
                  ) : giphyEmojis.length === 0 ? (
                    <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', padding: '6px 0' }}>Connect GIPHY API key on backend for live animated emojis.</div>
                  ) : (
                    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(6, 1fr)', gap: 6 }}>
                      {giphyEmojis.map((g) => (
                        <button
                          key={g.id}
                          type="button"
                          onClick={() => {
                            if (allowGif && onSelectGif) {
                              saveRecentGif(g);
                              onSelectGif(g);
                              onClose();
                            }
                          }}
                          style={{ height: 48, borderRadius: 10, background: 'var(--bg-subtle)', padding: 4, display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                          title={g.title}
                        >
                          <img src={g.previewUrl || g.url} alt={g.title} loading="lazy" style={{ width: '100%', height: '100%', objectFit: 'contain' }} />
                        </button>
                      ))}
                    </div>
                  )}
                </div>
              </>
            )}

            {tab === 'emoji' && (
              <>
                <div className="search-pill" style={{ background: 'var(--bg-subtle)', height: 36, flexShrink: 0 }}>
                  <MagnifyingGlass size={14} weight="bold" />
                  <input
                    value={unicodeQuery}
                    onChange={(e) => setUnicodeQuery(e.target.value)}
                    placeholder="Search all emojis..."
                    style={{ fontSize: 13 }}
                  />
                  {unicodeQuery && (
                    <button type="button" onClick={() => setUnicodeQuery('')} style={{ color: 'var(--ink-muted)' }}>
                      <X size={12} weight="bold" />
                    </button>
                  )}
                </div>

                {!unicodeQuery.trim() && (
                  <div
                    style={{
                      display: 'flex',
                      alignItems: 'center',
                      gap: 6,
                      overflowX: 'auto',
                      padding: '2px 0 6px',
                      flexShrink: 0,
                      scrollbarWidth: 'none',
                    }}
                  >
                    {[...(recentStd.length > 0 ? ['recent'] : []), ...EMOJI_CATEGORIES.map((c) => c.id)].map((cid) => {
                      const selected = activeEmojiCat === cid;
                      return (
                        <button
                          key={cid}
                          type="button"
                          aria-label={EMOJI_CAT_SHORT_LABEL[cid] || cid}
                          onClick={() => {
                            setActiveEmojiCat(cid);
                            sectionRefs.current[cid]?.scrollIntoView({ behavior: 'smooth', block: 'start' });
                          }}
                          style={{
                            flexShrink: 0,
                            display: 'inline-flex',
                            alignItems: 'center',
                            gap: 5,
                            padding: '6px 11px',
                            borderRadius: 999,
                            background: selected ? 'var(--brand)' : 'var(--bg-card)',
                            border: selected ? '1px solid var(--brand)' : '1px solid var(--border-hairline)',
                            color: selected ? '#FFFFFF' : 'var(--ink-secondary)',
                            fontSize: 11.5,
                            fontWeight: selected ? 700 : 600,
                            whiteSpace: 'nowrap',
                          }}
                        >
                          <CategoryGlyph id={cid} size={13} />
                          <span>{EMOJI_CAT_SHORT_LABEL[cid] || cid}</span>
                        </button>
                      );
                    })}
                  </div>
                )}

                {!unicodeQuery.trim() && recentStd.length > 0 && (
                  <div ref={(el) => { sectionRefs.current.recent = el; }}>
                    <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--ink-muted)', marginBottom: 4, textTransform: 'uppercase', letterSpacing: '0.05em' }}>
                      Recent
                    </div>
                    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(8, 1fr)', gap: 2 }}>
                      {recentStd.map((em) => (
                        <button
                          key={`re-${em}`}
                          type="button"
                          onClick={() => pickUnicode(em)}
                          style={{ height: 40, borderRadius: 10, display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                        >
                          <AppleEmoji emoji={em} size={26} />
                        </button>
                      ))}
                    </div>
                  </div>
                )}

                {filteredUnicodeCats.map((cat) => (
                  <div key={cat.id} ref={(el) => { sectionRefs.current[cat.id] = el; }}>
                    <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--ink-muted)', marginBottom: 4, textTransform: 'uppercase', letterSpacing: '0.05em' }}>
                      {cat.label}
                    </div>
                    <div style={{ display: 'grid', gridTemplateColumns: 'repeat(8, 1fr)', gap: 2 }}>
                      {cat.i.map(([em, name, skinFlag]) => (
                        <button
                          key={`${cat.id}-${em}`}
                          type="button"
                          title={skinFlag ? `${name} (Right-click for skin tones)` : name}
                          onClick={() => pickUnicode(em)}
                          onContextMenu={(e) => {
                            if (skinFlag) {
                              e.preventDefault();
                              setSkinTarget(em);
                            }
                          }}
                          style={{ height: 40, borderRadius: 10, display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                        >
                          <AppleEmoji emoji={em} size={26} />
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

      {skinTarget && (
        <div
          className="sheet-backdrop"
          style={{ zIndex: 280, alignItems: 'center', justifyContent: 'center' }}
          onClick={() => setSkinTarget(null)}
        >
          <div
            onClick={(e) => e.stopPropagation()}
            style={{
              display: 'flex',
              gap: 6,
              padding: '10px 12px',
              borderRadius: 18,
              background: 'var(--bg-card)',
              border: '1px solid var(--border-strong)',
            }}
          >
            {SKIN_TONES.map((tone, idx) => {
              const v = applySkinTone(skinTarget, tone);
              return (
                <button
                  key={idx}
                  type="button"
                  onClick={() => {
                    pickUnicode(v);
                    setSkinTarget(null);
                  }}
                  style={{ width: 42, height: 42, borderRadius: 10, display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                >
                  <AppleEmoji emoji={v} size={30} />
                </button>
              );
            })}
          </div>
        </div>
      )}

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
      <div style={{ fontSize: 11, fontWeight: 700, color: 'var(--ink-muted)', marginBottom: 6, textTransform: 'uppercase', letterSpacing: '0.05em' }}>
        {title}
      </div>
      {items.length === 0 ? (
        emptyHint ? <div style={{ fontSize: 12.5, color: 'var(--ink-muted)', padding: '6px 0' }}>{emptyHint}</div> : null
      ) : (
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(5, 1fr)', gap: 8 }}>
          {items.map((em) => (
            <div key={em.id} style={{ position: 'relative' }}>
              <button
                type="button"
                title={em.shortcode}
                onClick={() => onPick(em)}
                style={{
                  width: '100%',
                  aspectRatio: '1',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  padding: 8,
                  borderRadius: 12,
                  background: 'var(--bg-subtle)',
                  border: '1px solid var(--border-hairline)',
                }}
              >
                <img src={em.imageUrl} alt={em.shortcode} style={{ width: '100%', height: '100%', objectFit: 'contain' }} />
              </button>
              {onDelete && (
                <button
                  type="button"
                  aria-label="Delete emoji"
                  onClick={(e) => {
                    e.stopPropagation();
                    onDelete(em.id);
                  }}
                  style={{
                    position: 'absolute',
                    top: 4,
                    right: 4,
                    width: 18,
                    height: 18,
                    borderRadius: '50%',
                    background: 'rgba(10,11,14,0.72)',
                    color: '#fff',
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
