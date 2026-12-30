import { useEffect, useMemo, useState } from 'react';
import { Check, Copy, Download, Share2 } from 'lucide-react';
import { encodeQrMatrix, formatKruzPassId } from '../utils/qrCode';
import { encodeCode128B } from '../utils/code128';
import type { WaitlistInviteSummary, WaitlistPassFinish } from '../services/kruzWebsiteApi';

export type { WaitlistPassFinish };

interface FinishTokens {
  id: WaitlistPassFinish;
  label: string;
  swatch: string;
  lowerBg: string;
  ink: string;
  muted: string;
  divider: string;
  seamDash: string;
  qrColor: string;
  logoFill: string;
  logoEye: string;
  statusBg: string;
  statusInk: string;
}

const FINISHES: Record<WaitlistPassFinish, FinishTokens> = {
  flame: {
    id: 'flame',
    label: 'Flame',
    swatch: '#FF4F04',
    lowerBg: '#FF4F04',
    ink: '#0C0C0E',
    muted: 'rgba(12, 12, 14, 0.66)',
    divider: 'rgba(12, 12, 14, 0.14)',
    seamDash: 'rgba(12, 12, 14, 0.20)',
    qrColor: '#0C0C0E',
    logoFill: '#FF4F04',
    logoEye: '#FFFFFF',
    statusBg: '#0C0C0E',
    statusInk: '#FFFFFF',
  },
  obsidian: {
    id: 'obsidian',
    label: 'Obsidian',
    swatch: '#16161B',
    lowerBg: '#141418',
    ink: '#F5F5F7',
    muted: 'rgba(245, 245, 247, 0.58)',
    divider: 'rgba(255, 255, 255, 0.13)',
    seamDash: 'rgba(255, 255, 255, 0.18)',
    qrColor: '#F5F5F7',
    logoFill: '#141418',
    logoEye: '#FFFFFF',
    statusBg: '#FF4F04',
    statusInk: '#FFFFFF',
  },
  chalk: {
    id: 'chalk',
    label: 'Chalk',
    swatch: '#ECEBE6',
    lowerBg: '#ECEBE6',
    ink: '#0C0C0E',
    muted: 'rgba(12, 12, 14, 0.58)',
    divider: 'rgba(12, 12, 14, 0.13)',
    seamDash: 'rgba(12, 12, 14, 0.18)',
    qrColor: '#0C0C0E',
    logoFill: '#D2D0C7',
    logoEye: '#0C0C0E',
    statusBg: '#0C0C0E',
    statusInk: '#FFFFFF',
  },
};

function formatReservedDate(iso?: string): string {
  if (!iso) return 'Early Access · 2026';
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return 'Early Access · 2026';
  const months = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];
  return `Reserved ${d.getDate()} ${months[d.getMonth()]} ${d.getFullYear()}`;
}

function KruzMarkSvg({
  size,
  fill,
  eyeFill,
}: {
  size: number;
  fill: string;
  eyeFill: string;
}) {
  return (
    <svg
      width={size}
      height={size}
      viewBox="0 0 100 100"
      style={{ display: 'block', flexShrink: 0 }}
      aria-hidden="true"
    >
      <path
        d="M 44.8 18.8 Q 50 10 55.2 18.8 L 89.2 78.6 Q 94.2 87.3 84.2 87.3 L 15.8 87.3 Q 5.8 87.3 10.8 78.6 Z"
        fill={fill}
      />
      <g transform="translate(42.2, 43.2) rotate(23)">
        <rect x="-2.8" y="-6.4" width="5.6" height="12.8" rx="2.8" fill={eyeFill} />
      </g>
      <g transform="translate(57.8, 43.2) rotate(-23)">
        <rect x="-2.8" y="-6.4" width="5.6" height="12.8" rx="2.8" fill={eyeFill} />
      </g>
    </svg>
  );
}

// ── High-DPI Canvas Renderer for PNG Download & Native Share (1-to-1 with v83 Kruz Pass) ──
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

