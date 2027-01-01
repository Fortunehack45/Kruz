import { useCallback, useEffect, useState } from 'react';
import {
  ChatCircle,
  Fire,
  GraduationCap,
  Heart,
  ShieldCheck,
  SlidersHorizontal,
  Sparkle,
  Star,
  X,
} from '@phosphor-icons/react';
import {
  fetchSparkDeck,
  fetchSparkMatches,
  submitSparkAction,
  upsertDatingProfile,
  type SparkCard,
  type SparkIntent,
  type SparkMatchItem,
} from '../services/kruzApi';
import { Avatar } from './Avatar';
import { VerifiedSeal } from './Icons';

const INTENT_OPTIONS: { id: SparkIntent; label: string }[] = [
  { id: 'vibing', label: 'Just vibing' },
  { id: 'study_date', label: 'Study date' },
  { id: 'dating', label: 'Dating' },
  { id: 'friends', label: 'New friends' },
];

interface CampusSparkPanelProps {
  campus: string;
  onToast: (msg: string) => void;
  onOpenChat?: (conversationId: string) => void;
}

/**
 * Low-key opt-in 18+ campus dating ("Campus Spark") in Kruz's Flame/Obsidian visual language.
 * Users who never enable Spark never appear in the deck.
 */
export function CampusSparkPanel({ campus, onToast, onOpenChat }: CampusSparkPanelProps) {
  const [loading, setLoading] = useState(true);
  const [enabled, setEnabled] = useState(false);
  const [view, setView] = useState<'deck' | 'matches' | 'setup'>('deck');
  const [cards, setCards] = useState<SparkCard[]>([]);
  const [matches, setMatches] = useState<SparkMatchItem[]>([]);
  const [matchCelebrate, setMatchCelebrate] = useState<{
    peerName: string;
    peerAvatar?: string;
    source: 'spark' | 'secret_crush';
    conversationId?: string;
  } | null>(null);

  // Setup state
  const [intent, setIntent] = useState<SparkIntent>('vibing');
  const [gender, setGender] = useState<'woman' | 'man' | 'nonbinary' | 'prefer_not_to_say'>('prefer_not_to_say');
  const [interestedIn, setInterestedIn] = useState<'everyone' | 'women' | 'men' | 'nonbinary'>('everyone');
  const [campusOnly, setCampusOnly] = useState(false);
  const [hideFollowing, setHideFollowing] = useState(true);
  const [bioSpark, setBioSpark] = useState('');
  const [saving, setSaving] = useState(false);
  const [busyAction, setBusyAction] = useState(false);

  const loadAll = useCallback(async () => {
    setLoading(true);
    try {
      const [deck, myMatches] = await Promise.all([fetchSparkDeck(20), fetchSparkMatches()]);
      setEnabled(deck.enabled);
      setCards(deck.cards);
      setMatches(myMatches);
      if (deck.myProfile) {
        setIntent((deck.myProfile.intent || 'vibing') as SparkIntent);
        setGender((deck.myProfile.gender || 'prefer_not_to_say') as any);
        setInterestedIn((deck.myProfile.interested_in || 'everyone') as any);
        setCampusOnly(Boolean(deck.myProfile.campus_only));
        setHideFollowing(Boolean(deck.myProfile.hide_following));
        setBioSpark(String(deck.myProfile.bio_spark || ''));
      }
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  const handleSaveSetup = async (nextEnabled = true) => {
    setSaving(true);
    const res = await upsertDatingProfile({
      enabled: nextEnabled,
      intent,
      gender,
      interestedIn,
      campusOnly,
      hideFollowing,
      bioSpark: bioSpark.trim(),
    });
    setSaving(false);
    if (!res.ok) {
      onToast(res.error || 'Could not update Spark preferences.');
      return;
    }
    onToast(nextEnabled ? 'Campus Spark is live!' : 'Campus Spark paused.');
    setView('deck');
    await loadAll();
  };

  const handleSwipe = async (action: 'pass' | 'like' | 'super_spark') => {
    const current = cards[0];
    if (!current || busyAction) return;
    setBusyAction(true);
    setCards((prev) => prev.slice(1));
    const res = await submitSparkAction(current.userId, action);
    setBusyAction(false);
    if (!res.ok) {
      onToast(res.error || 'Could not send Spark.');
      return;
    }
    if (res.matched) {
      setMatchCelebrate({
        peerName: res.peer?.displayName || current.displayName,
        peerAvatar: res.peer?.avatarUrl || current.avatarUrl,
        source: res.matchSource || 'spark',
        conversationId: res.conversationId,
      });
      void fetchSparkMatches().then(setMatches);
    } else if (action === 'super_spark') {
      onToast('Super Spark sent quietly.');
    }
  };

  if (loading) {
    return (
      <div style={{ flex: 1, display: 'flex', alignItems: 'center', justifyContent: 'center', color: 'rgba(255,255,255,0.6)', fontSize: 14, fontWeight: 600 }}>
        Loading Campus Spark...
      </div>
    );
  }

  if (!enabled || view === 'setup') {
    return (
      <div style={{ flex: 1, overflowY: 'auto', padding: '80px 20px 40px', maxWidth: 460, width: '100%', margin: '0 auto', color: '#F5F5F7' }}>
        <div style={{ display: 'inline-flex', alignItems: 'center', gap: 6, padding: '6px 12px', borderRadius: 999, background: 'rgba(255,79,4,0.16)', color: '#FF7A45', fontSize: 12, fontWeight: 800, marginBottom: 14 }}>
          <Sparkle size={14} weight="fill" /> 18+ OPT-IN · LOW-KEY
        </div>
        <h2 style={{ fontSize: 28, fontWeight: 900, letterSpacing: '-0.03em', margin: '0 0 8px' }}>
          Campus Spark
        </h2>
        <p style={{ fontSize: 14, lineHeight: 1.5, color: 'rgba(255,255,255,0.68)', margin: '0 0 22px' }}>
          Meet students across {campus === 'ALL' ? 'Nigerian campuses' : campus} at your own pace. Completely hidden unless you opt in — and crushes stay silent unless mutual.
        </p>

        <div style={{ marginBottom: 18 }}>
          <div style={{ fontSize: 12, fontWeight: 800, color: 'rgba(255,255,255,0.6)', textTransform: 'uppercase', letterSpacing: '0.06em', marginBottom: 8 }}>What are you looking for?</div>
          <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8 }}>
            {INTENT_OPTIONS.map((opt) => {
              const active = intent === opt.id;
              return (
                <button
                  key={opt.id}
                  type="button"
                  onClick={() => setIntent(opt.id)}
                  style={{
                    padding: '9px 14px',
                    borderRadius: 999,
                    fontSize: 13,
                    fontWeight: 700,
                    background: active ? '#FF4F04' : 'rgba(255,255,255,0.08)',
                    color: active ? '#FFFFFF' : 'rgba(255,255,255,0.85)',
                    border: active ? '1px solid #FF4F04' : '1px solid rgba(255,255,255,0.12)',
                    cursor: 'pointer',
                  }}
                >
                  {opt.label}
                </button>
              );
            })}
          </div>
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10, marginBottom: 18 }}>
          <label style={{ display: 'flex', flexDirection: 'column', gap: 6, fontSize: 12, fontWeight: 700, color: 'rgba(255,255,255,0.65)' }}>
            I am
            <select
              value={gender}
              onChange={(e) => setGender(e.target.value as any)}
              style={{ height: 42, borderRadius: 12, padding: '0 10px', background: '#1A1A20', color: '#FFFFFF', border: '1px solid rgba(255,255,255,0.12)', fontSize: 13.5 }}
            >
              <option value="prefer_not_to_say">Prefer not to say</option>
              <option value="woman">Woman</option>
              <option value="man">Man</option>
              <option value="nonbinary">Non-binary</option>
            </select>
          </label>
          <label style={{ display: 'flex', flexDirection: 'column', gap: 6, fontSize: 12, fontWeight: 700, color: 'rgba(255,255,255,0.65)' }}>
            Show me
            <select
              value={interestedIn}
              onChange={(e) => setInterestedIn(e.target.value as any)}
              style={{ height: 42, borderRadius: 12, padding: '0 10px', background: '#1A1A20', color: '#FFFFFF', border: '1px solid rgba(255,255,255,0.12)', fontSize: 13.5 }}
            >
              <option value="everyone">Everyone</option>
              <option value="women">Women</option>
              <option value="men">Men</option>
              <option value="nonbinary">Non-binary</option>
            </select>
          </label>
        </div>

        <label style={{ display: 'flex', flexDirection: 'column', gap: 6, fontSize: 12, fontWeight: 700, color: 'rgba(255,255,255,0.65)', marginBottom: 16 }}>
          Spark line (optional)
          <input
            type="text"
            maxLength={140}
            value={bioSpark}
            onChange={(e) => setBioSpark(e.target.value)}
            placeholder="Best suya spot near campus? I'm listening."
            style={{ height: 44, borderRadius: 12, padding: '0 14px', background: '#1A1A20', color: '#FFFFFF', border: '1px solid rgba(255,255,255,0.12)', fontSize: 14, outline: 'none' }}
          />
        </label>

        <div style={{ display: 'flex', flexDirection: 'column', gap: 10, marginBottom: 22 }}>
          <button
            type="button"
            onClick={() => setCampusOnly((v) => !v)}
            style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '12px 14px', borderRadius: 14, background: 'rgba(255,255,255,0.06)', border: '1px solid rgba(255,255,255,0.1)', color: '#fff', fontSize: 13.5, fontWeight: 600, cursor: 'pointer' }}
          >
            <span>Only show my campus ({campus})</span>
            <span style={{ color: campusOnly ? '#FF4F04' : 'rgba(255,255,255,0.4)', fontWeight: 800 }}>{campusOnly ? 'ON' : 'OFF'}</span>
          </button>
          <button
            type="button"
            onClick={() => setHideFollowing((v) => !v)}
            style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '12px 14px', borderRadius: 14, background: 'rgba(255,255,255,0.06)', border: '1px solid rgba(255,255,255,0.1)', color: '#fff', fontSize: 13.5, fontWeight: 600, cursor: 'pointer' }}
          >
            <span>Hide people I already follow</span>
            <span style={{ color: hideFollowing ? '#FF4F04' : 'rgba(255,255,255,0.4)', fontWeight: 800 }}>{hideFollowing ? 'ON' : 'OFF'}</span>
          </button>
        </div>

        <button
          type="button"
          disabled={saving}
          onClick={() => void handleSaveSetup(true)}
          style={{ width: '100%', height: 50, borderRadius: 999, background: '#FF4F04', color: '#FFFFFF', fontSize: 15, fontWeight: 800, border: 'none', cursor: saving ? 'wait' : 'pointer' }}
        >
          {saving ? 'Saving...' : enabled ? 'Save Spark Preferences' : 'Turn On Campus Spark'}
        </button>

        {enabled && (
          <div style={{ display: 'flex', gap: 10, marginTop: 12 }}>
            <button
              type="button"
              onClick={() => setView('deck')}
              style={{ flex: 1, height: 42, borderRadius: 999, background: 'rgba(255,255,255,0.08)', color: '#fff', fontSize: 13.5, fontWeight: 700, border: 'none', cursor: 'pointer' }}
            >
              Back
            </button>
            <button
              type="button"
              onClick={() => void handleSaveSetup(false)}
              style={{ flex: 1, height: 42, borderRadius: 999, background: 'rgba(239,68,68,0.16)', color: '#F87171', fontSize: 13.5, fontWeight: 700, border: 'none', cursor: 'pointer' }}
            >
              Pause Spark
            </button>
          </div>
        )}
        <div style={{ marginTop: 14, display: 'flex', alignItems: 'center', gap: 6, fontSize: 11.5, color: 'rgba(255,255,255,0.48)' }}>
          <ShieldCheck size={14} weight="fill" /> Strictly 18+ · Unmatch or pause anytime.
        </div>
      </div>
    );
  }

  const top = cards[0];

  return (
    <div style={{ flex: 1, display: 'flex', flexDirection: 'column', alignItems: 'center', padding: '72px 16px 24px', overflowY: 'auto', position: 'relative' }}>
      {/* Sub-navigation */}
      <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 16, width: '100%', maxWidth: 400, justifyContent: 'space-between' }}>
        <div style={{ display: 'flex', gap: 6, background: 'rgba(255,255,255,0.08)', padding: 4, borderRadius: 999 }}>
          <button
            type="button"
            onClick={() => setView('deck')}
            style={{ padding: '6px 14px', borderRadius: 999, fontSize: 12.5, fontWeight: 800, background: view === 'deck' ? '#FF4F04' : 'transparent', color: '#fff', border: 'none', cursor: 'pointer' }}
          >
            Discover
          </button>
          <button
            type="button"
            onClick={() => setView('matches')}
            style={{ padding: '6px 14px', borderRadius: 999, fontSize: 12.5, fontWeight: 800, background: view === 'matches' ? '#FF4F04' : 'transparent', color: '#fff', border: 'none', cursor: 'pointer' }}
          >
            Matches {matches.length > 0 ? `(${matches.length})` : ''}
          </button>
        </div>
        <button
          type="button"
          onClick={() => setView('setup')}
          aria-label="Spark preferences"
          style={{ width: 36, height: 36, borderRadius: '50%', background: 'rgba(255,255,255,0.08)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', cursor: 'pointer' }}
        >
          <SlidersHorizontal size={17} weight="bold" />
        </button>
      </div>

      {view === 'matches' ? (
        <div style={{ width: '100%', maxWidth: 400, display: 'flex', flexDirection: 'column', gap: 10 }}>
          {matches.length === 0 ? (
            <div style={{ textAlign: 'center', padding: '56px 20px', color: 'rgba(255,255,255,0.58)', fontSize: 14 }}>
              No matches yet. Send a Spark or drop a Secret Crush on someone's profile.
            </div>
          ) : (
            matches.map((m) => (
              <div
                key={m.matchId}
                style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: 12, borderRadius: 18, background: '#141418', border: '1px solid rgba(255,255,255,0.08)' }}
              >
                <div style={{ display: 'flex', alignItems: 'center', gap: 12 }}>
                  <Avatar initials={m.peer.displayName.slice(0, 2).toUpperCase()} src={m.peer.avatarUrl} color="#FF4F04" size={46} />
                  <div>
                    <div style={{ fontSize: 14.5, fontWeight: 800, color: '#fff' }}>{m.peer.displayName}</div>
                    <div style={{ fontSize: 12, color: 'rgba(255,255,255,0.58)' }}>
                      @{m.peer.handle} · {m.matchSource === 'secret_crush' ? 'Mutual Crush' : m.peer.campus}
                    </div>
                  </div>
                </div>
                {m.conversationId && onOpenChat && (
                  <button
                    type="button"
                    onClick={() => onOpenChat(m.conversationId!)}
                    style={{ height: 34, padding: '0 14px', borderRadius: 999, background: '#FF4F04', color: '#fff', fontSize: 12.5, fontWeight: 800, display: 'inline-flex', alignItems: 'center', gap: 5, border: 'none', cursor: 'pointer' }}
                  >
                    <ChatCircle size={14} weight="fill" /> Hi
                  </button>
                )}
              </div>
            ))
          )}
        </div>
      ) : top ? (
        <>
          <div
            style={{
              width: '100%',
              maxWidth: 380,
              borderRadius: 28,
              overflow: 'hidden',
              background: '#141418',
              border: '1px solid rgba(255,255,255,0.1)',
              boxShadow: '0 24px 60px rgba(0,0,0,0.45)',
            }}
          >
            <div style={{ position: 'relative', aspectRatio: '3/4', background: 'linear-gradient(155deg,#1E1E26,#0C0C0E)' }}>
              {top.avatarUrl || top.photos[0] ? (
                <img
                  src={top.photos[0] || top.avatarUrl}
                  alt={top.displayName}
                  style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                />
              ) : (
                <div style={{ width: '100%', height: '100%', display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: 64, fontWeight: 900, color: '#FF4F04' }}>
                  {top.displayName.slice(0, 2).toUpperCase()}
                </div>
              )}
              <div style={{ position: 'absolute', inset: 0, background: 'linear-gradient(to top, rgba(12,12,14,0.92) 0%, rgba(12,12,14,0.18) 48%, transparent 100%)' }} />
              <div style={{ position: 'absolute', top: 14, left: 14, display: 'flex', gap: 6 }}>
                <span style={{ padding: '5px 10px', borderRadius: 999, background: 'rgba(12,12,14,0.72)', color: '#fff', fontSize: 11.5, fontWeight: 700, display: 'inline-flex', alignItems: 'center', gap: 5 }}>
                  <GraduationCap size={13} weight="fill" color="#FF4F04" /> {top.campus}
                </span>
                {top.sameCampus && (
                  <span style={{ padding: '5px 10px', borderRadius: 999, background: '#FF4F04', color: '#fff', fontSize: 11, fontWeight: 800 }}>
                    Same campus
                  </span>
                )}
              </div>
              <div style={{ position: 'absolute', bottom: 16, left: 16, right: 16, color: '#fff' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: 6, fontSize: 22, fontWeight: 900, letterSpacing: '-0.02em' }}>
                  <span>{top.displayName}{top.age ? `, ${top.age}` : ''}</span>
                  {top.accountTier && top.accountTier !== 'free' && (
                    <VerifiedSeal size={18} variant={top.accountTier === 'gov_school' ? 'gov' : top.accountTier.startsWith('org_') ? 'org' : 'premium'} />
                  )}
                </div>
                <div style={{ fontSize: 13, color: 'rgba(255,255,255,0.74)', marginTop: 2 }}>
                  @{top.handle}{top.department ? ` · ${top.department}` : ''}{top.academicLevel ? ` · ${top.academicLevel}` : ''}
                </div>
                {top.bio && (
                  <div style={{ fontSize: 13.5, lineHeight: 1.4, color: 'rgba(255,255,255,0.9)', marginTop: 8 }}>
                    {top.bio}
                  </div>
                )}
                <div style={{ display: 'flex', flexWrap: 'wrap', gap: 6, marginTop: 10 }}>
                  <span style={{ padding: '4px 10px', borderRadius: 999, background: 'rgba(255,79,4,0.22)', color: '#FF9D72', fontSize: 11.5, fontWeight: 700 }}>
                    {INTENT_OPTIONS.find((i) => i.id === top.intent)?.label || 'Vibing'}
                  </span>
                  {top.sharedInterests > 0 && (
                    <span style={{ padding: '4px 10px', borderRadius: 999, background: 'rgba(255,255,255,0.12)', color: '#fff', fontSize: 11.5, fontWeight: 700 }}>
                      {top.sharedInterests} shared interest{top.sharedInterests === 1 ? '' : 's'}
                    </span>
                  )}
                </div>
              </div>
            </div>
          </div>

          {/* Action buttons */}
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 18, marginTop: 18 }}>
            <button
              type="button"
              disabled={busyAction}
              onClick={() => void handleSwipe('pass')}
              aria-label="Pass"
              style={{ width: 58, height: 58, borderRadius: '50%', background: '#1A1A20', border: '1px solid rgba(255,255,255,0.14)', color: '#F5F5F7', display: 'flex', alignItems: 'center', justifyContent: 'center', cursor: 'pointer' }}
            >
              <X size={24} weight="bold" />
            </button>
            <button
              type="button"
              disabled={busyAction}
              onClick={() => void handleSwipe('super_spark')}
              aria-label="Super Spark"
              style={{ width: 50, height: 50, borderRadius: '50%', background: '#1A1A20', border: '1px solid rgba(255,180,67,0.45)', color: '#FFB443', display: 'flex', alignItems: 'center', justifyContent: 'center', cursor: 'pointer' }}
            >
              <Star size={22} weight="fill" />
            </button>
            <button
              type="button"
              disabled={busyAction}
              onClick={() => void handleSwipe('like')}
              aria-label="Spark"
              style={{ width: 64, height: 64, borderRadius: '50%', background: '#FF4F04', color: '#FFFFFF', display: 'flex', alignItems: 'center', justifyContent: 'center', border: 'none', boxShadow: '0 10px 28px rgba(255,79,4,0.42)', cursor: 'pointer' }}
            >
              <Heart size={28} weight="fill" />
            </button>
          </div>
        </>
      ) : (
        <div style={{ textAlign: 'center', padding: '56px 24px', color: 'rgba(255,255,255,0.72)', maxWidth: 340 }}>
          <Fire size={36} weight="fill" color="#FF4F04" style={{ marginBottom: 10 }} />
          <div style={{ fontSize: 17, fontWeight: 800, color: '#fff' }}>You're all caught up</div>
          <div style={{ fontSize: 13.5, marginTop: 6 }}>Check back soon as more students on {campus === 'ALL' ? 'campus' : campus} opt in.</div>
          <button
            type="button"
            onClick={() => void loadAll()}
            style={{ marginTop: 18, padding: '10px 20px', borderRadius: 999, background: 'rgba(255,255,255,0.1)', color: '#fff', fontSize: 13, fontWeight: 700, border: 'none', cursor: 'pointer' }}
          >
            Refresh deck
          </button>
        </div>
      )}

      {matchCelebrate && (
        <div style={{ position: 'fixed', inset: 0, zIndex: 260, background: 'rgba(12,12,14,0.88)', display: 'flex', alignItems: 'center', justifyContent: 'center', padding: 24 }}>
          <div style={{ width: '100%', maxWidth: 340, background: '#141418', borderRadius: 28, padding: 28, textAlign: 'center', border: '1px solid rgba(255,79,4,0.35)' }}>
            <div style={{ width: 64, height: 64, borderRadius: '50%', background: 'rgba(255,79,4,0.18)', color: '#FF4F04', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', marginBottom: 12 }}>
              <Sparkle size={30} weight="fill" />
            </div>
            <h3 style={{ fontSize: 24, fontWeight: 900, color: '#fff', margin: '0 0 6px' }}>
              {matchCelebrate.source === 'secret_crush' ? 'Mutual Crush!' : "It's a Spark!"}
            </h3>
            <p style={{ fontSize: 14, color: 'rgba(255,255,255,0.7)', margin: '0 0 20px' }}>
              You and <strong style={{ color: '#fff' }}>{matchCelebrate.peerName}</strong> sparked each other.
            </p>
            {matchCelebrate.conversationId && onOpenChat && (
              <button
                type="button"
                onClick={() => {
                  const cid = matchCelebrate.conversationId!;
                  setMatchCelebrate(null);
                  onOpenChat(cid);
                }}
                style={{ width: '100%', height: 46, borderRadius: 999, background: '#FF4F04', color: '#fff', fontSize: 14.5, fontWeight: 800, border: 'none', cursor: 'pointer', marginBottom: 10 }}
              >
                Say hi in DMs
              </button>
            )}
            <button
              type="button"
              onClick={() => setMatchCelebrate(null)}
              style={{ width: '100%', height: 42, borderRadius: 999, background: 'rgba(255,255,255,0.08)', color: '#fff', fontSize: 13.5, fontWeight: 700, border: 'none', cursor: 'pointer' }}
            >
              Keep exploring
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
