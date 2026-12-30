/**
 * Kruz Feed Telemetry & Personal Ranking Signals (X + TikTok + Reddit loop).
 * - Measures real viewport dwell duration (>=50% visible), thread opens, Reel watch ratio/rewatches, and fast skips (<1.2s)
 * - Batches view & dwell updates every 4.5s (or 10 items / visibility hidden) to Supabase `batch_record_post_views`
 * - Emits optimistic local view counts once per session and reconciles with server counts
 * - Updates in-memory RankingSignals immediately so subsequent feed refreshes learn from dwell vs skip behavior
 */

export interface AuthorSignal {
  score: number;
  dwellMs: number;
  views: number;
  skips: number;
  engagements: number;
}

export interface RankingSignals {
  interests: string[];
  campus: string;
  homeHub: string;
  followingHandles: Set<string>;
  joinedSquads: Set<string>;
  blockedUserIds?: Set<string>;
  hiddenPostIds?: Set<string>;
  topicWeights: Record<string, number>;
  authorSignals: Record<string, AuthorSignal>;
}

export interface ViewTelemetryEvent {
  post_id: string;
  dwell_ms: number;
  watch_ratio?: number;
  completed?: boolean;
  rewatches?: number;
  skipped?: boolean;
  detail_opened?: boolean;
  // Local-only metadata for instant affinity learning
  _authorHandle?: string;
  _topics?: string[];
}

export function createEmptyRankingSignals(campus = ''): RankingSignals {
  return {
    interests: [],
    campus,
    homeHub: '',
    followingHandles: new Set(),
    joinedSquads: new Set(),
    blockedUserIds: new Set(),
    hiddenPostIds: new Set(),
    topicWeights: {},
    authorSignals: {},
  };
}

const INTEREST_KEYWORDS: Array<[string, string[]]> = [
  ['trending ng', ['trending', 'nigeria', 'naija', 'lagos', 'abuja', 'breaking', 'gist', 'news']],
  ['campus life', ['campus', 'lecture', 'exam', 'hostel', 'futa', 'unilag', 'ui', 'oau', 'unn', 'abu', 'cbt', 'school', 'semester', 'student']],
  ['afrobeats', ['afrobeats', 'music', 'song', 'album', 'concert', 'burna', 'wizkid', 'davido', 'asake', 'rema', 'audio', 'track', 'beat']],
  ['memes', ['meme', 'funny', 'lmao', 'lol', 'cruise', 'bants', 'comedy', 'joke', 'skit']],
  ['nightlife', ['party', 'club', 'nightlife', 'turnup', 'event', 'festival', 'vibes', 'weekend', 'hangout']],
  ['film & tv', ['movie', 'film', 'series', 'netflix', 'cinema', 'nollywood', 'show', 'trailer', 'episode']],
  ['tech & ai', ['tech', 'ai', 'code', 'coding', 'app', 'dev', 'software', 'rust', 'react', 'android', 'ios', 'gadget', 'laptop', 'phone', 'build']],
  ['startups', ['startup', 'founder', 'pitch', 'launch', 'product', 'vc', 'seed', 'saas', 'builder']],
  ['business', ['business', 'market', 'money', 'crypto', 'finance', 'trade', 'deal', 'invest', 'sales', 'naira', 'kz']],
  ['gaming', ['game', 'gaming', 'cod', 'fc25', 'fifa', 'ps5', 'xbox', 'stream', 'esports', 'valorant']],
  ['sports', ['football', 'soccer', 'match', 'goal', 'arsenal', 'chelsea', 'barca', 'madrid', 'premier', 'nba', 'sports']],
  ['style', ['style', 'fashion', 'fit', 'drip', 'outfit', 'sneakers', 'brand', 'wear', 'drop']],
  ['photography', ['photo', 'photography', 'camera', 'shot', 'lens', 'edit', 'frame', 'portrait']],
  ['food', ['food', 'recipe', 'cook', 'spot', 'restaurant', 'suya', 'jollof', 'lunch', 'dinner', 'amala', 'eat']],
];

