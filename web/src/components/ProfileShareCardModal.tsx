import { useEffect, useMemo, useRef, useState } from 'react';
import { Check, DownloadSimple, Export, FilePdf, Image as ImageIcon, LinkSimple, X } from '@phosphor-icons/react';
import type { UserProfile } from '../types';
import { encodeQrMatrix, formatKruzPassId } from '../utils/qrCode';
import { canvasToPdfBlob } from '../utils/pdfExport';
import { formatProfileDayMonthYear } from '../services/kruzApi';
import { nativeShareUrl, profileShareUrl } from '../services/shareLinks';
import { VerifiedSeal } from './Icons';

export type KruzPassFinish = 'flame' | 'obsidian' | 'chalk';

interface FinishTokens {
  id: KruzPassFinish;
  label: string;
  swatch: string;
  lowerBg: string;
  lowerBorder: string;
  ink: string;
  muted: string;
  outline: string;
  primaryBtnBg: string;
  primaryBtnInk: string;
  qrColor: string;
  lensColor: string;
}

const FINISHES: Record<KruzPassFinish, FinishTokens> = {
  flame: {
    id: 'flame',
    label: 'Flame',
    swatch: '#FF4F04',
    lowerBg: '#FF4F04',
    lowerBorder: 'rgba(12, 12, 14, 0.08)',
    ink: '#0C0C0E',
    muted: 'rgba(12, 12, 14, 0.66)',
    outline: 'rgba(12, 12, 14, 0.22)',
    primaryBtnBg: '#0C0C0E',
    primaryBtnInk: '#FFFFFF',
    qrColor: '#0C0C0E',
    lensColor: '#FF4F04',
  },
  obsidian: {
    id: 'obsidian',
    label: 'Obsidian',
    swatch: '#1A1A20',
    lowerBg: '#141418',
    lowerBorder: 'rgba(255, 255, 255, 0.11)',
    ink: '#F5F5F7',
    muted: 'rgba(245, 245, 247, 0.56)',
    outline: 'rgba(255, 255, 255, 0.18)',
    primaryBtnBg: '#FF4F04',
    primaryBtnInk: '#FFFFFF',
    qrColor: '#F5F5F7',
    lensColor: '#FF4F04',
  },
  chalk: {
    id: 'chalk',
    label: 'Chalk',
    swatch: '#ECEBE6',
    lowerBg: '#ECEBE6',
    lowerBorder: 'rgba(12, 12, 14, 0.08)',
    ink: '#0C0C0E',
    muted: 'rgba(12, 12, 14, 0.58)',
    outline: 'rgba(12, 12, 14, 0.20)',
    primaryBtnBg: '#0C0C0E',
    primaryBtnInk: '#FFFFFF',
    qrColor: '#0C0C0E',
    lensColor: '#0C0C0E',
  },
};

function compactCount(n: number): string {
  const safe = Math.max(0, Math.floor(Number.isFinite(n) ? n : 0));
  if (safe >= 1_000_000) return `${(safe / 1_000_000).toFixed(safe >= 10_000_000 ? 0 : 1).replace(/\.0$/, '')}M`;
  if (safe >= 1_000) return `${(safe / 1_000).toFixed(safe >= 10_000 ? 0 : 1).replace(/\.0$/, '')}K`;
  return String(safe);
}

function roundRect(ctx: CanvasRenderingContext2D, x: number, y: number, w: number, h: number, r: number) {
  const radius = Math.min(r, w / 2, h / 2);
  ctx.beginPath();
  ctx.moveTo(x + radius, y);
  ctx.arcTo(x + w, y, x + w, y + h, radius);
  ctx.arcTo(x + w, y + h, x, y + h, radius);
  ctx.arcTo(x, y + h, x, y, radius);
  ctx.arcTo(x, y, x + w, y, radius);
  ctx.closePath();
}

function drawKruzMarkCanvas(ctx: CanvasRenderingContext2D, left: number, top: number, size: number, fill: string, eyeFill: string) {
  const s = size / 100;
  ctx.save();
  ctx.translate(left, top);
  ctx.scale(s, s);
  ctx.fillStyle = fill;
  ctx.beginPath();
  ctx.moveTo(44.8, 18.8);
  ctx.quadraticCurveTo(50, 10, 55.2, 18.8);
  ctx.lineTo(89.2, 78.6);
  ctx.quadraticCurveTo(94.2, 87.3, 84.2, 87.3);
  ctx.lineTo(15.8, 87.3);
  ctx.quadraticCurveTo(5.8, 87.3, 10.8, 78.6);
  ctx.closePath();
  ctx.fill();

  ctx.fillStyle = eyeFill;
  ctx.save();
  ctx.translate(42.2, 43.2);
  ctx.rotate((23 * Math.PI) / 180);
  roundRect(ctx, -2.8, -6.4, 5.6, 12.8, 2.8);
  ctx.fill();
  ctx.restore();
  ctx.save();
  ctx.translate(57.8, 43.2);
  ctx.rotate((-23 * Math.PI) / 180);
  roundRect(ctx, -2.8, -6.4, 5.6, 12.8, 2.8);
  ctx.fill();
  ctx.restore();
  ctx.restore();
}

function loadImageCorsSafe(src: string): Promise<HTMLImageElement | null> {
  return new Promise((resolve) => {
    const img = new Image();
    img.crossOrigin = 'anonymous';
    img.onload = () => resolve(img);
    img.onerror = () => resolve(null);
    img.src = src;
  });
}

