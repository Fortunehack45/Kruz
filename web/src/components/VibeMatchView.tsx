import { useEffect, useState } from 'react';
import {
  ArrowRight,
  CameraRotate,
  CaretDown,
  ChatCircle,
  EyeSlash,
  Flag,
  Microphone,
  MicrophoneSlash,
  PaperPlaneRight,
  PhoneDisconnect,
  ShieldCheck,
  SlidersHorizontal,
  VideoCamera,
  Waveform,
} from '@phosphor-icons/react';
import type { VibePeer } from '../types';
import { Avatar } from './Avatar';
import { AffiliateBadge, VerifiedSeal } from './Icons';
import { supabase } from '../services/supabase';

const VIBE_PEERS: VibePeer[] = [];

const VIBE_TOPICS = ['Any', 'Late Night', 'Music', 'Tech', 'Study', 'Banter'];
const REGION_OPTIONS = ['All Regions', 'Lagos', 'Abuja', 'UNILAG', 'OAU', 'UI', 'Port Harcourt'];

interface VibeMatchViewProps {
  campus: string;
  dataSaver: boolean;
  onAddFriend: (peer: VibePeer) => void;
  onToast: (msg: string) => void;
}

/**
 * Full-bleed editorial VibeMatch v26 (ZERO Liquid Glass / backdrop-filter, ZERO radar rings,
 * ZERO glowing orange shields, ZERO AI sparkle icons).
 */