export function inferPostTopics(topic?: string, community?: string, body?: string): string[] {
  const out = new Set<string>();
  const addClean = (v?: string) => {
    const clean = (v || '').trim().toLowerCase();
    if (clean && clean.length <= 64) out.add(clean);
  };
  addClean(topic);
  addClean(community?.replace(/^k\//i, ''));
  const hay = `${topic || ''} ${community || ''} ${body || ''}`.toLowerCase();
  if (hay.length > 0) {
    for (const [bucket, kws] of INTEREST_KEYWORDS) {
      if (kws.some((kw) => hay.includes(kw))) out.add(bucket);
    }
  }
  return Array.from(out);
}

export function computeTopicAffinityInputs(
  signals: RankingSignals,
  topics: string[],
): { interestOverlap: number; topicWeight: number } {
  const interestSet = new Set(signals.interests.map((s) => s.trim().toLowerCase()));
  let overlap = 0;
  let weightSum = 0;
  let weightCount = 0;
  for (const t of topics) {
    const k = t.trim().toLowerCase();
    if (!k) continue;
    if (interestSet.has(k)) overlap += 0.85;
    if (k in signals.topicWeights) {
      weightSum += signals.topicWeights[k] - 1.0; // center around 0
      weightCount += 1;
    }
  }
  return {
    interestOverlap: Math.min(2.5, overlap),
    topicWeight: weightCount > 0 ? Math.max(-1.5, Math.min(2.5, weightSum / weightCount)) : 0,
  };
}

export function parseRelativeAgeHours(timeAgo?: string): number {
  const t = (timeAgo || '').trim().toLowerCase();
  if (!t || t === 'now' || t === 'just now') return 0.05;
  if (t.endsWith('s')) return Math.max(0.02, (parseFloat(t) || 30) / 3600);
  if (t.endsWith('m')) return Math.max(0.05, (parseFloat(t) || 15) / 60);
  if (t.endsWith('h')) return Math.max(0.5, parseFloat(t) || 2);
  if (t.endsWith('d')) return Math.max(24, (parseFloat(t) || 1) * 24);
  if (t.endsWith('w')) return Math.max(168, (parseFloat(t) || 1) * 168);
  return 2.0;
}

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

type FlushFn = (events: Array<Omit<ViewTelemetryEvent, '_authorHandle' | '_topics'>>) => Promise<Record<string, number> | null>;
type ViewCallback = (postId: string, confirmedCount?: number) => void;
type SignalLearnCallback = (authorHandle: string | undefined, topics: string[], dwellMs: number, skipped: boolean, engaged: boolean) => void;

class KruzFeedTelemetryManager {
  private visibleStartMs = new Map<string, { start: number; authorHandle?: string; topics: string[]; viewCounted: boolean }>();
  private detailStartMs = new Map<string, { start: number; authorHandle?: string; topics: string[] }>();
  private reelState = new Map<string, { start: number; authorHandle?: string; topics: string[]; durationMs: number; maxWatchMs: number; rewatches: number }>();
  private pending = new Map<string, ViewTelemetryEvent>();
  private countedThisSession = new Set<string>();
  private flushTimer: number | null = null;
  private flushFn: FlushFn | null = null;
  private onViewCb: ViewCallback | null = null;
  private onLearnCb: SignalLearnCallback | null = null;
  private listenersAttached = false;

  configure(opts: {
    flush: FlushFn;
    onView?: ViewCallback;
    onLearn?: SignalLearnCallback;
  }) {
    this.flushFn = opts.flush;
    if (opts.onView) this.onViewCb = opts.onView;
    if (opts.onLearn) this.onLearnCb = opts.onLearn;
    if (!this.listenersAttached && typeof document !== 'undefined') {
      this.listenersAttached = true;
      document.addEventListener('visibilitychange', () => {
        if (document.visibilityState === 'hidden') {
          this.snapshotAllVisible();
          void this.flush();
        }
      });
    }
  }

  private ensureTimer() {
    if (this.flushTimer !== null || typeof window === 'undefined') return;
    this.flushTimer = window.setTimeout(() => {
      this.flushTimer = null;
      this.snapshotAllVisible(false);
      void this.flush();
    }, 4500);
  }

  private emitOptimisticView(postId: string) {
    if (this.countedThisSession.has(postId)) return;
    this.countedThisSession.add(postId);
    this.onViewCb?.(postId);
  }

  private queueEvent(ev: ViewTelemetryEvent) {
    if (!UUID_RE.test(ev.post_id)) return;
    const prev = this.pending.get(ev.post_id);
    if (!prev) {
      this.pending.set(ev.post_id, ev);
    } else {
      prev.dwell_ms = Math.max(prev.dwell_ms, ev.dwell_ms);
      prev.watch_ratio = Math.max(prev.watch_ratio ?? 0, ev.watch_ratio ?? 0);
      prev.completed = Boolean(prev.completed || ev.completed);
      prev.rewatches = Math.max(prev.rewatches ?? 0, ev.rewatches ?? 0);
      prev.detail_opened = Boolean(prev.detail_opened || ev.detail_opened);
      prev.skipped = prev.detail_opened || prev.completed || prev.dwell_ms >= 2000
        ? false
        : Boolean(prev.skipped || ev.skipped);
      if (ev._authorHandle) prev._authorHandle = ev._authorHandle;
      if (ev._topics?.length) prev._topics = ev._topics;
    }

    if (this.pending.size >= 10) {
      if (this.flushTimer !== null && typeof window !== 'undefined') {
        window.clearTimeout(this.flushTimer);
        this.flushTimer = null;
      }
      void this.flush();
    } else {
      this.ensureTimer();
    }
  }

  onCardEnter(postId: string, authorHandle?: string, topics: string[] = []) {
    if (!postId || this.visibleStartMs.has(postId)) return;
    this.visibleStartMs.set(postId, {
      start: performance.now(),
      authorHandle,
      topics,
      viewCounted: this.countedThisSession.has(postId),
    });
    this.ensureTimer();
  }

  onCardExit(postId: string) {
    const entry = this.visibleStartMs.get(postId);
    if (!entry) return;
    this.visibleStartMs.delete(postId);
    const dwellMs = Math.max(0, Math.round(performance.now() - entry.start));
    if (dwellMs >= 900) {
      this.emitOptimisticView(postId);
    }
    if (dwellMs < 250) return; // accidental flash
    const skipped = dwellMs < 1200;
    this.onLearnCb?.(entry.authorHandle, entry.topics, dwellMs, skipped, dwellMs >= 6000);
    this.queueEvent({
      post_id: postId,
      dwell_ms: Math.min(600_000, dwellMs),
      skipped,
      _authorHandle: entry.authorHandle,
      _topics: entry.topics,
    });
  }

  onLearn(
    authorHandle: string | undefined,
    topics: string[],
    dwellMs: number,
    skipped: boolean,
    engaged: boolean,
  ) {
    this.onLearnCb?.(authorHandle, topics, dwellMs, skipped, engaged);
  }

  onDetailOpen(postId: string, authorHandle?: string, topics: string[] = []) {
    if (!postId) return;
    this.emitOptimisticView(postId);
    this.detailStartMs.set(postId, { start: performance.now(), authorHandle, topics });
    this.queueEvent({
      post_id: postId,
      dwell_ms: 1500,
      detail_opened: true,
      skipped: false,
      _authorHandle: authorHandle,
      _topics: topics,
    });
  }

  onDetailClose(postId: string) {
    const entry = this.detailStartMs.get(postId);
    if (!entry) return;
    this.detailStartMs.delete(postId);
    const dwellMs = Math.max(1500, Math.round(performance.now() - entry.start));
    this.onLearnCb?.(entry.authorHandle, entry.topics, dwellMs, false, true);
    this.queueEvent({
      post_id: postId,
      dwell_ms: Math.min(600_000, dwellMs),
      detail_opened: true,
      skipped: false,
      _authorHandle: entry.authorHandle,
      _topics: entry.topics,
    });
  }

  onReelEnter(reelId: string, durationSec: number, authorHandle?: string, topics: string[] = []) {
    if (!reelId) return;
    if (this.reelState.has(reelId)) return;
    this.reelState.set(reelId, {
      start: performance.now(),
      authorHandle,
      topics,
      durationMs: Math.max(3000, Math.round((durationSec || 15) * 1000)),
      maxWatchMs: 0,
      rewatches: 0,
    });
    this.ensureTimer();
  }

  onReelProgress(reelId: string, currentMs: number, durationMs?: number) {
    const st = this.reelState.get(reelId);
    if (!st) return;
    if (durationMs && durationMs > 500) st.durationMs = Math.round(durationMs);
    if (currentMs >= 900) this.emitOptimisticView(reelId);
    if (currentMs + 800 < st.maxWatchMs && st.maxWatchMs >= st.durationMs * 0.7) {
      st.rewatches += 1;
    }
    st.maxWatchMs = Math.max(st.maxWatchMs, currentMs);
  }

  onReelExit(reelId: string) {
    const st = this.reelState.get(reelId);
    if (!st) return;
    this.reelState.delete(reelId);
    const wallMs = Math.max(0, Math.round(performance.now() - st.start));
    const dwellMs = Math.max(wallMs, Math.round(st.maxWatchMs));
    if (dwellMs >= 900) this.emitOptimisticView(reelId);
    const watchRatio = Math.min(5, Math.max(0, (dwellMs / Math.max(1000, st.durationMs)) + st.rewatches * 0.85));
    const completed = watchRatio >= 0.85;
    const skipped = dwellMs < 1500 && !completed;
    this.onLearnCb?.(st.authorHandle, st.topics, dwellMs, skipped, completed || st.rewatches > 0);
    this.queueEvent({
      post_id: reelId,
      dwell_ms: Math.min(600_000, dwellMs),
      watch_ratio: Number(watchRatio.toFixed(3)),
      completed,
      rewatches: st.rewatches,
      skipped,
      _authorHandle: st.authorHandle,
      _topics: st.topics,
    });
  }

  private snapshotAllVisible(remove = true) {
    const now = performance.now();
    for (const [id, entry] of Array.from(this.visibleStartMs.entries())) {
      const dwellMs = Math.max(0, Math.round(now - entry.start));
      if (dwellMs >= 900 && !entry.viewCounted) {
        entry.viewCounted = true;
        this.emitOptimisticView(id);
      }
      if (dwellMs >= 1000) {
        this.queueEvent({
          post_id: id,
          dwell_ms: Math.min(600_000, dwellMs),
          skipped: false,
          _authorHandle: entry.authorHandle,
          _topics: entry.topics,
        });
      }
      if (remove) this.visibleStartMs.delete(id);
    }
  }

  async flush(): Promise<void> {
    if (!this.flushFn || this.pending.size === 0) return;
    const batch = Array.from(this.pending.values()).slice(0, 50);
    for (const ev of batch) this.pending.delete(ev.post_id);
    const payload = batch.map(({ _authorHandle, _topics, ...rest }) => rest);
    const counts = await this.flushFn(payload).catch(() => null);
    if (counts) {
      for (const [postId, vc] of Object.entries(counts)) {
        if (typeof vc === 'number' && Number.isFinite(vc)) {
          this.onViewCb?.(postId, vc);
        }
      }
    }
  }
}

export const kruzFeedTelemetry = new KruzFeedTelemetryManager();