async function renderKruzPassCanvas(params: {
  profile: UserProfile;
  finish: FinishTokens;
  shareUrl: string;
  passId: string;
  campusLabel: string;
  joinedLabel: string;
  identityLabel: string;
  isOrg: boolean;
  followersCount: number;
  followingCount: number;
  karmaCount: number;
  achievementsCount: number;
}): Promise<HTMLCanvasElement> {
  const W = 1080;
  const H = 1480;
  const canvas = document.createElement('canvas');
  canvas.width = W;
  canvas.height = H;
  const ctx = canvas.getContext('2d');
  if (!ctx) return canvas;

  const { profile, finish, shareUrl, passId, campusLabel, joinedLabel, identityLabel, isOrg, followersCount, followingCount, karmaCount, achievementsCount } = params;

  // Matte obsidian backdrop
  ctx.fillStyle = '#0B0B0E';
  ctx.fillRect(0, 0, W, H);

  // Subtle top bar wordmark
  ctx.fillStyle = '#F5F5F7';
  ctx.font = '800 34px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.textBaseline = 'middle';
  drawKruzMarkCanvas(ctx, 110, 74, 42, '#FF4F04', '#FFFFFF');
  ctx.fillText('Kruz Pass', 166, 96);

  ctx.fillStyle = 'rgba(245, 245, 247, 0.48)';
  ctx.font = '600 24px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.textAlign = 'right';
  ctx.fillText('app.kruzsocial.xyz', W - 110, 96);
  ctx.textAlign = 'left';

  // Two-tone physical pass container
  const cardX = 96;
  const cardW = W - cardX * 2; // 888
  const upperY = 176;
  const upperH = 446;
  const lowerY = 562;
  const lowerH = 548;

  // Upper plate (#F6F6F4 warm editorial alabaster)
  ctx.save();
  roundRect(ctx, cardX, upperY, cardW, upperH, 68);
  ctx.fillStyle = '#F6F6F4';
  ctx.fill();
  ctx.restore();

  // Top-left display name + subtitle
  ctx.fillStyle = '#0C0C0E';
  ctx.font = '800 58px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.textBaseline = 'top';
  const cleanName = (profile.name || profile.handle || 'Kruz User').trim();
  const words = cleanName.split(/\s+/);
  let nameLine1 = cleanName;
  let nameLine2 = '';
  if (words.length >= 2 && cleanName.length > 11) {
    const mid = Math.ceil(words.length / 2);
    nameLine1 = words.slice(0, mid).join(' ');
    nameLine2 = words.slice(mid).join(' ');
  }
  ctx.fillText(nameLine1.slice(0, 18), cardX + 60, upperY + 60);
  let subY = upperY + 132;
  if (nameLine2) {
    ctx.fillText(nameLine2.slice(0, 18), cardX + 60, upperY + 124);
    subY = upperY + 196;
  }
  ctx.fillStyle = '#5E5E66';
  ctx.font = '600 26px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.fillText(joinedLabel || `@${profile.handle}`, cardX + 60, subY);

  // Top-right minimal intersecting Venn emblem
  const vc1x = cardX + cardW - 148;
  const vc2x = cardX + cardW - 102;
  const vcy = upperY + 106;
  const vr = 42;
  ctx.save();
  ctx.beginPath();
  ctx.arc(vc1x, vcy, vr, 0, Math.PI * 2);
  ctx.clip();
  ctx.beginPath();
  ctx.arc(vc2x, vcy, vr, 0, Math.PI * 2);
  ctx.fillStyle = finish.lensColor;
  ctx.fill();
  ctx.restore();

  ctx.strokeStyle = '#141418';
  ctx.lineWidth = 2.6;
  ctx.beginPath();
  ctx.arc(vc1x, vcy, vr, 0, Math.PI * 2);
  ctx.stroke();
  ctx.beginPath();
  ctx.arc(vc2x, vcy, vr, 0, Math.PI * 2);
  ctx.stroke();

  ctx.fillStyle = '#5E5E66';
  ctx.font = '600 23px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.textAlign = 'center';
  ctx.fillText(campusLabel.slice(0, 14), (vc1x + vc2x) / 2, vcy + 58);
  ctx.textAlign = 'left';

  // Lower accent plate
  ctx.save();
  roundRect(ctx, cardX, lowerY, cardW, lowerH, 68);
  ctx.fillStyle = finish.lowerBg;
  ctx.fill();
  ctx.strokeStyle = finish.lowerBorder;
  ctx.lineWidth = 2;
  ctx.stroke();
  ctx.restore();

  // Center-bottom portrait resting on the seam
  const avSize = 236;
  const avX = W / 2 - avSize / 2;
  const avY = lowerY - avSize * 0.72;
  const avR = isOrg ? Math.round(avSize * 0.24) : avSize / 2;

  ctx.save();
  roundRect(ctx, avX - 10, avY - 10, avSize + 20, avSize + 20, isOrg ? avR + 10 : (avSize + 20) / 2);
  ctx.fillStyle = '#F6F6F4';
  ctx.fill();
  ctx.restore();

  ctx.save();
  roundRect(ctx, avX, avY, avSize, avSize, avR);
  ctx.clip();
  const img = profile.avatarUrl ? await loadImageCorsSafe(profile.avatarUrl) : null;
  if (img) {
    const scale = Math.max(avSize / img.width, avSize / img.height);
    const dw = img.width * scale;
    const dh = img.height * scale;
    ctx.drawImage(img, avX + (avSize - dw) / 2, avY + (avSize - dh) / 2, dw, dh);
  } else {
    ctx.fillStyle = '#16161B';
    ctx.fillRect(avX, avY, avSize, avSize);
    ctx.fillStyle = '#F6F6F4';
    ctx.font = '800 84px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText((profile.initials || profile.handle.slice(0, 2) || 'K').toUpperCase(), avX + avSize / 2, avY + avSize / 2 + 4);
    ctx.textAlign = 'left';
  }
  ctx.restore();

  // Seam-right minimal cluster (Kruz mark + badge count)
  const clusterY = lowerY - 34;
  const cxRight = cardX + cardW - 60;
  ctx.save();
  roundRect(ctx, cxRight - 178, clusterY - 34, 178, 68, 34);
  ctx.fillStyle = '#F6F6F4';
  ctx.fill();
  ctx.restore();
  drawKruzMarkCanvas(ctx, cxRight - 156, clusterY - 21, 42, '#FF4F04', '#FFFFFF');
  ctx.fillStyle = '#0C0C0E';
  ctx.font = '800 24px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.textBaseline = 'middle';
  ctx.fillText(achievementsCount > 0 ? `${achievementsCount} badges` : 'Verified', cxRight - 104, clusterY + 1);
  ctx.textBaseline = 'top';

  // Lower plate header row
  ctx.fillStyle = finish.muted;
  ctx.font = '600 25px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.fillText(identityLabel, cardX + 60, lowerY + 86);
  ctx.fillStyle = finish.ink;
  ctx.font = '800 44px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.fillText('Profile Pass', cardX + 60, lowerY + 122);

  // Real scannable QR code directly on accent plate (NO white box)
  const qr = encodeQrMatrix(shareUrl);
  const qrBoxSize = 266;
  const qrX = cardX + 60;
  const qrY = lowerY + 216;
  const modSize = qrBoxSize / qr.size;
  ctx.fillStyle = finish.qrColor;
  for (let r = 0; r < qr.size; r++) {
    for (let c = 0; c < qr.size; c++) {
      if (qr.modules[r][c]) {
        ctx.fillRect(qrX + c * modSize, qrY + r * modSize, modSize + 0.5, modSize + 0.5);
      }
    }
  }

  // Right spec list
  const specX = qrX + qrBoxSize + 58;
  const specs: Array<[string, string]> = [
    ['Username', `@${profile.handle}`],
    ['Campus', campusLabel],
    ['Kruz ID', passId],
  ];
  specs.forEach(([label, val], idx) => {
    const sy = qrY + 16 + idx * 86;
    ctx.fillStyle = finish.muted;
    ctx.font = '600 24px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
    ctx.fillText(label, specX, sy);
    ctx.fillStyle = finish.ink;
    ctx.font = '800 32px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
    ctx.fillText(val.slice(0, 18), specX, sy + 32);
  });

  // Lower matte snapshot bar
  const snapY = 1176;
  ctx.fillStyle = 'rgba(245, 245, 247, 0.55)';
  ctx.font = '600 25px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.fillText('Profile Snapshot', cardX + 8, snapY);

  const stats: Array<[string, string]> = [
    [compactCount(followersCount), 'Followers'],
    [compactCount(followingCount), 'Following'],
    [compactCount(karmaCount), 'Karma'],
  ];
  const tileGap = 24;
  const tileW = (cardW - tileGap * 2) / 3;
  stats.forEach(([num, label], i) => {
    const tx = cardX + i * (tileW + tileGap);
    const ty = snapY + 48;
    roundRect(ctx, tx, ty, tileW, 134, 28);
    ctx.fillStyle = i === 0 ? '#18181D' : '#131317';
    ctx.fill();
    ctx.strokeStyle = 'rgba(255, 255, 255, 0.08)';
    ctx.lineWidth = 1.5;
    ctx.stroke();

    ctx.fillStyle = '#F5F5F7';
    ctx.font = '800 44px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
    ctx.fillText(num, tx + 28, ty + 28);
    ctx.fillStyle = 'rgba(245, 245, 247, 0.52)';
    ctx.font = '600 22px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
    ctx.fillText(label, tx + 28, ty + 84);
  });

  // Bottom handle footer
  ctx.fillStyle = 'rgba(245, 245, 247, 0.40)';
  ctx.font = '600 22px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.textAlign = 'center';
  ctx.fillText(shareUrl.replace(/^https?:\/\//, ''), W / 2, H - 56);
  ctx.textAlign = 'left';

  return canvas;
}

export interface ProfileShareCardModalProps {
  profile: UserProfile;
  followersCount: number;
  followingCount: number;
  karmaCount: number;
  achievementsCount?: number;
  onToast: (msg: string) => void;
  onClose: () => void;
}

export function ProfileShareCardModal({
  profile,
  followersCount,
  followingCount,
  karmaCount,
  achievementsCount = 0,
  onToast,
  onClose,
}: ProfileShareCardModalProps) {
  const [finishId, setFinishId] = useState<KruzPassFinish>('flame');
  const [copied, setCopied] = useState(false);
  const [busy, setBusy] = useState<'share-png' | 'share-pdf' | 'save-png' | 'save-pdf' | null>(null);
  const [exportMenu, setExportMenu] = useState<'share' | 'download' | null>(null);
  const copiedTimerRef = useRef<number | null>(null);

  const finish = FINISHES[finishId];
  const cleanHandle = (profile.handle || 'kruz').trim().replace(/^@+/, '');
  const shareUrl = useMemo(() => profileShareUrl(cleanHandle), [cleanHandle]);
  const qr = useMemo(() => encodeQrMatrix(shareUrl), [shareUrl]);
  const passId = useMemo(() => formatKruzPassId(profile.id || cleanHandle), [profile.id, cleanHandle]);
  const isOrg = Boolean(profile.subscriptionTier?.startsWith('org_') || profile.avatarShape === 'square');
  const isGov = Boolean(profile.isGov || profile.subscriptionTier === 'gov_school');
  const campusLabel =
    profile.campus && profile.campus.toUpperCase() !== 'ALL'
      ? profile.campus
      : profile.location?.trim() || 'Kruz';
  const joinedFormatted = profile.joinedDate ? formatProfileDayMonthYear(profile.joinedDate) : '';
  const joinedLabel = joinedFormatted ? `Joined ${joinedFormatted}` : `@${cleanHandle}`;
  const identityLabel = isGov
    ? 'Campus & SUG Official'
    : isOrg
      ? 'Verified Organization'
      : profile.verified
        ? 'Verified Member'
        : 'Kruz Identity';

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        if (exportMenu) {
          setExportMenu(null);
        } else {
          onClose();
        }
      }
    };
    window.addEventListener('keydown', onKey);
    return () => {
      window.removeEventListener('keydown', onKey);
      if (copiedTimerRef.current !== null) window.clearTimeout(copiedTimerRef.current);
    };
  }, [onClose, exportMenu]);

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(shareUrl);
    } catch {
      // Fallback handled by toast below
    }
    setCopied(true);
    onToast('Profile link copied');
    if (copiedTimerRef.current !== null) window.clearTimeout(copiedTimerRef.current);
    copiedTimerRef.current = window.setTimeout(() => setCopied(false), 1800);
  };

  const buildExportBlob = async (format: 'png' | 'pdf'): Promise<Blob | null> => {
    const canvas = await renderKruzPassCanvas({
      profile,
      finish,
      shareUrl,
      passId,
      campusLabel,
      joinedLabel,
      identityLabel,
      isOrg,
      followersCount,
      followingCount,
      karmaCount,
      achievementsCount,
    });
    if (format === 'pdf') {
      return canvasToPdfBlob(canvas, 0.96);
    }
    return new Promise((resolve) => canvas.toBlob((blob) => resolve(blob), 'image/png'));
  };

  const triggerBlobDownload = (blob: Blob, filename: string) => {
    const objUrl = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = objUrl;
    a.download = filename;
    document.body.appendChild(a);
    a.click();
    document.body.removeChild(a);
    window.setTimeout(() => URL.revokeObjectURL(objUrl), 2500);
  };

  const handleDownload = async (format: 'png' | 'pdf') => {
    if (busy) return;
    setExportMenu(null);
    setBusy(format === 'pdf' ? 'save-pdf' : 'save-png');
    try {
      const blob = await buildExportBlob(format);
      if (!blob) throw new Error('export failed');
      triggerBlobDownload(blob, `kruz-pass-${cleanHandle}.${format}`);
      onToast(format === 'pdf' ? 'Kruz Pass PDF downloaded' : 'Kruz Pass image downloaded');
    } catch {
      onToast(format === 'pdf' ? 'Could not export Kruz Pass PDF' : 'Could not export Kruz Pass image');
    } finally {
      setBusy(null);
    }
  };

  const handleShareFormat = async (format: 'png' | 'pdf') => {
    if (busy) return;
    setExportMenu(null);
    setBusy(format === 'pdf' ? 'share-pdf' : 'share-png');
    const filename = `kruz-pass-${cleanHandle}.${format}`;
    const mime = format === 'pdf' ? 'application/pdf' : 'image/png';
    try {
      const blob = await buildExportBlob(format);
      if (!blob) throw new Error('export failed');
      if (typeof navigator !== 'undefined' && typeof navigator.share === 'function') {
        const file = new File([blob], filename, { type: mime });
        const canShareFiles =
          typeof navigator.canShare === 'function' && navigator.canShare({ files: [file] });
        if (canShareFiles) {
          await navigator.share({
            title: `${profile.name} (@${cleanHandle}) · Kruz Pass`,
            text: profile.bio || `Find @${cleanHandle} on Kruz`,
            url: shareUrl,
            files: [file],
          });
          return;
        }
      }
      triggerBlobDownload(blob, filename);
      try {
        await navigator.clipboard.writeText(shareUrl);
      } catch {
        // Ignore clipboard errors in restricted contexts
      }
      onToast(
        format === 'pdf'
          ? 'Kruz Pass PDF downloaded & link copied'
          : 'Kruz Pass image downloaded & link copied',
      );
    } catch (err) {
      if (!(err instanceof DOMException && err.name === 'AbortError')) {
        onToast(format === 'pdf' ? 'Could not share Kruz Pass PDF' : 'Could not share Kruz Pass image');
      }
    } finally {
      setBusy(null);
    }
  };

  const handleShareLink = async () => {
    setExportMenu(null);
    await nativeShareUrl({
      title: `${profile.name} (@${cleanHandle}) on Kruz`,
      text: profile.bio || `View @${cleanHandle} on Kruz`,
      url: shareUrl,
      onToast,
    });
  };

  const nameParts = (profile.name || cleanHandle).trim().split(/\s+/);
  const firstNameLine = nameParts.length >= 2 && (profile.name || '').length > 11
    ? nameParts.slice(0, Math.ceil(nameParts.length / 2)).join(' ')
    : (profile.name || cleanHandle);
  const secondNameLine = nameParts.length >= 2 && (profile.name || '').length > 11
    ? nameParts.slice(Math.ceil(nameParts.length / 2)).join(' ')
    : '';

  const clipId = `kruz-venn-${cleanHandle.replace(/[^a-zA-Z0-9]/g, '') || 'user'}`;

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="Kruz Pass profile share card"
      onClick={onClose}
      style={{
        position: 'fixed',
        inset: 0,
        zIndex: 1400,
        background: '#0B0B0E',
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        overflowY: 'auto',
        WebkitOverflowScrolling: 'touch',
        padding: '16px 18px 36px',
      }}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        style={{
          width: '100%',
          maxWidth: 400,
          display: 'flex',
          flexDirection: 'column',
          gap: 18,
        }}
      >
        {/* Top chrome bar */}
        <div
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            height: 44,
          }}
        >
          <button
            type="button"
            onClick={onClose}
            aria-label="Close Kruz Pass"
            style={{
              width: 38,
              height: 38,
              borderRadius: '50%',
              background: '#1B1B20',
              border: '1px solid rgba(255,255,255,0.08)',
              color: '#F5F5F7',
              display: 'inline-flex',
              alignItems: 'center',
              justifyContent: 'center',
              cursor: 'pointer',
            }}
          >
            <X size={17} weight="bold" />
          </button>
          <span
            style={{
              fontSize: 17,
              fontWeight: 800,
              letterSpacing: '-0.025em',
              color: '#F5F5F7',
            }}
          >
            Kruz Pass
          </span>
          <div style={{ width: 38 }} aria-hidden="true" />
        </div>

        {/* Two-tone physical ID pass */}
        <div style={{ position: 'relative', display: 'flex', flexDirection: 'column' }}>
          {/* Upper Plate — Warm Editorial Alabaster (#F6F6F4) */}
          <div
            style={{
              position: 'relative',
              background: '#F6F6F4',
              color: '#0C0C0E',
              borderRadius: '30px 30px 0 0',
              padding: '24px 24px 58px',
              minHeight: 196,
              display: 'flex',
              flexDirection: 'column',
              justifyContent: 'space-between',
            }}
          >
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 14 }}>
              <div style={{ minWidth: 0, flex: 1 }}>
                <div
                  style={{
                    fontSize: 24,
                    fontWeight: 800,
                    lineHeight: 1.05,
                    letterSpacing: '-0.035em',
                    color: '#0C0C0E',
                    display: 'flex',
                    alignItems: 'center',
                    gap: 5,
                    flexWrap: 'wrap',
                  }}
                >
                  <span>{firstNameLine}</span>
                  {!secondNameLine && profile.verified && (
                    <VerifiedSeal size={16} variant={isOrg ? 'org' : isGov ? 'gov' : 'premium'} />
                  )}
                </div>
                {secondNameLine && (
                  <div
                    style={{
                      fontSize: 24,
                      fontWeight: 800,
                      lineHeight: 1.05,
                      letterSpacing: '-0.035em',
                      color: '#0C0C0E',
                      display: 'flex',
                      alignItems: 'center',
                      gap: 5,
                    }}
                  >
                    <span>{secondNameLine}</span>
                    {profile.verified && (
                      <VerifiedSeal size={16} variant={isOrg ? 'org' : isGov ? 'gov' : 'premium'} />
                    )}
                  </div>
                )}
                <div
                  style={{
                    marginTop: 7,
                    fontSize: 12,
                    fontWeight: 600,
                    color: '#5E5E66',
                    fontVariantNumeric: 'tabular-nums',
                  }}
                >
                  {joinedLabel}
                </div>
              </div>

              {/* Minimal Kruz intersecting geometric Venn emblem */}
              <div style={{ display: 'flex', flexDirection: 'column', alignItems: 'center', flexShrink: 0 }}>
                <svg width="64" height="42" viewBox="0 0 64 42" aria-hidden="true">
                  <defs>
                    <clipPath id={clipId}>
                      <circle cx="23" cy="21" r="18" />
                    </clipPath>
                  </defs>
                  <circle cx="41" cy="21" r="18" fill={finish.lensColor} clipPath={`url(#${clipId})`} />
                  <circle cx="23" cy="21" r="18" fill="none" stroke="#141418" strokeWidth="1.2" />
                  <circle cx="41" cy="21" r="18" fill="none" stroke="#141418" strokeWidth="1.2" />
                </svg>
                <span
                  style={{
                    marginTop: 3,
                    fontSize: 10.5,
                    fontWeight: 600,
                    color: '#5E5E66',
                    letterSpacing: '0.01em',
                  }}
                >
                  {campusLabel}
                </span>
              </div>
            </div>
          </div>

          {/* Focal portrait resting cleanly across the transition seam */}
          <div
            style={{
              position: 'relative',
              zIndex: 4,
              marginTop: -66,
              marginBottom: -40,
              padding: '0 22px',
              display: 'flex',
              alignItems: 'flex-end',
              justifyContent: 'center',
              pointerEvents: 'none',
            }}
          >
            <div
              style={{
                width: 108,
                height: 108,
                borderRadius: isOrg ? 26 : '50%',
                border: '4px solid #F6F6F4',
                background: '#16161B',
                overflow: 'hidden',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                flexShrink: 0,
              }}
            >
              {profile.avatarUrl ? (
                <img
                  src={profile.avatarUrl}
                  alt={profile.name}
                  style={{ width: '100%', height: '100%', objectFit: 'cover' }}
                />
              ) : (
                <span style={{ color: '#F6F6F4', fontSize: 34, fontWeight: 800, letterSpacing: '-0.03em' }}>
                  {(profile.initials || cleanHandle.slice(0, 2) || 'K').toUpperCase()}
                </span>
              )}
            </div>

            {/* Right-side seam mini cluster */}
            <div
              style={{
                position: 'absolute',
                right: 22,
                bottom: 24,
                display: 'inline-flex',
                alignItems: 'center',
              }}
            >
              <span
                style={{
                  width: 30,
                  height: 30,
                  borderRadius: '50%',
                  background: '#0C0C0E',
                  border: '2px solid #F6F6F4',
                  display: 'inline-flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  zIndex: 2,
                }}
              >
                <svg width="14" height="14" viewBox="0 0 100 100" aria-hidden="true">
                  <path
                    d="M44.8 18.8 Q50 10 55.2 18.8 L89.2 78.6 Q94.2 87.3 84.2 87.3 L15.8 87.3 Q5.8 87.3 10.8 78.6 Z"
                    fill="#FF4F04"
                  />
                  <rect x="39.4" y="36.8" width="5.6" height="12.8" rx="2.8" fill="#FFFFFF" transform="rotate(23 42.2 43.2)" />
                  <rect x="55" y="36.8" width="5.6" height="12.8" rx="2.8" fill="#FFFFFF" transform="rotate(-23 57.8 43.2)" />
                </svg>
              </span>
              <span
                style={{
                  marginLeft: -8,
                  height: 30,
                  padding: '0 10px 0 14px',
                  borderRadius: 99,
                  background: '#F6F6F4',
                  border: '1px solid rgba(12,12,14,0.10)',
                  color: '#0C0C0E',
                  fontSize: 11,
                  fontWeight: 800,
                  fontVariantNumeric: 'tabular-nums',
                  display: 'inline-flex',
                  alignItems: 'center',
                  zIndex: 1,
                }}
              >
                {achievementsCount > 0 ? achievementsCount : compactCount(followersCount)}
              </span>
            </div>
          </div>

          {/* Lower Plate — Signature Tactile Accent */}
          <div
            style={{
              position: 'relative',
              zIndex: 2,
              background: finish.lowerBg,
              border: `1px solid ${finish.lowerBorder}`,
              borderRadius: 28,
              padding: '54px 24px 26px',
              color: finish.ink,
              transition: 'background-color 180ms ease, color 180ms ease',
            }}
          >
            {/* Header + 3 circular action buttons */}
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', gap: 12 }}>
              <div style={{ minWidth: 0 }}>
                <div style={{ fontSize: 11.5, fontWeight: 600, color: finish.muted }}>{identityLabel}</div>
                <div style={{ fontSize: 19, fontWeight: 800, letterSpacing: '-0.025em', color: finish.ink }}>
                  Profile Pass
                </div>
              </div>

              <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexShrink: 0 }}>
                <button
                  type="button"
                  onClick={handleCopy}
                  aria-label="Copy profile link"
                  title="Copy link"
                  style={{
                    width: 38,
                    height: 38,
                    borderRadius: '50%',
                    border: `1px solid ${finish.outline}`,
                    background: 'transparent',
                    color: finish.ink,
                    display: 'inline-flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    cursor: 'pointer',
                  }}
                >
                  {copied ? <Check size={16} weight="bold" /> : <LinkSimple size={16} weight="bold" />}
                </button>

                <button
                  type="button"
                  onClick={() => setExportMenu((prev) => (prev === 'share' ? null : 'share'))}
                  disabled={busy !== null}
                  aria-label="Share Kruz Pass"
                  aria-expanded={exportMenu === 'share'}
                  title="Share as Image, PDF, or Link"
                  style={{
                    width: 42,
                    height: 42,
                    borderRadius: '50%',
                    border: 'none',
                    background: finish.primaryBtnBg,
                    color: finish.primaryBtnInk,
                    display: 'inline-flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    cursor: busy ? 'wait' : 'pointer',
                    opacity: busy === 'share-png' || busy === 'share-pdf' ? 0.72 : 1,
                  }}
                >
                  <Export size={17} weight="bold" />
                </button>

                <button
                  type="button"
                  onClick={() => setExportMenu((prev) => (prev === 'download' ? null : 'download'))}
                  disabled={busy !== null}
                  aria-label="Download Kruz Pass"
                  aria-expanded={exportMenu === 'download'}
                  title="Download as PNG or PDF"
                  style={{
                    width: 38,
                    height: 38,
                    borderRadius: '50%',
                    border: `1px solid ${finish.outline}`,
                    background: 'transparent',
                    color: finish.ink,
                    display: 'inline-flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                    cursor: busy ? 'wait' : 'pointer',
                    opacity: busy === 'save-png' || busy === 'save-pdf' ? 0.72 : 1,
                  }}
                >
                  <DownloadSimple size={16} weight="bold" />
                </button>
              </div>
            </div>

            {/* Scannable QR directly on accent plate + Spec List */}
            <div style={{ marginTop: 22, display: 'flex', alignItems: 'center', gap: 22 }}>
              <div style={{ width: 128, height: 128, flexShrink: 0 }}>
                <svg
                  width="128"
                  height="128"
                  viewBox={`0 0 ${qr.size} ${qr.size}`}
                  shapeRendering="crispEdges"
                  aria-label={`QR code for ${shareUrl}`}
                >
                  {qr.modules.map((row, r) =>
                    row.map((dark, c) =>
                      dark ? (
                        <rect key={`${r}-${c}`} x={c} y={r} width={1.02} height={1.02} fill={finish.qrColor} />
                      ) : null,
                    ),
                  )}
                </svg>
              </div>

              <div style={{ flex: 1, minWidth: 0, display: 'flex', flexDirection: 'column', gap: 11 }}>
                <div>
                  <div style={{ fontSize: 11, fontWeight: 600, color: finish.muted }}>Username</div>
                  <div
                    style={{
                      fontSize: 14.5,
                      fontWeight: 800,
                      color: finish.ink,
                      letterSpacing: '-0.015em',
                      whiteSpace: 'nowrap',
                      overflow: 'hidden',
                      textOverflow: 'ellipsis',
                    }}
                  >
                    @{cleanHandle}
                  </div>
                </div>
                <div>
                  <div style={{ fontSize: 11, fontWeight: 600, color: finish.muted }}>Campus</div>
                  <div
                    style={{
                      fontSize: 14.5,
                      fontWeight: 800,
                      color: finish.ink,
                      letterSpacing: '-0.015em',
                      whiteSpace: 'nowrap',
                      overflow: 'hidden',
                      textOverflow: 'ellipsis',
                    }}
                  >
                    {campusLabel}
                  </div>
                </div>
                <div>
                  <div style={{ fontSize: 11, fontWeight: 600, color: finish.muted }}>Kruz ID</div>
                  <div
                    style={{
                      fontSize: 14.5,
                      fontWeight: 800,
                      color: finish.ink,
                      fontVariantNumeric: 'tabular-nums',
                      letterSpacing: '0.01em',
                    }}
                  >
                    {passId}
                  </div>
                </div>
              </div>
            </div>
          </div>
        </div>

        {/* Lower matte snapshot strip */}
        <div style={{ display: 'flex', flexDirection: 'column', gap: 12, paddingTop: 2 }}>
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '0 4px' }}>
            <span style={{ fontSize: 12.5, fontWeight: 600, color: 'rgba(245,245,247,0.52)' }}>
              Profile Snapshot
            </span>
            {/* 3 tactile finish selector dots */}
            <div style={{ display: 'inline-flex', alignItems: 'center', gap: 8 }} role="radiogroup" aria-label="Card finish">
              {(Object.keys(FINISHES) as KruzPassFinish[]).map((key) => {
                const f = FINISHES[key];
                const selected = finishId === key;
                return (
                  <button
                    key={key}
                    type="button"
                    role="radio"
                    aria-checked={selected}
                    aria-label={`${f.label} finish`}
                    title={f.label}
                    onClick={() => setFinishId(key)}
                    style={{
                      width: 22,
                      height: 22,
                      borderRadius: '50%',
                      background: f.swatch,
                      border: selected ? '2px solid #FFFFFF' : '1px solid rgba(255,255,255,0.28)',
                      padding: 0,
                      cursor: 'pointer',
                    }}
                  />
                );
              })}
            </div>
          </div>

          <div style={{ display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 10 }}>
            {([
              [compactCount(followersCount), 'Followers'],
              [compactCount(followingCount), 'Following'],
              [compactCount(karmaCount), 'Karma'],
            ] as const).map(([val, label], idx) => (
              <div
                key={label}
                style={{
                  borderRadius: 16,
                  padding: '13px 14px',
                  background: idx === 0 ? '#18181D' : '#131317',
                  border: '1px solid rgba(255,255,255,0.07)',
                  display: 'flex',
                  flexDirection: 'column',
                  gap: 2,
                }}
              >
                <span
                  style={{
                    fontSize: 20,
                    fontWeight: 800,
                    letterSpacing: '-0.025em',
                    color: '#F5F5F7',
                    fontVariantNumeric: 'tabular-nums',
                  }}
                >
                  {val}
                </span>
                <span style={{ fontSize: 11.5, fontWeight: 600, color: 'rgba(245,245,247,0.48)' }}>
                  {label}
                </span>
              </div>
            ))}
          </div>

          <div
            style={{
              textAlign: 'center',
              fontSize: 11.5,
              fontWeight: 600,
              color: 'rgba(245,245,247,0.36)',
              paddingTop: 2,
            }}
          >
            {shareUrl.replace(/^https?:\/\//, '')}
          </div>
        </div>
      </div>

      {exportMenu && (
        <div
          onClick={() => setExportMenu(null)}
          style={{
            position: 'fixed',
            inset: 0,
            zIndex: 1450,
            background: 'rgba(0,0,0,0.62)',
            display: 'flex',
            alignItems: 'flex-end',
            justifyContent: 'center',
            padding: '16px 16px 24px',
          }}
        >
          <div
            role="menu"
            aria-label={exportMenu === 'download' ? 'Download Kruz Pass' : 'Share Kruz Pass'}
            onClick={(e) => e.stopPropagation()}
            style={{
              width: '100%',
              maxWidth: 400,
              background: '#141418',
              border: '1px solid rgba(255,255,255,0.10)',
              borderRadius: 22,
              padding: 14,
              display: 'flex',
              flexDirection: 'column',
              gap: 6,
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '4px 6px 8px' }}>
              <span style={{ fontSize: 15, fontWeight: 800, color: '#F5F5F7', letterSpacing: '-0.02em' }}>
                {exportMenu === 'download' ? 'Download Kruz Pass' : 'Share Kruz Pass'}
              </span>
              <button
                type="button"
                onClick={() => setExportMenu(null)}
                aria-label="Close options"
                style={{
                  width: 30,
                  height: 30,
                  borderRadius: '50%',
                  background: 'rgba(255,255,255,0.08)',
                  border: 'none',
                  color: '#F5F5F7',
                  display: 'inline-flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  cursor: 'pointer',
                }}
              >
                <X size={14} weight="bold" />
              </button>
            </div>

            {exportMenu === 'download' ? (
              <>
                <button
                  type="button"
                  role="menuitem"
                  onClick={() => void handleDownload('png')}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: 12,
                    width: '100%',
                    padding: '12px 12px',
                    borderRadius: 14,
                    border: '1px solid rgba(255,255,255,0.06)',
                    background: '#1B1B21',
                    color: '#F5F5F7',
                    textAlign: 'left',
                    cursor: 'pointer',
                  }}
                >
                  <span style={{ width: 38, height: 38, borderRadius: 11, background: 'rgba(255,79,4,0.14)', color: '#FF4F04', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                    <ImageIcon size={19} weight="bold" />
                  </span>
                  <div style={{ minWidth: 0, flex: 1 }}>
                    <div style={{ fontSize: 14.5, fontWeight: 700 }}>Image (PNG)</div>
                    <div style={{ fontSize: 12, color: 'rgba(245,245,247,0.52)', marginTop: 1 }}>1080 × 1480 high-res card</div>
                  </div>
                </button>
                <button
                  type="button"
                  role="menuitem"
                  onClick={() => void handleDownload('pdf')}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: 12,
                    width: '100%',
                    padding: '12px 12px',
                    borderRadius: 14,
                    border: '1px solid rgba(255,255,255,0.06)',
                    background: '#1B1B21',
                    color: '#F5F5F7',
                    textAlign: 'left',
                    cursor: 'pointer',
                  }}
                >
                  <span style={{ width: 38, height: 38, borderRadius: 11, background: 'rgba(255,255,255,0.08)', color: '#F5F5F7', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                    <FilePdf size={19} weight="bold" />
                  </span>
                  <div style={{ minWidth: 0, flex: 1 }}>
                    <div style={{ fontSize: 14.5, fontWeight: 700 }}>PDF Document</div>
                    <div style={{ fontSize: 12, color: 'rgba(245,245,247,0.52)', marginTop: 1 }}>Print & share-ready PDF</div>
                  </div>
                </button>
              </>
            ) : (
              <>
                <button
                  type="button"
                  role="menuitem"
                  onClick={() => void handleShareFormat('png')}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: 12,
                    width: '100%',
                    padding: '12px 12px',
                    borderRadius: 14,
                    border: '1px solid rgba(255,255,255,0.06)',
                    background: '#1B1B21',
                    color: '#F5F5F7',
                    textAlign: 'left',
                    cursor: 'pointer',
                  }}
                >
                  <span style={{ width: 38, height: 38, borderRadius: 11, background: 'rgba(255,79,4,0.14)', color: '#FF4F04', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                    <ImageIcon size={19} weight="bold" />
                  </span>
                  <div style={{ minWidth: 0, flex: 1 }}>
                    <div style={{ fontSize: 14.5, fontWeight: 700 }}>Share as Image (PNG)</div>
                    <div style={{ fontSize: 12, color: 'rgba(245,245,247,0.52)', marginTop: 1 }}>Best for socials & chats</div>
                  </div>
                </button>
                <button
                  type="button"
                  role="menuitem"
                  onClick={() => void handleShareFormat('pdf')}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: 12,
                    width: '100%',
                    padding: '12px 12px',
                    borderRadius: 14,
                    border: '1px solid rgba(255,255,255,0.06)',
                    background: '#1B1B21',
                    color: '#F5F5F7',
                    textAlign: 'left',
                    cursor: 'pointer',
                  }}
                >
                  <span style={{ width: 38, height: 38, borderRadius: 11, background: 'rgba(255,255,255,0.08)', color: '#F5F5F7', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                    <FilePdf size={19} weight="bold" />
                  </span>
                  <div style={{ minWidth: 0, flex: 1 }}>
                    <div style={{ fontSize: 14.5, fontWeight: 700 }}>Share as PDF</div>
                    <div style={{ fontSize: 12, color: 'rgba(245,245,247,0.52)', marginTop: 1 }}>Send as printable document</div>
                  </div>
                </button>
                <button
                  type="button"
                  role="menuitem"
                  onClick={() => void handleShareLink()}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: 12,
                    width: '100%',
                    padding: '12px 12px',
                    borderRadius: 14,
                    border: '1px solid rgba(255,255,255,0.06)',
                    background: '#1B1B21',
                    color: '#F5F5F7',
                    textAlign: 'left',
                    cursor: 'pointer',
                  }}
                >
                  <span style={{ width: 38, height: 38, borderRadius: 11, background: 'rgba(255,255,255,0.08)', color: '#F5F5F7', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                    <LinkSimple size={19} weight="bold" />
                  </span>
                  <div style={{ minWidth: 0, flex: 1 }}>
                    <div style={{ fontSize: 14.5, fontWeight: 700 }}>Share Profile Link</div>
                    <div style={{ fontSize: 12, color: 'rgba(245,245,247,0.52)', marginTop: 1 }}>{shareUrl.replace(/^https?:\/\//, '')}</div>
                  </div>
                </button>
              </>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