function drawKruzMarkCanvas(
  ctx: CanvasRenderingContext2D,
  left: number,
  top: number,
  size: number,
  fill: string,
  eyeFill: string,
) {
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

interface ExportParams {
  finish: FinishTokens;
  cleanHandle: string;
  reservedLabel: string;
  spotLabel: string;
  spotShort: string;
  statusLabel: string;
  passId: string;
  shareUrl: string;
}

export function renderWaitlistPassCanvas(canvas: HTMLCanvasElement, params: ExportParams) {
  const W = 780;
  const H = 980;
  const scale = 3;
  canvas.width = W * scale;
  canvas.height = H * scale;
  const ctx = canvas.getContext('2d');
  if (!ctx) return;

  ctx.save();
  ctx.imageSmoothingEnabled = true;
  ctx.imageSmoothingQuality = 'high';
  ctx.scale(scale, scale);

  const {
    finish,
    cleanHandle,
    reservedLabel,
    spotLabel,
    spotShort,
    statusLabel,
    passId,
    shareUrl,
  } = params;

  const qr = encodeQrMatrix(shareUrl);
  const barcode = encodeCode128B(passId);

  // 1. Matte Obsidian studio frame
  ctx.fillStyle = '#0B0B0E';
  ctx.fillRect(0, 0, W, H);

  // 2. Top Header Wordmark ("Kruz Pass")
  ctx.save();
  drawKruzMarkCanvas(ctx, W / 2 - 84, 40, 28, '#FF4F04', '#FFFFFF');
  ctx.fillStyle = '#F5F5F7';
  ctx.font = '800 28px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.textBaseline = 'middle';
  ctx.fillText('Kruz Pass', W / 2 - 46, 55);
  ctx.restore();

  // 3. Unified Ticket-Pass Shell
  const cardX = 52;
  const cardW = W - cardX * 2; // 676
  const cardY = 98;
  const upperH = 250;
  const lowerY = cardY + upperH; // 348
  const lowerH = 492;
  const cardH = upperH + lowerH; // 740
  const cardR = 52;

  ctx.save();
  ctx.shadowColor = 'rgba(0,0,0,0.52)';
  ctx.shadowBlur = 44;
  ctx.shadowOffsetY = 18;
  roundRect(ctx, cardX, cardY, cardW, cardH, cardR);
  ctx.fillStyle = finish.lowerBg;
  ctx.fill();
  ctx.restore();

  // Unified silhouette clip
  ctx.save();
  roundRect(ctx, cardX, cardY, cardW, cardH, cardR);
  ctx.clip();

  // Upper alabaster plate + lower finish plate
  ctx.fillStyle = '#F6F6F4';
  ctx.fillRect(cardX, cardY, cardW, upperH);
  ctx.fillStyle = finish.lowerBg;
  ctx.fillRect(cardX, lowerY, cardW, lowerH);

  // Archival dot-grid texture on upper alabaster plate
  ctx.fillStyle = 'rgba(12,12,14,0.055)';
  for (let gx = cardX + 18; gx < cardX + cardW; gx += 22) {
    for (let gy = cardY + 18; gy < cardY + upperH; gy += 22) {
      ctx.beginPath();
      ctx.arc(gx, gy, 1.35, 0, Math.PI * 2);
      ctx.fill();
    }
  }

  // Top-left: Username + Reserved Date (no personal name)
  ctx.fillStyle = '#0C0C0E';
  ctx.font = '800 42px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.textBaseline = 'top';
  ctx.fillText(`@${cleanHandle}`.slice(0, 17), cardX + 40, cardY + 42);

  ctx.fillStyle = '#5E5E66';
  ctx.font = '600 19px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.fillText(reservedLabel, cardX + 40, cardY + 96);

  // Top-right: Clean borderless finish-adaptive Kruz logo mark
  const logoCx = cardX + cardW - 76;
  const logoCy = cardY + 72;
  drawKruzMarkCanvas(ctx, logoCx - 34, logoCy - 34, 68, finish.logoFill, finish.logoEye);

  // Dashed ticket perforation seam
  ctx.save();
  ctx.strokeStyle = finish.seamDash;
  ctx.lineWidth = 2;
  ctx.setLineDash([8, 8]);
  ctx.beginPath();
  ctx.moveTo(cardX + 26, lowerY + 1);
  ctx.lineTo(cardX + cardW - 26, lowerY + 1);
  ctx.stroke();
  ctx.restore();

  // Lower header row: Eyebrow + "Reserve Pass" + Status Pill
  ctx.fillStyle = finish.muted;
  ctx.font = '700 15px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.textBaseline = 'top';
  ctx.fillText('EARLY ACCESS RESERVATION', cardX + 40, lowerY + 114);

  ctx.fillStyle = finish.ink;
  ctx.font = '800 36px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.fillText('Reserve Pass', cardX + 40, lowerY + 135);

  // Right status pill aligned with "Reserve Pass"
  ctx.font = '800 14px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  const statusW = ctx.measureText(statusLabel).width + 30;
  const statusH = 34;
  const statusX = cardX + cardW - 40 - statusW;
  const statusY = lowerY + 138;
  roundRect(ctx, statusX, statusY, statusW, statusH, 17);
  ctx.fillStyle = finish.statusBg;
  ctx.fill();
  ctx.fillStyle = finish.statusInk;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillText(statusLabel, statusX + statusW / 2, statusY + statusH / 2 + 0.5);
  ctx.textAlign = 'left';
  ctx.textBaseline = 'top';

  // Scannable QR Code framed by architectural corner brackets
  const qrBox = 212;
  const qrPad = 14;
  const qrX = cardX + 40;
  const qrY = lowerY + 194;
  const bLen = 18;
  ctx.strokeStyle = finish.muted;
  ctx.lineWidth = 3;
  ctx.beginPath();
  ctx.moveTo(qrX, qrY + bLen); ctx.lineTo(qrX, qrY); ctx.lineTo(qrX + bLen, qrY);
  ctx.moveTo(qrX + qrBox - bLen, qrY); ctx.lineTo(qrX + qrBox, qrY); ctx.lineTo(qrX + qrBox, qrY + bLen);
  ctx.moveTo(qrX, qrY + qrBox - bLen); ctx.lineTo(qrX, qrY + qrBox); ctx.lineTo(qrX + bLen, qrY + qrBox);
  ctx.moveTo(qrX + qrBox - bLen, qrY + qrBox); ctx.lineTo(qrX + qrBox, qrY + qrBox); ctx.lineTo(qrX + qrBox, qrY + qrBox - bLen);
  ctx.stroke();

  const qrInner = qrBox - qrPad * 2;
  const mod = qrInner / qr.size;
  ctx.fillStyle = finish.qrColor;
  for (let r = 0; r < qr.size; r += 1) {
    for (let c = 0; c < qr.size; c += 1) {
      if (qr.modules[r][c]) {
        ctx.fillRect(qrX + qrPad + c * mod, qrY + qrPad + r * mod, mod + 0.45, mod + 0.45);
      }
    }
  }

  // 3-Row Spec Stack with hairline dividers
  const specX = qrX + qrBox + 34;
  const specRight = cardX + cardW - 40;
  const specs: Array<[string, string]> = [
    ['USERNAME', `@${cleanHandle}`],
    ['WAITLIST SPOT', spotLabel],
    ['INVITE CODE', passId],
  ];
  specs.forEach(([lbl, val], idx) => {
    const sy = qrY + 6 + idx * 70;
    ctx.fillStyle = finish.muted;
    ctx.font = '700 14.5px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
    ctx.fillText(lbl, specX, sy);
    ctx.fillStyle = finish.ink;
    ctx.font = '800 24px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
    ctx.fillText(val.slice(0, 18), specX, sy + 21);
    if (idx < 2) {
      ctx.strokeStyle = finish.divider;
      ctx.lineWidth = 1.5;
      ctx.beginPath();
      ctx.moveTo(specX, sy + 54);
      ctx.lineTo(specRight, sy + 54);
      ctx.stroke();
    }
  });

  // Grid-Aligned Footer Bar: Stamp + Real Code 128B Barcode
  const stripLineY = lowerY + 428;
  const stripMidY = lowerY + 458;
  ctx.strokeStyle = finish.divider;
  ctx.lineWidth = 1.5;
  ctx.beginPath();
  ctx.moveTo(cardX + 40, stripLineY);
  ctx.lineTo(cardX + cardW - 40, stripLineY);
  ctx.stroke();

  ctx.textBaseline = 'middle';
  ctx.fillStyle = finish.muted;
  ctx.font = '800 13.5px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.fillText('K R U Z   P A S S   ·   E S T .   2 0 2 6', cardX + 40, stripMidY + 0.5);

  const barAreaW = 224;
  const barH = 24;
  const barStartX = cardX + cardW - 40 - barAreaW;
  const barY = stripMidY - barH / 2;
  const modW = barAreaW / barcode.totalModules;
  ctx.fillStyle = finish.qrColor;
  for (const b of barcode.bars) {
    ctx.fillRect(barStartX + b.x * modW, barY, b.w * modW, barH);
  }

  ctx.restore(); // End card silhouette clip

  // Semicircular ticket-pass punch notches (r=13)
  ctx.fillStyle = '#0B0B0E';
  ctx.beginPath(); ctx.arc(cardX, lowerY, 13, 0, Math.PI * 2); ctx.fill();
  ctx.beginPath(); ctx.arc(cardX + cardW, lowerY, 13, 0, Math.PI * 2); ctx.fill();

  // Elevated Centered Kruz Brand Medallion overlapping the seam
  const avSize = 172;
  const avX = W / 2 - avSize / 2;
  const avY = lowerY - avSize * 0.52;

  ctx.save();
  ctx.shadowColor = 'rgba(12,12,14,0.28)';
  ctx.shadowBlur = 28;
  ctx.shadowOffsetY = 12;
  ctx.beginPath();
  ctx.arc(avX + avSize / 2, avY + avSize / 2, avSize / 2 + 7, 0, Math.PI * 2);
  ctx.fillStyle = '#F6F6F4';
  ctx.fill();
  ctx.restore();

  ctx.save();
  ctx.beginPath();
  ctx.arc(avX + avSize / 2, avY + avSize / 2, avSize / 2, 0, Math.PI * 2);
  ctx.fillStyle = '#141418';
  ctx.fill();
  drawKruzMarkCanvas(ctx, avX + avSize / 2 - 42, avY + avSize / 2 - 42, 84, '#FF4F04', '#FFFFFF');
  ctx.restore();

  // Unified Spot Pill inside the upper alabaster plate
  ctx.font = '800 18px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  const countW = ctx.measureText(spotShort).width;
  const pillH = 40;
  const discD = 28;
  const pillW = 6 + discD + 9 + countW + 14;
  const pillRight = cardX + cardW - 40;
  const pillLeft = pillRight - pillW;
  const pillY = lowerY - 62;

  roundRect(ctx, pillLeft, pillY, pillW, pillH, pillH / 2);
  ctx.fillStyle = '#FFFFFF';
  ctx.fill();
  ctx.strokeStyle = 'rgba(12,12,14,0.10)';
  ctx.lineWidth = 1.5;
  ctx.stroke();

  const discCx = pillLeft + 6 + discD / 2;
  const discCy = pillY + pillH / 2;
  ctx.fillStyle = '#0C0C0E';
  ctx.beginPath(); ctx.arc(discCx, discCy, discD / 2, 0, Math.PI * 2); ctx.fill();
  drawKruzMarkCanvas(ctx, discCx - 7, discCy - 7, 14, '#FF4F04', '#FFFFFF');

  ctx.fillStyle = '#0C0C0E';
  ctx.textBaseline = 'middle';
  ctx.textAlign = 'left';
  ctx.fillText(spotShort, pillLeft + 6 + discD + 9, discCy + 0.5);

  // Subtle footer instruction + domain
  ctx.fillStyle = 'rgba(245,245,247,0.62)';
  ctx.font = '500 18px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.textAlign = 'center';
  ctx.fillText('Sign up in Kruz with your reserved email & phone to unlock your handle.', W / 2, cardY + cardH + 48);

  ctx.fillStyle = 'rgba(245,245,247,0.38)';
  ctx.font = '700 18px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.fillText('kruzsocial.xyz', W / 2, H - 36);

  ctx.restore();
}

export interface WaitlistPassCardProps {
  handle: string;
  position?: number;
  status?: string;
  referralCode?: string;
  createdAt?: string;
  initialFinish?: WaitlistPassFinish;
  inviteSummary?: WaitlistInviteSummary | null;
  onFinishChange?: (finish: WaitlistPassFinish) => void | Promise<void>;
  copied: boolean;
  onCopy: (code: string) => void;
  onReset: () => void;
  resetLabel: string;
}

export function WaitlistPassCard({
  handle,
  position,
  status,
  referralCode,
  createdAt,
  initialFinish = 'flame',
  inviteSummary,
  onFinishChange,
  copied,
  onCopy,
  onReset,
  resetLabel,
}: WaitlistPassCardProps) {
  const normalizedInitial: WaitlistPassFinish =
    initialFinish === 'obsidian' || initialFinish === 'chalk' ? initialFinish : 'flame';
  const [finishId, setFinishId] = useState<WaitlistPassFinish>(normalizedInitial);
  const [saving, setSaving] = useState(false);
  const [sharing, setSharing] = useState(false);
  const [savedFeedback, setSavedFeedback] = useState(false);

  useEffect(() => {
    setFinishId(normalizedInitial);
  }, [normalizedInitial]);

  const handleSelectFinish = (next: WaitlistPassFinish) => {
    setFinishId(next);
    void onFinishChange?.(next);
  };

  const finish = FINISHES[finishId];
  const cleanHandle = (handle || 'kruz').replace(/^@+/, '').trim().toLowerCase();
  const passId = (referralCode || '').trim().toUpperCase() || formatKruzPassId(cleanHandle);
  const spotShort = position ? `#${String(position).padStart(3, '0')}` : 'EARLY';
  const spotLabel = position ? `Spot #${String(position).padStart(3, '0')}` : 'Early Access';
  const statusLabel = (status || 'RESERVED').toUpperCase();
  const reservedLabel = formatReservedDate(createdAt);

  const origin = typeof window !== 'undefined' ? window.location.origin : 'https://kruzsocial.xyz';
  const shareUrl = useMemo(
    () => `${origin}/?ref=${encodeURIComponent(passId)}#waitlist`,
    [origin, passId],
  );
  const qr = useMemo(() => encodeQrMatrix(shareUrl), [shareUrl]);
  const barcode = useMemo(() => encodeCode128B(passId), [passId]);

  const buildPngBlob = async (): Promise<Blob | null> => {
    if (typeof document === 'undefined') return null;
    if (document.fonts && document.fonts.ready) {
      await document.fonts.ready;
    }
    const canvas = document.createElement('canvas');
    renderWaitlistPassCanvas(canvas, {
      finish,
      cleanHandle,
      reservedLabel,
      spotLabel,
      spotShort,
      statusLabel,
      passId,
      shareUrl,
    });
    return new Promise((resolve) => {
      canvas.toBlob((blob) => resolve(blob), 'image/png', 1);
    });
  };

  const handleDownloadPng = async () => {
    if (saving) return;
    setSaving(true);
    try {
      const blob = await buildPngBlob();
      if (!blob) return;
      const url = URL.createObjectURL(blob);
      const a = document.createElement('a');
      a.href = url;
      a.download = `kruz-pass-${cleanHandle}.png`;
      document.body.appendChild(a);
      a.click();
      a.remove();
      window.setTimeout(() => URL.revokeObjectURL(url), 1500);
      setSavedFeedback(true);
      window.setTimeout(() => setSavedFeedback(false), 2200);
    } finally {
      setSaving(false);
    }
  };

  const handleShareCard = async () => {
    if (sharing) return;
    setSharing(true);
    try {
      const shareText = `I just reserved @${cleanHandle} on Kruz. Lock yours before launch: ${shareUrl}`;
      if (typeof navigator !== 'undefined' && typeof navigator.share === 'function') {
        const blob = await buildPngBlob();
        if (blob && typeof File !== 'undefined') {
          const file = new File([blob], `kruz-pass-${cleanHandle}.png`, { type: 'image/png' });
          if (typeof navigator.canShare === 'function' && navigator.canShare({ files: [file] })) {
            await navigator.share({
              title: `Kruz Reserve Pass — @${cleanHandle}`,
              text: shareText,
              files: [file],
            });
            return;
          }
        }
        await navigator.share({
          title: `Kruz Reserve Pass — @${cleanHandle}`,
          text: shareText,
          url: shareUrl,
        });
        return;
      }
      onCopy(passId);
    } catch {
      // User dismissed native share sheet
    } finally {
      setSharing(false);
    }
  };

  return (
    <div className="w-full max-w-[540px] mx-auto lg:mx-0 animate-yubo-fade-slide">
      {/* ── Architectural v83 Ticket-Pass Shell ── */}
      <div className="relative rounded-[34px] sm:rounded-[40px] overflow-hidden shadow-[0_24px_60px_rgba(12,12,14,0.16)] border border-[#0C0C0E]/10 select-none">
        {/* Upper Alabaster Plate (#F6F6F4 + subtle archival dot grid) */}
        <div
          className="relative px-6 sm:px-8 pt-6 sm:pt-7 pb-14 sm:pb-16"
          style={{
            backgroundColor: '#F6F6F4',
            backgroundImage: 'radial-gradient(rgba(12,12,14,0.065) 1.15px, transparent 1.15px)',
            backgroundSize: '18px 18px',
          }}
        >
          <div className="flex items-start justify-between gap-4">
            <div className="min-w-0">
              <div className="text-[24px] sm:text-[30px] font-extrabold tracking-[-0.03em] text-[#0C0C0E] leading-[1.08] truncate">
                @{cleanHandle}
              </div>
              <div className="mt-1.5 text-[13.5px] sm:text-[14.5px] font-semibold text-[#5E5E66]">
                {reservedLabel}
              </div>
            </div>

            {/* Clean borderless finish-adaptive Kruz mark */}
            <div className="flex items-center shrink-0 pt-0.5">
              <KruzMarkSvg size={48} fill={finish.logoFill} eyeFill={finish.logoEye} />
            </div>
          </div>

          {/* Unified Spot Pill sitting right above the perforation seam */}
          <div className="mt-5 flex justify-end">
            <div className="inline-flex items-center gap-2 h-8 pl-1.5 pr-3 rounded-full bg-white border border-[#0C0C0E]/10 shadow-xs">
              <span className="w-5 h-5 rounded-full bg-[#0C0C0E] inline-flex items-center justify-center">
                <KruzMarkSvg size={11} fill="#FF4F04" eyeFill="#FFFFFF" />
              </span>
              <span className="text-[12.5px] font-extrabold tracking-tight text-[#0C0C0E] tabular-nums">
                {spotShort}
              </span>
            </div>
          </div>
        </div>

        {/* Dashed Perforation Seam + Elevated Monogram Medallion + Punch Notches */}
        <div className="relative h-0 z-10">
          <div
            className="mx-5 border-t-[1.5px] border-dashed"
            style={{ borderColor: finish.seamDash }}
          />
          {/* Left & right semicircular punch notches */}
          <div className="w-5 h-5 rounded-full bg-white absolute -left-2.5 -top-2.5 shadow-inner" />
          <div className="w-5 h-5 rounded-full bg-white absolute -right-2.5 -top-2.5 shadow-inner" />

          {/* Elevated Centered Kruz Brand Medallion */}
          <div className="absolute left-1/2 -translate-x-1/2 -top-[58px] sm:-top-[64px]">
            <div className="w-[108px] h-[108px] sm:w-[122px] sm:h-[122px] rounded-full bg-[#F6F6F4] p-[5px] shadow-[0_12px_28px_rgba(12,12,14,0.24)]">
              <div className="w-full h-full rounded-full bg-[#141418] flex items-center justify-center">
                <KruzMarkSvg size={54} fill="#FF4F04" eyeFill="#FFFFFF" />
              </div>
            </div>
          </div>
        </div>

        {/* Lower Finish Plate (Flame / Obsidian / Chalk) */}
        <div
          className="px-6 sm:px-8 pt-16 sm:pt-[76px] pb-6 sm:pb-7 transition-colors duration-200"
          style={{ backgroundColor: finish.lowerBg, color: finish.ink }}
        >
          {/* Header row: Eyebrow + Reserve Pass + Status Pill */}
          <div className="flex items-end justify-between gap-3">
            <div>
              <div
                className="text-[10.5px] sm:text-[11px] font-bold tracking-[0.12em] uppercase"
                style={{ color: finish.muted }}
              >
                EARLY ACCESS RESERVATION
              </div>
              <div className="mt-0.5 text-[24px] sm:text-[28px] font-extrabold tracking-[-0.03em] leading-[1.1]">
                Reserve Pass
              </div>
            </div>
            <span
              className="px-3 py-1 rounded-full text-[10.5px] font-extrabold tracking-[0.09em] uppercase shrink-0"
              style={{ backgroundColor: finish.statusBg, color: finish.statusInk }}
            >
              {statusLabel}
            </span>
          </div>

          {/* QR Code (architectural corner brackets) + 3-Row Spec Stack */}
          <div className="mt-5 grid grid-cols-[126px_1fr] sm:grid-cols-[148px_1fr] gap-5 sm:gap-6 items-center">
            {/* Scannable QR Code SVG */}
            <div className="relative p-2.5 aspect-square">
              {/* 4 Architectural Corner Brackets */}
              <span className="absolute top-0 left-0 w-3.5 h-3.5 border-t-2 border-l-2" style={{ borderColor: finish.muted }} />
              <span className="absolute top-0 right-0 w-3.5 h-3.5 border-t-2 border-r-2" style={{ borderColor: finish.muted }} />
              <span className="absolute bottom-0 left-0 w-3.5 h-3.5 border-b-2 border-l-2" style={{ borderColor: finish.muted }} />
              <span className="absolute bottom-0 right-0 w-3.5 h-3.5 border-b-2 border-r-2" style={{ borderColor: finish.muted }} />

              <svg
                viewBox={`0 0 ${qr.size} ${qr.size}`}
                className="w-full h-full block"
                shapeRendering="crispEdges"
                aria-label={`QR code for @${cleanHandle}`}
              >
                {qr.modules.map((row, r) =>
                  row.map((dark, c) =>
                    dark ? (
                      <rect key={`${r}-${c}`} x={c} y={r} width={1.03} height={1.03} fill={finish.qrColor} />
                    ) : null,
                  ),
                )}
              </svg>
            </div>

            {/* 3-Row Spec Stack */}
            <div className="min-w-0">
              <div className="pb-2.5 border-b" style={{ borderColor: finish.divider }}>
                <div className="text-[10px] font-bold tracking-[0.11em] uppercase" style={{ color: finish.muted }}>
                  USERNAME
                </div>
                <div className="mt-0.5 text-[16px] sm:text-[18px] font-extrabold tracking-[-0.02em] truncate">
                  @{cleanHandle}
                </div>
              </div>

              <div className="py-2.5 border-b" style={{ borderColor: finish.divider }}>
                <div className="text-[10px] font-bold tracking-[0.11em] uppercase" style={{ color: finish.muted }}>
                  WAITLIST SPOT
                </div>
                <div className="mt-0.5 text-[16px] sm:text-[18px] font-extrabold tracking-[-0.02em] truncate tabular-nums">
                  {spotLabel}
                </div>
              </div>

              <div className="pt-2.5">
                <div className="text-[10px] font-bold tracking-[0.11em] uppercase" style={{ color: finish.muted }}>
                  INVITE CODE
                </div>
                <div className="mt-0.5 font-mono text-[15px] sm:text-[16.5px] font-bold tracking-[0.04em] truncate">
                  {passId}
                </div>
              </div>
            </div>
          </div>

          {/* Grid-Aligned Footer Bar: Stamp + Real ISO/IEC 15417 Code 128B Barcode */}
          <div
            className="mt-6 pt-4 border-t flex items-center justify-between gap-3"
            style={{ borderColor: finish.divider }}
          >
            <span
              className="text-[9.5px] sm:text-[10px] font-extrabold tracking-[0.22em] uppercase truncate"
              style={{ color: finish.muted }}
            >
              KRUZ PASS · EST. 2026
            </span>
            <svg
              viewBox={`0 0 ${barcode.totalModules} 24`}
              preserveAspectRatio="none"
              className="h-5 w-[132px] sm:w-[156px] shrink-0 block"
              shapeRendering="crispEdges"
              aria-label={`Code 128B barcode for ${passId}`}
            >
              {barcode.bars.map((b, i) => (
                <rect key={i} x={b.x} y={0} width={b.w} height={24} fill={finish.qrColor} />
              ))}
            </svg>
          </div>
        </div>
      </div>

      {/* ── Finish Switcher + Save / Share / Copy Controls ── */}
      <div className="mt-5 flex flex-col gap-3.5">
        <div className="flex flex-wrap items-center justify-between gap-3">
          {/* 3 Finish Swatches matching Kruz Pass v83 */}
          <div className="inline-flex items-center gap-2 bg-[#F4F4F5] p-1.5 rounded-full">
            {(['flame', 'obsidian', 'chalk'] as WaitlistPassFinish[]).map((id) => {
              const token = FINISHES[id];
              const active = finishId === id;
              return (
                <button
                  key={id}
                  type="button"
                  onClick={() => handleSelectFinish(id)}
                  className={`h-8 pl-2 pr-3 rounded-full inline-flex items-center gap-1.5 text-[12.5px] font-bold transition-all cursor-pointer ${
                    active
                      ? 'bg-white text-[#0C0C0E] shadow-xs'
                      : 'text-[#0C0C0E]/60 hover:text-[#0C0C0E]'
                  }`}
                >
                  <span
                    className="w-3.5 h-3.5 rounded-full border border-[#0C0C0E]/15 shrink-0"
                    style={{ backgroundColor: token.swatch }}
                  />
                  <span>{token.label}</span>
                </button>
              );
            })}
          </div>

          <button
            type="button"
            onClick={onReset}
            className="text-[13px] font-bold text-[#0C0C0E]/70 hover:text-[#0C0C0E] underline underline-offset-4 transition-colors cursor-pointer"
          >
            {resetLabel}
          </button>
        </div>

        {/* Primary Card Actions */}
        <div className="flex flex-wrap items-center gap-2.5">
          <button
            type="button"
            onClick={() => void handleDownloadPng()}
            disabled={saving}
            className="yubo-btn-violet h-11 px-5 text-[13.5px] font-bold inline-flex items-center gap-2 cursor-pointer disabled:opacity-60"
          >
            {savedFeedback ? <Check className="w-4 h-4" /> : <Download className="w-4 h-4" />}
            <span>{savedFeedback ? 'Card saved' : saving ? 'Rendering...' : 'Save card (PNG)'}</span>
          </button>

          <button
            type="button"
            onClick={() => void handleShareCard()}
            disabled={sharing}
            className="h-11 px-4 rounded-full bg-[#F4F4F5] hover:bg-[#E7E7EA] text-[#0C0C0E] text-[13.5px] font-bold inline-flex items-center gap-2 transition-colors cursor-pointer disabled:opacity-60"
          >
            <Share2 className="w-4 h-4" />
            <span>Share</span>
          </button>

          <button
            type="button"
            onClick={() => onCopy(passId)}
            className="h-11 px-4 rounded-full bg-[#F4F4F5] hover:bg-[#E7E7EA] text-[#0C0C0E] text-[13.5px] font-bold inline-flex items-center gap-2 transition-colors cursor-pointer"
          >
            {copied ? <Check className="w-4 h-4 text-[#15803D]" /> : <Copy className="w-4 h-4" />}
            <span>{copied ? 'Link copied' : 'Copy invite link'}</span>
          </button>
        </div>

        {/* Clean Invite Progress Strip (unlimited invites · 1 mo free Premium at 10 signups at launch) */}
        {(() => {
          const goal = inviteSummary?.premium_goal ?? 10;
          const reserved = inviteSummary?.invites_reserved ?? 0;
          const joined = inviteSummary?.invites_joined ?? 0;
          const total = Math.max(joined, reserved);
          const remaining = Math.max(0, goal - joined);
          const unlockedPremium = Boolean(inviteSummary?.free_premium_unlocked);
          const pct = Math.min(100, (Math.min(goal, total) / goal) * 100);
          return (
            <div className="mt-1 rounded-[22px] bg-[#F4F4F5] p-4 sm:p-5 space-y-2.5">
              <div className="flex items-center justify-between gap-3">
                <div className="text-[13.5px] font-extrabold text-[#0C0C0E] tracking-[-0.015em]">
                  Invite friends for 1 mo free Premium
                </div>
                <span className="text-[12.5px] font-extrabold text-[#0C0C0E] tabular-nums">
                  {total > goal ? `${total} invited` : `${total} / ${goal}`}
                </span>
              </div>

              <div className="h-2 rounded-full bg-[#0C0C0E]/10 overflow-hidden">
                <div
                  className="h-full rounded-full bg-[#FF4F04] transition-all duration-300"
                  style={{ width: `${pct}%` }}
                />
              </div>

              <div className="flex flex-wrap items-center justify-between gap-2 text-[12px] font-semibold text-[#0C0C0E]/65">
                <span>
                  {unlockedPremium
                    ? '1 mo free Kruz Premium unlocked'
                    : reserved > 0 && joined === 0
                      ? `${reserved} invited · unlocks when 10 join at launch`
                      : joined > 0
                        ? `${joined} joined · ${remaining} more for 1 mo free Premium`
                        : 'Invite as many friends as you want · 10 signups unlock 1 mo free'}
                </span>
                <span className="font-mono font-bold text-[#0C0C0E]">{passId}</span>
              </div>
            </div>
          );
        })()}

        <p className="text-[12.5px] font-medium text-[#0C0C0E]/55 leading-[1.45]">
          Sign up in the Kruz app with this same email and phone number at launch to claim{' '}
          <span className="font-bold text-[#0C0C0E]">@{cleanHandle}</span>. You can invite as many friends as you want — once 10 create their accounts at public launch, you get 1 month of Kruz Premium free.
        </p>
      </div>
    </div>
  );
}