export function VibeMatchView({ campus, onAddFriend }: VibeMatchViewProps) {
  const [phase, setPhase] = useState<'lobby' | 'matching' | 'connected'>('lobby');
  const [voiceOnly, setVoiceOnly] = useState(false);
  const [privacyVeil, setPrivacyVeil] = useState(false);
  const [frontCamera, setFrontCamera] = useState(true);
  const [splitScreen, setSplitScreen] = useState(false);
  const [micMuted, setMicMuted] = useState(false);
  const [camOff, setCamOff] = useState(false);
  const [chatOpen, setChatOpen] = useState(false);
  const [peerIndex, setPeerIndex] = useState(0);
  const [addedIds, setAddedIds] = useState<string[]>([]);
  const [whispers, setWhispers] = useState<{ mine: boolean; text: string }[]>([]);
  const [draft, setDraft] = useState('');
  const [callSeconds, setCallSeconds] = useState(0);
  const [showFilterSheet, setShowFilterSheet] = useState(false);
  const [selectedTopic, setSelectedTopic] = useState('Any');
  const [filterRegion, setFilterRegion] = useState('All Regions');
  const [verifiedOnly, setVerifiedOnly] = useState(true);

  const peer: VibePeer | null = VIBE_PEERS.length > 0 ? VIBE_PEERS[peerIndex % VIBE_PEERS.length] : null;
  const fmt = (s: number) => `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`;
  const hasFilter = filterRegion !== 'All Regions' || !verifiedOnly;
  const regions = Array.from(new Set([...REGION_OPTIONS, campus]));

  useEffect(() => {
    if (phase !== 'connected') return;
    const t = window.setInterval(() => setCallSeconds((s) => s + 1), 1000);
    return () => window.clearInterval(t);
  }, [phase]);

  const startMatch = (nextPeer = false) => {
    if (nextPeer) {
      setPeerIndex((i) => i + 1);
      setWhispers([]);
      setChatOpen(false);
    }
    setCallSeconds(0);
    setPhase('matching');
    void supabase.rpc('join_vibe_queue', {
      p_mode: voiceOnly ? 'voice' : 'video',
      p_campus: filterRegion === 'All Regions' ? campus : filterRegion,
      p_topic: selectedTopic,
    });
    window.setTimeout(() => setPhase('connected'), 550);
  };

  if (phase === 'lobby') {
    return (
      <div style={{ position: 'relative', flex: 1, height: '100%', background: '#0B0C0F', color: '#F7F8FA', overflow: 'hidden' }}>
        {!voiceOnly ? (
          <>
            <div style={{ position: 'absolute', inset: 0, background: 'radial-gradient(circle at 50% 35%, #1F2430 0%, #0B0C0F 72%)' }} />
            {privacyVeil && (
              <div
                style={{
                  position: 'absolute',
                  inset: 0,
                  background: 'rgba(12,14,19,0.88)',
                  display: 'flex',
                  flexDirection: 'column',
                  alignItems: 'center',
                  justifyContent: 'center',
                  gap: 10,
                }}
              >
                <EyeSlash size={28} weight="fill" color="#D1D5DB" />
                <span style={{ fontSize: 14, fontWeight: 600, color: '#E5E7EB' }}>Camera hidden until match</span>
              </div>
            )}
            <div style={{ position: 'absolute', top: 0, left: 0, right: 0, height: 124, background: 'linear-gradient(180deg, rgba(0,0,0,0.65), transparent)', pointerEvents: 'none' }} />
            <div style={{ position: 'absolute', bottom: 0, left: 0, right: 0, height: 290, background: 'linear-gradient(0deg, rgba(8,9,12,0.94), transparent)', pointerEvents: 'none' }} />
          </>
        ) : (
          <div style={{ position: 'absolute', inset: 0, background: '#0B0C0F', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', paddingBottom: 140, gap: 16 }}>
            <div style={{ padding: 4, borderRadius: '50%', border: '1.5px solid rgba(255,255,255,0.14)' }}>
              <Avatar initials="K" color="#2E323B" size={96} />
            </div>
            <div style={{ display: 'flex', alignItems: 'center', gap: 4, height: 18 }}>
              {[7, 13, 18, 11, 8].map((h, i) => (
                <span key={i} style={{ width: 3, height: h, borderRadius: 99, background: '#FF4F04' }} />
              ))}
            </div>
            <div style={{ textAlign: 'center' }}>
              <div style={{ fontSize: 20, fontWeight: 800, letterSpacing: '-0.025em' }}>Voice Match</div>
              <div style={{ fontSize: 13, color: '#9CA3AF', marginTop: 4 }}>Audio only · Camera stays off</div>
            </div>
          </div>
        )}

        {/* Top bar */}
        <div style={{ position: 'absolute', top: 0, left: 0, right: 0, padding: 'calc(12px + var(--safe-top)) 16px 0', display: 'flex', justifyContent: 'space-between', alignItems: 'center', zIndex: 2 }}>
          <button
            type="button"
            onClick={() => setShowFilterSheet(true)}
            style={{ textAlign: 'left', display: 'flex', flexDirection: 'column', gap: 2 }}
          >
            <span style={{ fontSize: 19, fontWeight: 800, letterSpacing: '-0.03em', color: '#FFFFFF' }}>VibeMatch</span>
            <span style={{ display: 'inline-flex', alignItems: 'center', gap: 5, fontSize: 12, fontWeight: 500, color: 'rgba(255,255,255,0.82)' }}>
              <span style={{ width: 6, height: 6, borderRadius: '50%', background: '#22C55E' }} />
              Live · {filterRegion} <CaretDown size={10} weight="bold" />
            </span>
          </button>

          <div style={{ display: 'flex', gap: 8 }}>
            {!voiceOnly && (
              <>
                <button
                  type="button"
                  onClick={() => setFrontCamera((v) => !v)}
                  aria-label="Flip camera"
                  style={{ width: 38, height: 38, borderRadius: '50%', background: 'rgba(18,20,26,0.62)', border: '1px solid rgba(255,255,255,0.12)', color: '#FFFFFF', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                >
                  <CameraRotate size={17} weight="fill" />
                </button>
                <button
                  type="button"
                  onClick={() => setPrivacyVeil((v) => !v)}
                  aria-label="Hide camera until match"
                  style={{ width: 38, height: 38, borderRadius: '50%', background: privacyVeil ? '#FFFFFF' : 'rgba(18,20,26,0.62)', border: '1px solid rgba(255,255,255,0.12)', color: privacyVeil ? '#0A0B0E' : '#FFFFFF', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
                >
                  {privacyVeil ? <EyeSlash size={17} weight="fill" /> : <ShieldCheck size={17} weight="fill" />}
                </button>
              </>
            )}
            <button
              type="button"
              onClick={() => setShowFilterSheet(true)}
              aria-label="Match filters"
              style={{ position: 'relative', width: 38, height: 38, borderRadius: '50%', background: 'rgba(18,20,26,0.62)', border: '1px solid rgba(255,255,255,0.12)', color: '#FFFFFF', display: 'flex', alignItems: 'center', justifyContent: 'center' }}
            >
              <SlidersHorizontal size={17} />
              {hasFilter && <span style={{ position: 'absolute', top: 7, right: 7, width: 7, height: 7, borderRadius: '50%', background: '#FF4F04' }} />}
            </button>
          </div>
        </div>

        {/* Bottom controls */}
        <div style={{ position: 'absolute', left: 0, right: 0, bottom: 18, display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 12, zIndex: 2 }}>
          <div style={{ width: 184, height: 38, borderRadius: 99, background: 'rgba(20,22,28,0.78)', border: '1px solid rgba(255,255,255,0.12)', padding: 3, display: 'flex' }}>
            {([false, true] as const).map((isVoice) => {
              const active = voiceOnly === isVoice;
              return (
                <button
                  key={String(isVoice)}
                  type="button"
                  onClick={() => setVoiceOnly(isVoice)}
                  style={{ flex: 1, borderRadius: 99, background: active ? '#FFFFFF' : 'transparent', color: active ? '#0A0B0E' : '#C7CCD6', fontSize: 12.5, fontWeight: 700, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 5 }}
                >
                  {isVoice ? <Waveform size={13.5} weight="bold" /> : <VideoCamera size={13.5} weight="fill" />}
                  {isVoice ? 'Voice' : 'Video'}
                </button>
              );
            })}
          </div>

          <div style={{ width: '100%', display: 'flex', gap: 7, overflowX: 'auto', padding: '0 18px', scrollbarWidth: 'none' }}>
            {VIBE_TOPICS.map((t) => {
              const active = selectedTopic === t;
              return (
                <button
                  key={t}
                  type="button"
                  onClick={() => setSelectedTopic(t)}
                  style={{
                    flexShrink: 0,
                    borderRadius: 99,
                    padding: '7px 14px',
                    fontSize: 12.5,
                    fontWeight: active ? 700 : 500,
                    background: active ? '#FFFFFF' : 'rgba(22,24,32,0.72)',
                    color: active ? '#0A0B0E' : '#D1D5DB',
                    border: active ? '1px solid #FFFFFF' : '1px solid rgba(255,255,255,0.10)',
                  }}
                >
                  {t}
                </button>
              );
            })}
          </div>

          <div style={{ width: '100%', padding: '0 18px', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 7 }}>
            <button
              type="button"
              onClick={() => startMatch(false)}
              style={{ width: '100%', height: 52, borderRadius: 26, background: '#FFFFFF', color: '#0A0B0E', fontSize: 15, fontWeight: 800, display: 'inline-flex', alignItems: 'center', justifyContent: 'center', gap: 8 }}
            >
              {voiceOnly ? 'Start voice match' : 'Start video match'}
              <ArrowRight size={16} weight="bold" />
            </button>
            <span style={{ fontSize: 11.5, color: 'rgba(255,255,255,0.58)' }}>Verified accounts · Instant skip anytime</span>
          </div>
        </div>

        {showFilterSheet && (
          <div className="sheet-backdrop" onClick={() => setShowFilterSheet(false)}>
            <div className="sheet-panel" onClick={(e) => e.stopPropagation()} style={{ padding: '16px 20px 24px', display: 'flex', flexDirection: 'column', gap: 16 }}>
              <strong style={{ fontSize: 18 }}>Match filters</strong>
              <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8 }}>
                {regions.map((c) => (
                  <button
                    key={c}
                    type="button"
                    onClick={() => setFilterRegion(c)}
                    style={{
                      borderRadius: 99,
                      padding: '7px 14px',
                      fontSize: 12.5,
                      fontWeight: 700,
                      background: filterRegion === c ? 'var(--btn-solid-bg)' : 'var(--bg-card)',
                      color: filterRegion === c ? 'var(--btn-solid-ink)' : 'var(--ink-secondary)',
                    }}
                  >
                    {c}
                  </button>
                ))}
              </div>
              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
                <div>
                  <div style={{ fontSize: 14.5, fontWeight: 700 }}>Verified accounts only</div>
                  <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>Match with confirmed profiles first</div>
                </div>
                <button type="button" className={`toggle-btn ${verifiedOnly ? 'on' : ''}`} onClick={() => setVerifiedOnly((v) => !v)}><span className="toggle-knob" /></button>
              </div>
              <button type="button" onClick={() => setShowFilterSheet(false)} style={{ height: 46, borderRadius: 99, background: 'var(--btn-solid-bg)', color: 'var(--btn-solid-ink)', fontSize: 14.5, fontWeight: 700 }}>
                Done
              </button>
            </div>
          </div>
        )}
      </div>
    );
  }

  if (phase === 'matching') {
    return (
      <div style={{ flex: 1, height: '100%', background: '#0B0C0F', color: '#fff', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 18 }}>
        <div style={{ position: 'relative', width: 96, height: 96, display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
          <span style={{ position: 'absolute', inset: 0, borderRadius: '50%', border: '2px solid rgba(255,255,255,0.09)', borderTopColor: '#FF4F04', animation: 'spinDisc 0.9s linear infinite' }} />
          <Avatar initials="K" color="#2E323B" size={80} />
        </div>
        <div style={{ textAlign: 'center' }}>
          <div style={{ fontSize: 17, fontWeight: 800 }}>Finding someone...</div>
          <div style={{ fontSize: 13, color: '#9CA3AF', marginTop: 3 }}>{filterRegion} · {selectedTopic}</div>
        </div>
        <button type="button" onClick={() => setPhase('lobby')} style={{ borderRadius: 99, border: '1px solid rgba(255,255,255,0.22)', color: '#fff', padding: '10px 24px', fontSize: 13.5, fontWeight: 600 }}>
          Cancel
        </button>
      </div>
    );
  }

  if (!peer) {
    return (
      <div style={{ position: 'relative', flex: 1, height: '100%', background: '#0B0C0F', color: '#fff', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 16, padding: '0 28px', textAlign: 'center' }}>
        <div style={{ width: 64, height: 64, borderRadius: '50%', background: 'rgba(255,255,255,0.06)', border: '1px solid rgba(255,255,255,0.12)', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
          <Waveform size={26} color="#FF4F04" weight="bold" />
        </div>
        <div>
          <div style={{ fontSize: 18, fontWeight: 800 }}>Waiting for a live match</div>
          <div style={{ fontSize: 13.5, color: '#9CA3AF', marginTop: 4 }}>
            No one else is in the {voiceOnly ? 'Voice' : 'Video'} queue right now ({filterRegion} · {selectedTopic}). You will pair automatically as soon as someone joins.
          </div>
        </div>
        <button type="button" onClick={() => setPhase('lobby')} style={{ borderRadius: 99, border: '1px solid rgba(255,255,255,0.22)', color: '#fff', padding: '10px 26px', fontSize: 13.5, fontWeight: 700 }}>
          Back to lobby
        </button>
      </div>
    );
  }

  const alreadyAdded = addedIds.includes(peer.id);

  return (
    <div style={{ position: 'relative', flex: 1, height: '100%', background: '#0B0C0F', color: '#fff', overflow: 'hidden' }}>
      {voiceOnly ? (
        <div style={{ width: '100%', height: '100%', display: 'flex', flexDirection: 'column', alignItems: 'center', justifyContent: 'center', gap: 20 }}>
          <div style={{ display: 'flex', gap: 24, alignItems: 'center' }}>
            <Avatar initials="K" color="#2E323B" size={88} />
            <Avatar initials={peer.initials} color={peer.accentColor} src={peer.avatarUrl} size={88} />
          </div>
          <div style={{ fontSize: 13, color: '#9CA3AF' }}>{peer.campus} · {peer.course} {peer.level}</div>
          <div style={{ fontSize: 20, fontWeight: 800 }}>{fmt(callSeconds)}</div>
        </div>
      ) : splitScreen ? (
        <div style={{ display: 'flex', flexDirection: 'column', width: '100%', height: '100%' }}>
          <img src={peer.videoPosterUrl} alt={peer.name} style={{ flex: 1, width: '100%', objectFit: 'cover' }} />
          <div style={{ height: 2, background: '#000' }} />
          <div style={{ flex: 1, width: '100%', background: '#151821' }} />
        </div>
      ) : (
        <>
          <img src={peer.videoPosterUrl} alt={peer.name} style={{ position: 'absolute', inset: 0, width: '100%', height: '100%', objectFit: 'cover' }} />
          <div style={{ position: 'absolute', top: 0, left: 0, right: 0, height: 130, background: 'linear-gradient(180deg, rgba(0,0,0,0.72), transparent)' }} />
          <div style={{ position: 'absolute', bottom: 0, left: 0, right: 0, height: 220, background: 'linear-gradient(0deg, rgba(0,0,0,0.85), transparent)' }} />
          {!camOff && (
            <button type="button" onClick={() => setSplitScreen(true)} style={{ position: 'absolute', top: 'calc(68px + var(--safe-top))', right: 14, width: 84, height: 116, borderRadius: 16, overflow: 'hidden', border: '1.5px solid rgba(255,255,255,0.82)', padding: 0 }}>
              <div style={{ width: '100%', height: '100%', background: '#151821' }} />
            </button>
          )}
        </>
      )}

      {/* Top identity bar */}
      <div style={{ position: 'absolute', top: 0, left: 0, right: 0, padding: 'calc(12px + var(--safe-top)) 14px 0', display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
          <Avatar initials={peer.initials} color={peer.accentColor} src={peer.avatarUrl} size={36} />
          <div>
            <div style={{ display: 'flex', alignItems: 'center', gap: 4 }}>
              <strong style={{ fontSize: 14.5 }}>{peer.name}</strong>
              {peer.verifiedEdu && <VerifiedSeal size={13} />}
              {peer.affiliatedOrg && <AffiliateBadge orgName={peer.affiliatedOrg} avatarUrl={peer.affiliatedOrgAvatarUrl} size={14} />}
            </div>
            <div style={{ fontSize: 11.5, opacity: 0.82 }}>{peer.campus} · {peer.course} {peer.level} · {fmt(callSeconds)}</div>
          </div>
        </div>
        <div style={{ display: 'flex', gap: 7, alignItems: 'center' }}>
          <button
            type="button"
            onClick={() => { if (!alreadyAdded) { setAddedIds((p) => [...p, peer.id]); onAddFriend(peer); } }}
            style={{ borderRadius: 99, background: alreadyAdded ? 'rgba(21,24,33,0.82)' : '#FFFFFF', color: alreadyAdded ? '#fff' : '#0A0B0E', padding: '7px 13px', fontSize: 12, fontWeight: 700 }}
          >
            {alreadyAdded ? 'Added' : '+ Add'}
          </button>
          <button type="button" onClick={() => setPhase('lobby')} style={{ width: 34, height: 34, borderRadius: '50%', background: 'rgba(18,20,26,0.6)', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }} aria-label="Report">
            <Flag size={15} weight="fill" />
          </button>
        </div>
      </div>

      {/* Bottom Prompt + Ephemeral Chat + Call Dock */}
      <div style={{ position: 'absolute', left: 14, right: 14, bottom: 14, display: 'flex', flexDirection: 'column', gap: 10 }}>
        {whispers.length > 0 ? (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 5 }}>
            {whispers.slice(-3).map((w, i) => (
              <div key={i} style={{ alignSelf: w.mine ? 'flex-end' : 'flex-start', borderRadius: 14, background: w.mine ? '#FF4F04' : 'rgba(21,24,33,0.86)', padding: '7px 12px', fontSize: 13 }}>{w.text}</div>
            ))}
          </div>
        ) : (
          <button type="button" onClick={() => setWhispers([{ mine: true, text: peer.icebreakers[0] }])} style={{ alignSelf: 'flex-start', borderRadius: 99, background: 'rgba(18,20,26,0.8)', border: '1px solid rgba(255,255,255,0.12)', color: '#fff', padding: '7px 13px', fontSize: 12, display: 'inline-flex', alignItems: 'center', gap: 6 }}>
            <ChatCircle size={13} color="#D1D5DB" /> Prompt: {peer.icebreakers[0]}
          </button>
        )}

        {chatOpen && (
          <div style={{ height: 44, borderRadius: 99, background: 'rgba(18,20,26,0.92)', border: '1px solid rgba(255,255,255,0.16)', display: 'flex', alignItems: 'center', padding: '0 16px', gap: 8 }}>
            <input value={draft} onChange={(e) => setDraft(e.target.value)} placeholder="Send ephemeral message..." style={{ flex: 1, background: 'transparent', border: 'none', outline: 'none', color: '#fff', fontSize: 14, caretColor: '#FF4F04' }} />
            <button type="button" onClick={() => { if (draft.trim()) { setWhispers((p) => [...p, { mine: true, text: draft.trim() }]); setDraft(''); } }}>
              <PaperPlaneRight size={18} weight="fill" color={draft.trim() ? '#FF4F04' : '#6B7280'} />
            </button>
          </div>
        )}

        <div style={{ height: 58, borderRadius: 29, background: 'rgba(18,20,26,0.92)', border: '1px solid rgba(255,255,255,0.1)', padding: '0 10px', display: 'flex', alignItems: 'center', justifyContent: 'space-between' }}>
          <button type="button" onClick={() => setMicMuted((v) => !v)} style={{ width: 40, height: 40, borderRadius: '50%', background: micMuted ? 'rgba(255,255,255,0.22)' : 'transparent', color: micMuted ? '#fff' : '#D1D5DB', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
            {micMuted ? <MicrophoneSlash size={19} weight="fill" /> : <Microphone size={19} weight="fill" />}
          </button>
          <button type="button" onClick={() => !voiceOnly && setCamOff((v) => !v)} style={{ width: 40, height: 40, borderRadius: '50%', background: camOff || voiceOnly ? 'rgba(255,255,255,0.22)' : 'transparent', color: '#D1D5DB', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
            <VideoCamera size={19} weight="fill" />
          </button>
          <button type="button" onClick={() => setChatOpen((v) => !v)} style={{ width: 40, height: 40, borderRadius: '50%', background: chatOpen ? 'rgba(255,79,4,0.22)' : 'transparent', color: chatOpen ? '#FF4F04' : '#D1D5DB', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
            <ChatCircle size={19} weight="fill" />
          </button>
          <button type="button" onClick={() => { setPhase('lobby'); setWhispers([]); }} style={{ width: 42, height: 42, borderRadius: '50%', background: '#EF4444', color: '#fff', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
            <PhoneDisconnect size={19} weight="fill" />
          </button>
          <button type="button" onClick={() => startMatch(true)} style={{ height: 40, borderRadius: 99, background: '#FFFFFF', color: '#0A0B0E', padding: '0 16px', fontSize: 13.5, fontWeight: 800, display: 'inline-flex', alignItems: 'center', gap: 5 }}>
            Next <ArrowRight size={14} weight="bold" />
          </button>
        </div>
      </div>
    </div>
  );
}
