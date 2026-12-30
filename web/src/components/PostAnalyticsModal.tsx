import { useEffect, useState } from 'react';
import {
  ArrowLeft,
  ArrowUp,
  BookmarkSimple,
  ChartBar,
  ChatCircle,
  Heart,
  Repeat,
  X,
} from '@phosphor-icons/react';
import { fetchPostAnalytics } from '../services/kruzApi';
import type { PostAnalyticsData } from '../types';
import { Avatar } from './Avatar';
import { VerifiedSeal } from './Icons';

interface PostAnalyticsModalProps {
  postId: string;
  onClose: () => void;
  onOpenPost?: (postId: string, kind: 'pulse' | 'squad' | 'reel') => void;
}

function fmtNum(n: number): string {
  return Math.max(0, Math.round(n)).toLocaleString('en-US');
}

function fmtDateShort(iso: string): string {
  if (!iso) return '';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '';
  return d.toLocaleDateString('en-US', { month: 'short', day: 'numeric' });
}

export function PostAnalyticsModal({ postId, onClose, onOpenPost }: PostAnalyticsModalProps) {
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);
  const [data, setData] = useState<PostAnalyticsData | null>(null);
  const [infoTip, setInfoTip] = useState<{ title: string; body: string } | null>(null);

  useEffect(() => {
    let active = true;
    setLoading(true);
    setError(null);
    void fetchPostAnalytics(postId)
      .then((res) => {
        if (!active) return;
        setData(res);
      })
      .catch((err) => {
        if (!active) return;
        setError(err instanceof Error ? err.message : 'Post analytics are only available for your own posts.');
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [postId]);

  const firstMedia = data?.post.media_json?.[0];
  const mediaThumb = firstMedia?.thumbnail_url || firstMedia?.url;
  const maxSeries = data ? Math.max(1, ...data.series.map((s) => s.impressions)) : 1;

  const InfoBadge = ({ title, body }: { title: string; body: string }) => (
    <button
      type="button"
      onClick={() => setInfoTip({ title, body })}
      aria-label={`About ${title}`}
      style={{
        width: 14,
        height: 14,
        borderRadius: '50%',
        border: '1px solid var(--ink-muted)',
        color: 'var(--ink-muted)',
        fontSize: 9,
        fontWeight: 700,
        display: 'inline-flex',
        alignItems: 'center',
        justifyContent: 'center',
        lineHeight: 1,
        cursor: 'pointer',
        background: 'transparent',
        padding: 0,
      }}
    >
      i
    </button>
  );

  const MetricCell = ({ label, value, tip }: { label: string; value: string; tip: string }) => (
    <div style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
      <span style={{ display: 'inline-flex', alignItems: 'center', gap: 5, fontSize: 13.5, color: 'var(--ink-secondary)', fontWeight: 500 }}>
        {label}
        <InfoBadge title={label} body={tip} />
      </span>
      <strong style={{ fontSize: 24, fontWeight: 800, color: 'var(--ink-primary)', letterSpacing: '-0.02em' }}>
        {value}
      </strong>
    </div>
  );

  return (
    <div
      style={{
        position: 'fixed',
        inset: 0,
        zIndex: 1200,
        background: 'rgba(0,0,0,0.68)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        padding: 16,
      }}
      onClick={onClose}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        style={{
          width: '100%',
          maxWidth: 480,
          maxHeight: '90vh',
          display: 'flex',
          flexDirection: 'column',
          borderRadius: 22,
          background: 'var(--bg-canvas)',
          border: '1px solid var(--border-hairline)',
          overflow: 'hidden',
        }}
      >
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            padding: '12px 14px',
            borderBottom: '1px solid var(--border-hairline)',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <button
              type="button"
              onClick={onClose}
              style={{
                width: 32,
                height: 32,
                borderRadius: '50%',
                background: 'var(--bg-card)',
                display: 'inline-flex',
                alignItems: 'center',
                justifyContent: 'center',
                color: 'var(--ink-primary)',
              }}
            >
              <ArrowLeft size={17} weight="bold" />
            </button>
            <strong style={{ fontSize: 17, fontWeight: 800, color: 'var(--ink-primary)' }}>Post activity</strong>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close post activity"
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
        </div>

        <div style={{ overflowY: 'auto', padding: '18px 16px 22px', display: 'flex', flexDirection: 'column', gap: 18 }}>
          {loading && (
            <div style={{ padding: 48, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 14 }}>
              Loading post analytics…
            </div>
          )}

          {!loading && (error || !data) && (
            <div style={{ padding: 36, textAlign: 'center', display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 10 }}>
              <ChartBar size={34} color="var(--ink-muted)" />
              <div style={{ color: 'var(--ink-secondary)', fontSize: 14 }}>
                {error || 'Post analytics are only available for your own posts.'}
              </div>
            </div>
          )}

          {!loading && data && (
            <>
              <div style={{ fontSize: 19, fontWeight: 800, color: 'var(--ink-primary)', letterSpacing: '-0.02em' }}>
                Post Analytics
              </div>

              <button
                type="button"
                onClick={() => {
                  onOpenPost?.(data.post.id, data.post.kind);
                  onClose();
                }}
                style={{
                  textAlign: 'left',
                  padding: 14,
                  borderRadius: 16,
                  background: 'var(--bg-subtle)',
                  border: '1px solid var(--border-hairline)',
                  display: 'flex',
                  flexDirection: 'column',
                  gap: 8,
                  cursor: onOpenPost ? 'pointer' : 'default',
                }}
              >
                <div style={{ display: 'flex', alignItems: 'center', gap: 7, flexWrap: 'wrap' }}>
                  <Avatar
                    initials={(data.post.author.display_name || data.post.author.handle || 'K').slice(0, 2).toUpperCase()}
                    color="#2E323B"
                    src={data.post.author.avatar_url || undefined}
                    shape={data.post.author.avatar_shape === 'square' ? 'square' : 'circle'}
                    size={22}
                  />
                  <strong style={{ fontSize: 13.5, color: 'var(--ink-primary)' }}>{data.post.author.display_name}</strong>
                  {(data.post.author.verified_since || (data.post.author.account_tier && data.post.author.account_tier !== 'free')) && (
                    <VerifiedSeal size={13} variant={data.post.author.account_tier?.startsWith('org_') ? 'org' : data.post.author.account_tier === 'gov_school' ? 'gov' : 'premium'} />
                  )}
                  <span style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>
                    @{data.post.author.handle} · {fmtDateShort(data.post.published_at)}
                  </span>
                </div>
                {data.post.title && (
                  <div style={{ fontSize: 14.5, fontWeight: 700, color: 'var(--ink-primary)' }}>{data.post.title}</div>
                )}
                {data.post.flair && (
                  <span
                    style={{
                      alignSelf: 'flex-start',
                      padding: '2px 9px',
                      borderRadius: 99,
                      fontSize: 11,
                      fontWeight: 700,
                      background: data.post.flair_color || 'var(--bg-card)',
                      color: data.post.flair_text_color || 'var(--ink-secondary)',
                    }}
                  >
                    {data.post.flair}
                  </span>
                )}
                {data.post.body && (
                  <div style={{ fontSize: 14, color: 'var(--ink-primary)', lineHeight: 1.45, display: '-webkit-box', WebkitLineClamp: 4, WebkitBoxOrient: 'vertical', overflow: 'hidden' }}>
                    {data.post.body}
                  </div>
                )}
                {mediaThumb && (
                  <img
                    src={mediaThumb}
                    alt=""
                    style={{ width: '100%', maxHeight: 150, objectFit: 'cover', borderRadius: 12, marginTop: 2 }}
                  />
                )}
              </button>

              <div
                style={{
                  display: 'grid',
                  gridTemplateColumns: 'repeat(4, 1fr)',
                  padding: '13px 8px',
                  borderRadius: 14,
                  border: '1px solid var(--border-hairline)',
                }}
              >
                {[
                  {
                    icon: data.post.kind === 'squad' ? <ArrowUp size={18} weight="bold" /> : <Heart size={18} />,
                    val: data.post.kind === 'squad' ? data.score : data.likes,
                    lbl: data.post.kind === 'squad' ? 'Score' : 'Likes',
                  },
                  { icon: <Repeat size={18} />, val: data.reposts + data.quotes, lbl: 'Reposts' },
                  { icon: <ChatCircle size={18} />, val: data.replies, lbl: 'Replies' },
                  { icon: <BookmarkSimple size={18} />, val: data.bookmarks, lbl: 'Saves' },
                ].map((c) => (
                  <div key={c.lbl} style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', gap: 4, color: 'var(--ink-secondary)' }}>
                    {c.icon}
                    <strong style={{ fontSize: 15, color: 'var(--ink-primary)' }}>{fmtNum(c.val)}</strong>
                  </div>
                ))}
              </div>

              <div style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
                <span style={{ display: 'inline-flex', alignItems: 'center', gap: 6, fontSize: 14, color: 'var(--ink-secondary)' }}>
                  Impressions
                  <InfoBadge title="Impressions" body="Unique people on Kruz (excluding you) who viewed this post." />
                </span>
                <strong style={{ fontSize: 34, fontWeight: 800, color: 'var(--ink-primary)', letterSpacing: '-0.03em' }}>
                  {fmtNum(data.impressions)}
                </strong>
              </div>

              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 18 }}>
                <MetricCell
                  label="Engagements"
                  value={fmtNum(data.engagements)}
                  tip="Total likes/votes, replies, reposts, quotes, bookmarks, detail expands, profile visits, link clicks, and new follows."
                />
                <MetricCell
                  label="Detail expands"
                  value={fmtNum(data.detail_expands)}
                  tip="Unique viewers who opened this post to view the full thread or replies."
                />
                <MetricCell
                  label="Profile visits"
                  value={fmtNum(data.profile_visits)}
                  tip="Unique viewers who opened your profile directly from this post."
                />
                <MetricCell
                  label="Engagement rate"
                  value={`${Number(data.engagement_rate || 0).toFixed(1)}%`}
                  tip="Total engagements divided by unique impressions."
                />
                <MetricCell
                  label="New followers"
                  value={fmtNum(data.new_followers)}
                  tip="Accounts that followed you directly after seeing this post."
                />
                <MetricCell
                  label="Link clicks"
                  value={fmtNum(data.link_clicks)}
                  tip="Unique viewers who tapped a link in this post."
                />
                {data.post.kind === 'reel' && (
                  <>
                    <MetricCell
                      label="Avg. watch time"
                      value={`${Number(data.avg_dwell_sec || 0).toFixed(1)}s`}
                      tip="Average seconds viewers stayed on this Reel."
                    />
                    <MetricCell
                      label="Completions"
                      value={fmtNum(data.watch_completions)}
                      tip="Times viewers watched this Reel to completion."
                    />
                  </>
                )}
              </div>

              {data.series.length > 0 && data.series.some((s) => s.impressions > 0) && (
                <div
                  style={{
                    padding: 14,
                    borderRadius: 16,
                    background: 'var(--bg-subtle)',
                    border: '1px solid var(--border-hairline)',
                    display: 'flex',
                    flexDirection: 'column',
                    gap: 10,
                  }}
                >
                  <span style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--ink-secondary)' }}>
                    Last 7 days impressions
                  </span>
                  <div style={{ display: 'flex', alignItems: 'flex-end', gap: 6, height: 84 }}>
                    {data.series.map((pt) => {
                      const pct = pt.impressions === 0 ? 4 : Math.max(8, (pt.impressions / maxSeries) * 100);
                      const isPeak = pt.impressions === maxSeries && maxSeries > 0;
                      return (
                        <div key={pt.label} title={`${pt.label}: ${pt.impressions}`} style={{ flex: 1, height: '100%', display: 'flex', alignItems: 'flex-end' }}>
                          <div
                            style={{
                              width: '100%',
                              height: `${pct}%`,
                              borderRadius: 5,
                              background: isPeak ? 'var(--brand)' : 'var(--ink-muted)',
                              opacity: isPeak ? 1 : 0.45,
                            }}
                          />
                        </div>
                      );
                    })}
                  </div>
                  <div style={{ display: 'flex', justifyContent: 'space-between', fontSize: 11, color: 'var(--ink-muted)' }}>
                    <span>{data.series[0]?.label}</span>
                    <span>{data.series[data.series.length - 1]?.label}</span>
                  </div>
                </div>
              )}

              <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>
                Only you can see analytics for your posts. Views exclude your own visits.
              </div>
            </>
          )}
        </div>
      </div>

      {infoTip && (
        <div
          onClick={() => setInfoTip(null)}
          style={{
            position: 'fixed',
            inset: 0,
            zIndex: 1300,
            background: 'rgba(0,0,0,0.55)',
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'center',
            padding: 20,
          }}
        >
          <div
            onClick={(e) => e.stopPropagation()}
            style={{
              width: '100%',
              maxWidth: 340,
              padding: 18,
              borderRadius: 18,
              background: 'var(--bg-subtle)',
              border: '1px solid var(--border-hairline)',
              display: 'flex',
              flexDirection: 'column',
              gap: 10,
            }}
          >
            <strong style={{ fontSize: 15.5, color: 'var(--ink-primary)' }}>{infoTip.title}</strong>
            <div style={{ fontSize: 13.5, color: 'var(--ink-secondary)', lineHeight: 1.5 }}>{infoTip.body}</div>
            <button
              type="button"
              onClick={() => setInfoTip(null)}
              style={{
                alignSelf: 'flex-end',
                padding: '6px 14px',
                borderRadius: 99,
                background: 'var(--brand)',
                color: '#fff',
                fontSize: 13,
                fontWeight: 700,
              }}
            >
              Got it
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
