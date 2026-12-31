import { useEffect, useMemo, useRef, useState } from 'react';
import {
  Check,
  DownloadSimple,
  Export,
  FilePdf,
  Image as ImageIcon,
  LinkSimple,
  Pause,
  Play,
  VideoCamera,
  X,
} from '@phosphor-icons/react';
import type { UserProfile } from '../types';
import { encodeQrMatrix, formatKruzPassId } from '../utils/qrCode';
import { encodeCode128B } from '../utils/code128';
import { canvasToPdfBlob } from '../utils/pdfExport';
import { formatProfileDayMonthYear } from '../services/kruzApi';
import { nativeShareUrl, profileShareUrl } from '../services/shareLinks';
import { AffiliateBadge, VerifiedSeal } from './Icons';

export type KruzPassFinish = 'flame' | 'obsidian' | 'chalk';

const STAGE_W = 780;
const STAGE_H = 1068;
const PNG_EXPORT_W = 2340;
const PNG_EXPORT_H = 3204;
const VIDEO_EXPORT_W = 1088;
const VIDEO_EXPORT_H = 1488;
const LOOP_MS = 5000;
const VIDEO_FPS = 30;
const VIDEO_BITRATE = 10_000_000;

const EXES_SEAL_PATH =
  'M20.396 11c-.018-.646-.215-1.275-.57-1.816-.354-.54-.852-.972-1.438-1.246.223-.607.27-1.264.14-1.897-.131-.634-.437-1.218-.882-1.687-.47-.445-1.053-.75-1.687-.882-.633-.13-1.29-.083-1.897.14-.273-.587-.704-1.086-1.245-1.44S11.647 1.62 11 1.604c-.646.017-1.273.213-1.813.568s-.969.854-1.24 1.44c-.608-.223-1.267-.272-1.902-.14-.635.13-1.22.436-1.69.882-.445.47-.749 1.055-.878 1.688-.13.633-.08 1.29.144 1.896-.587.274-1.087.705-1.443 1.245-.356.54-.555 1.17-.574 1.817.02.647.218 1.276.574 1.817.356.54.856.972 1.443 1.245-.224.606-.274 1.263-.144 1.896.13.634.433 1.218.877 1.688.47.443 1.054.747 1.687.878.633.132 1.29.084 1.897-.136.274.586.705 1.084 1.246 1.439.54.354 1.17.551 1.816.569.647-.016 1.276-.213 1.817-.567s.972-.854 1.245-1.44c.604.239 1.266.296 1.903.164.636-.132 1.22-.447 1.68-.907.46-.46.776-1.044.908-1.681s.075-1.299-.165-1.903c.586-.274 1.084-.705 1.439-1.246.354-.54.551-1.17.569-1.816z';
const EXES_CHECK_PATH = 'M9.662 14.85l-3.429-3.428 1.293-1.302 2.072 2.072 4.4-4.794 1.347 1.246z';
const GLINT_PATH = 'M6.2 3.8 L6.8 5.4 L8.4 6.0 L6.8 6.6 L6.2 8.2 L5.6 6.6 L4.0 6.0 L5.6 5.4 Z';

interface FinishTokens {
  id: KruzPassFinish;
  label: string;
  swatch: string;
  lowerBg: string;
  ink: string;
  muted: string;
  outline: string;
  divider: string;
  seamDash: string;
  primaryBtnBg: string;
  primaryBtnInk: string;
  qrColor: string;
  logoFill: string;
  logoEye: string;
  specularPeak: number;
}

const FINISHES: Record<KruzPassFinish, FinishTokens> = {
  flame: {
    id: 'flame',
    label: 'Flame',
    swatch: '#FF4F04',
    lowerBg: '#FF4F04',
    ink: '#0C0C0E',
    muted: 'rgba(12, 12, 14, 0.66)',
    outline: 'rgba(12, 12, 14, 0.22)',
    divider: 'rgba(12, 12, 14, 0.13)',
    seamDash: 'rgba(12, 12, 14, 0.18)',
    primaryBtnBg: '#0C0C0E',
    primaryBtnInk: '#FFFFFF',
    qrColor: '#0C0C0E',
    logoFill: '#FF4F04',
    logoEye: '#FFFFFF',
    specularPeak: 0.16,
  },
  obsidian: {
    id: 'obsidian',
    label: 'Obsidian',
    swatch: '#1A1A20',
    lowerBg: '#141418',
    ink: '#F5F5F7',
    muted: 'rgba(245, 245, 247, 0.58)',
    outline: 'rgba(255, 255, 255, 0.20)',
    divider: 'rgba(255, 255, 255, 0.12)',
    seamDash: 'rgba(255, 255, 255, 0.16)',
    primaryBtnBg: '#FF4F04',
    primaryBtnInk: '#FFFFFF',
    qrColor: '#F5F5F7',
    logoFill: '#141418',
    logoEye: '#FFFFFF',
    specularPeak: 0.08,
  },
  chalk: {
    id: 'chalk',
    label: 'Chalk',
    swatch: '#ECEBE6',
    lowerBg: '#ECEBE6',
    ink: '#0C0C0E',
    muted: 'rgba(12, 12, 14, 0.58)',
    outline: 'rgba(12, 12, 14, 0.20)',
    divider: 'rgba(12, 12, 14, 0.12)',
    seamDash: 'rgba(12, 12, 14, 0.16)',
    primaryBtnBg: '#0C0C0E',
    primaryBtnInk: '#FFFFFF',
    qrColor: '#0C0C0E',
    logoFill: '#D2D0C7',
    logoEye: '#0C0C0E',
    specularPeak: 0.34,
  },
};

function compactCount(n: number): string {
  const safe = Math.max(0, Math.floor(Number.isFinite(n) ? n : 0));
  if (safe >= 1_000_000) return `${(safe / 1_000_000).toFixed(safe >= 10_000_000 ? 0 : 1).replace(/\.0$/, '')}M`;
  if (safe >= 1_000) return `${(safe / 1_000).toFixed(safe >= 10_000 ? 0 : 1).replace(/\.0$/, '')}K`;
  return String(safe);
}

function affiliateMonogram(orgName: string): string {
  return (
    orgName
      .trim()
      .split(/\s+/)
      .map((w) => w[0] || '')
      .join('')
      .slice(0, 2)
      .toUpperCase() || 'KZ'
  );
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

function drawVerifiedSealCanvas(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  size: number,
  variant: 'org' | 'gov' | 'premium',
  phase: number,
  animated: boolean,
  sealPath: Path2D,
  checkPath: Path2D,
  glintPath: Path2D,
) {
  const s = size / 22;
  ctx.save();
  ctx.translate(x, y);
  ctx.scale(s, s);

  if (variant === 'org') {
    const g = ctx.createLinearGradient(2.5, 2, 19.5, 20);
    g.addColorStop(0, '#FFD1B3');
    g.addColorStop(0.30, '#FF7A45');
    g.addColorStop(0.68, '#FF4F04');
    g.addColorStop(1, '#C93300');
    ctx.fillStyle = g;
    ctx.fill(sealPath);

    ctx.save();
    ctx.clip(sealPath);
    const sg = ctx.createLinearGradient(4, 1.5, 17, 16);
    sg.addColorStop(0, 'rgba(255,255,255,0.62)');
    sg.addColorStop(0.4, 'rgba(255,225,206,0.18)');
    sg.addColorStop(0.68, 'rgba(255,255,255,0)');
    sg.addColorStop(1, 'rgba(255,199,166,0.28)');
    ctx.fillStyle = sg;
    ctx.beginPath();
    ctx.moveTo(0, 0); ctx.lineTo(13, 0); ctx.lineTo(3, 15); ctx.lineTo(0, 15);
    ctx.closePath();
    ctx.fill();

    ctx.fillStyle = 'rgba(255,255,255,0.22)';
    ctx.beginPath();
    ctx.moveTo(15, 0); ctx.lineTo(20, 0); ctx.lineTo(8, 22); ctx.lineTo(3, 22);
    ctx.closePath();
    ctx.fill();

    const cycle = animated ? ((phase * 5) / 1.9) % 1 : 0.48;
    const shift = cycle * 38;
    ctx.save();
    ctx.translate(shift, 0);
    const fg = ctx.createLinearGradient(-17, 0, -1, 7);
    fg.addColorStop(0, 'rgba(255,255,255,0)');
    fg.addColorStop(0.38, 'rgba(255,255,255,0.28)');
    fg.addColorStop(0.50, 'rgba(255,255,255,0.96)');
    fg.addColorStop(0.62, 'rgba(255,225,206,0.38)');
    fg.addColorStop(1, 'rgba(255,255,255,0)');
    ctx.fillStyle = fg;
    ctx.beginPath();
    ctx.moveTo(-8, 0); ctx.lineTo(-1, 0); ctx.lineTo(-10, 22); ctx.lineTo(-17, 22);
    ctx.closePath();
    ctx.fill();
    ctx.restore();

    const glintAlpha = animated
      ? (cycle < 0.5 ? 0.18 + cycle * 2 * 0.82 : 1 - (cycle - 0.5) * 2 * 0.82)
      : 0.92;
    ctx.fillStyle = `rgba(255,255,255,${glintAlpha.toFixed(3)})`;
    ctx.fill(glintPath);
    ctx.restore();
  } else if (variant === 'gov') {
    const g = ctx.createLinearGradient(0, 0, 22, 22);
    g.addColorStop(0, '#E89A72');
    g.addColorStop(0.48, '#9E8278');
    g.addColorStop(1, '#6B7280');
    ctx.fillStyle = g;
    ctx.fill(sealPath);
    ctx.save();
    ctx.clip(sealPath);
    ctx.fillStyle = 'rgba(255,255,255,0.14)';
    ctx.beginPath();
    ctx.moveTo(0, 0); ctx.lineTo(12, 0); ctx.lineTo(2, 16); ctx.lineTo(0, 16);
    ctx.closePath();
    ctx.fill();
    ctx.restore();
  } else {
    ctx.fillStyle = '#FF4F04';
    ctx.fill(sealPath);
  }

  ctx.fillStyle = '#FFFFFF';
  ctx.fill(checkPath);
  ctx.restore();
}

function drawAffiliateBadgeCanvas(
  ctx: CanvasRenderingContext2D,
  x: number,
  y: number,
  size: number,
  orgName: string,
  img: HTMLImageElement | null,
) {
  const r = Math.max(4, Math.round(size * 0.24));
  ctx.save();
  roundRect(ctx, x, y, size, size, r);
  ctx.clip();
  if (img) {
    ctx.imageSmoothingEnabled = true;
    ctx.imageSmoothingQuality = 'high';
    const sc = Math.max(size / img.width, size / img.height);
    const dw = img.width * sc;
    const dh = img.height * sc;
    ctx.drawImage(img, x + (size - dw) / 2, y + (size - dh) / 2, dw, dh);
  } else {
    ctx.fillStyle = '#22252E';
    ctx.fillRect(x, y, size, size);
    ctx.fillStyle = '#F4F5F7';
    ctx.font = `800 ${Math.round(size * 0.44)}px Inter, -apple-system, BlinkMacSystemFont, sans-serif`;
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText(affiliateMonogram(orgName), x + size / 2, y + size / 2 + size * 0.03);
    ctx.textAlign = 'left';
  }
  ctx.restore();

  ctx.save();
  roundRect(ctx, x, y, size, size, r);
  ctx.strokeStyle = 'rgba(12,12,14,0.20)';
  ctx.lineWidth = Math.max(1, size * 0.04);
  ctx.stroke();
  ctx.restore();
}

function drawCode128BarcodeCanvas(
  ctx: CanvasRenderingContext2D,
  text: string,
  rightEdgeX: number,
  centerY: number,
  color: string,
) {
  const encoded = encodeCode128B(text);
  const barAreaW = 226;
  const barH = 24;
  const startX = rightEdgeX - barAreaW;
  const barY = centerY - barH / 2;
  const modW = barAreaW / encoded.totalModules;

  ctx.save();
  ctx.fillStyle = color;
  for (const b of encoded.bars) {
    ctx.fillRect(startX + b.x * modW, barY, b.w * modW, barH);
  }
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

interface PassStageTheme {
  isLight: boolean;
  backdrop: string;
  headerInk: string;
  snapLabel: string;
  tilePrimaryBg: string;
  tileSecondaryBg: string;
  tileBorder: string;
  tileValue: string;
  tileLabel: string;
  footerUrl: string;
  cardShadow: string;
  cardBorder: string;
}

function readPassStageTheme(): PassStageTheme {
  const mode =
    typeof document !== 'undefined'
      ? document.documentElement.getAttribute('data-theme') || 'dark'
      : 'dark';
  const isLight = mode === 'light';
  const isOled = mode === 'oled';
  const fallbackBackdrop = isLight ? '#F5F5F7' : isOled ? '#12151C' : '#0C0C0E';
  const fallbackSubtle = isLight ? '#FFFFFF' : isOled ? '#1A1E28' : '#151518';
  const fallbackInput = isLight ? '#ECECEF' : isOled ? '#232836' : '#1E1E23';
  const fallbackInk = isLight ? '#111114' : '#F4F4F6';
  const fallbackSecondary = isLight ? '#5C5C66' : isOled ? '#98A0B0' : '#9A9AA3';
  const fallbackMuted = isLight ? '#7C7C86' : isOled ? '#6C7485' : '#6E6E78';
  const fallbackBorder = isLight ? 'rgba(15, 20, 25, 0.07)' : 'rgba(255, 255, 255, 0.065)';

  if (typeof window === 'undefined' || typeof document === 'undefined') {
    return {
      isLight,
      backdrop: fallbackBackdrop,
      headerInk: fallbackInk,
      snapLabel: fallbackSecondary,
      tilePrimaryBg: isLight ? fallbackSubtle : fallbackInput,
      tileSecondaryBg: fallbackSubtle,
      tileBorder: fallbackBorder,
      tileValue: fallbackInk,
      tileLabel: fallbackSecondary,
      footerUrl: fallbackMuted,
      cardShadow: isLight ? 'rgba(12,12,14,0.14)' : 'rgba(0,0,0,0.52)',
      cardBorder: isLight ? 'rgba(12,12,14,0.12)' : 'transparent',
    };
  }

  const cs = window.getComputedStyle(document.documentElement);
  const pick = (name: string, fallback: string) => cs.getPropertyValue(name).trim() || fallback;
  const backdrop = pick('--bg-canvas', fallbackBackdrop);
  const subtle = pick('--bg-subtle', fallbackSubtle);
  const input = pick('--bg-input', fallbackInput);
  const ink = pick('--ink-primary', fallbackInk);
  const secondary = pick('--ink-secondary', fallbackSecondary);
  const muted = pick('--ink-muted', fallbackMuted);
  const border = pick('--border-hairline', fallbackBorder);

  return {
    isLight,
    backdrop,
    headerInk: ink,
    snapLabel: secondary,
    tilePrimaryBg: isLight ? subtle : input,
    tileSecondaryBg: subtle,
    tileBorder: border,
    tileValue: ink,
    tileLabel: secondary,
    footerUrl: muted,
    cardShadow: isLight ? 'rgba(12,12,14,0.14)' : 'rgba(0,0,0,0.52)',
    cardBorder: isLight ? 'rgba(12,12,14,0.12)' : 'transparent',
  };
}

interface PassDrawParams {
  profile: UserProfile;
  finish: FinishTokens;
  stageTheme: PassStageTheme;
  shareUrl: string;
  passId: string;
  campusLabel: string;
  joinedLabel: string;
  identityLabel: string;
  isOrg: boolean;
  isGov: boolean;
  isSquareFrame: boolean;
  followersCount: number;
  followingCount: number;
  karmaCount: number;
  achievementsCount: number;
  avatarImg: HTMLImageElement | null;
  affImg: HTMLImageElement | null;
  qr: ReturnType<typeof encodeQrMatrix>;
  sealPath: Path2D;
  checkPath: Path2D;
  glintPath: Path2D;
}

function drawKruzPassFrame(
  ctx: CanvasRenderingContext2D,
  params: PassDrawParams,
  phase: number,
  animated: boolean,
) {
  const {
    profile,
    finish,
    stageTheme,
    shareUrl,
    passId,
    campusLabel,
    joinedLabel,
    identityLabel,
    isOrg,
    isGov,
    isSquareFrame,
    followersCount,
    followingCount,
    karmaCount,
    achievementsCount,
    avatarImg,
    affImg,
    qr,
    sealPath,
    checkPath,
    glintPath,
  } = params;

  const W = STAGE_W;
  const H = STAGE_H;
  const cleanHandle = (profile.handle || 'kruz').trim().replace(/^@+/, '');
  const displayName = (profile.name || cleanHandle || 'Kruz User').trim();
  const affOrg = profile.affiliatedOrg?.trim() || '';
  const hasSeal = Boolean(profile.verified || isOrg || isGov);
  const sealVariant: 'org' | 'gov' | 'premium' = isOrg ? 'org' : isGov ? 'gov' : 'premium';

  // 1. Theme-adaptive stage backdrop
  ctx.imageSmoothingEnabled = true;
  ctx.imageSmoothingQuality = 'high';
  ctx.fillStyle = stageTheme.backdrop;
  ctx.fillRect(0, 0, W, H);

  // 2. Top header wordmark
  ctx.save();
  drawKruzMarkCanvas(ctx, W / 2 - 84, 38, 28, '#FF4F04', '#FFFFFF');
  ctx.fillStyle = stageTheme.headerInk;
  ctx.font = '800 28px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.textBaseline = 'middle';
  ctx.fillText('Kruz Pass', W / 2 - 46, 53);
  ctx.restore();

  // 3. Unified Card Shell geometry
  const cardX = 52;
  const cardW = W - cardX * 2; // 676
  const cardY = 92;
  const upperH = 250;
  const lowerY = cardY + upperH; // 342
  const lowerH = 482;
  const cardH = upperH + lowerH; // 732
  const cardR = 52;

  ctx.save();
  ctx.shadowColor = stageTheme.cardShadow;
  ctx.shadowBlur = stageTheme.isLight ? 30 : 42;
  ctx.shadowOffsetY = stageTheme.isLight ? 12 : 18;
  roundRect(ctx, cardX, cardY, cardW, cardH, cardR);
  ctx.fillStyle = finish.lowerBg;
  ctx.fill();
  ctx.restore();

  // Single unified silhouette clip (zero corner bleed)
  ctx.save();
  roundRect(ctx, cardX, cardY, cardW, cardH, cardR);
  ctx.clip();

  // Solid matte plates
  ctx.fillStyle = '#F6F6F4';
  ctx.fillRect(cardX, cardY, cardW, upperH);
  ctx.fillStyle = finish.lowerBg;
  ctx.fillRect(cardX, lowerY, cardW, lowerH);

  // Continuous rotated-axis pure-white specular sweep (video mode only)
  if (animated) {
    ctx.save();
    ctx.translate(cardX + cardW / 2, cardY + cardH / 2);
    ctx.rotate((-30 * Math.PI) / 180);
    const u = -760 + phase * 1520;
    const halfW = 130;
    const peak = finish.specularPeak;
    const sheen = ctx.createLinearGradient(u - halfW, 0, u + halfW, 0);
    sheen.addColorStop(0, 'rgba(255,255,255,0)');
    sheen.addColorStop(0.20, `rgba(255,255,255,${(peak * 0.15).toFixed(3)})`);
    sheen.addColorStop(0.38, `rgba(255,255,255,${(peak * 0.65).toFixed(3)})`);
    sheen.addColorStop(0.50, `rgba(255,255,255,${peak.toFixed(3)})`);
    sheen.addColorStop(0.62, `rgba(255,255,255,${(peak * 0.65).toFixed(3)})`);
    sheen.addColorStop(0.80, `rgba(255,255,255,${(peak * 0.15).toFixed(3)})`);
    sheen.addColorStop(1, 'rgba(255,255,255,0)');
    ctx.fillStyle = sheen;
    ctx.fillRect(u - halfW, -600, halfW * 2, 1200);
    ctx.restore();
  }

  // Subtle archival dot-grid texture on upper plate
  ctx.fillStyle = 'rgba(12,12,14,0.055)';
  for (let gx = cardX + 18; gx < cardX + cardW; gx += 22) {
    for (let gy = cardY + 18; gy < cardY + upperH; gy += 22) {
      ctx.beginPath();
      ctx.arc(gx, gy, 1.35, 0, Math.PI * 2);
      ctx.fill();
    }
  }

  // Display name + Verification Seal + Affiliate Badge
  ctx.fillStyle = '#0C0C0E';
  ctx.font = '800 43px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.textBaseline = 'top';
  const trimmedName = displayName.slice(0, 16);
  ctx.fillText(trimmedName, cardX + 40, cardY + 42);
  const canShowAffiliate = hasSeal && Boolean(affOrg);
  let badgeCursorX = cardX + 40 + ctx.measureText(trimmedName).width + 10;
  if (hasSeal) {
    drawVerifiedSealCanvas(ctx, badgeCursorX, cardY + 48, 32, sealVariant, phase, animated, sealPath, checkPath, glintPath);
    badgeCursorX += 40;
  }
  if (canShowAffiliate) {
    drawAffiliateBadgeCanvas(ctx, badgeCursorX, cardY + 49, 30, affOrg, affImg);
  }

  ctx.fillStyle = '#5E5E66';
  ctx.font = '600 19px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.fillText(joinedLabel, cardX + 40, cardY + 98);

  // Top-right borderless finish-adaptive Kruz logo + campus stamp
  const logoCx = cardX + cardW - 74;
  const logoCy = cardY + 66;
  drawKruzMarkCanvas(ctx, logoCx - 33, logoCy - 33, 66, finish.logoFill, finish.logoEye);
  ctx.fillStyle = '#5E5E66';
  ctx.font = '700 16px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.textAlign = 'center';
  ctx.fillText(campusLabel.slice(0, 10).toUpperCase().split('').join(' '), logoCx, logoCy + 36);
  ctx.textAlign = 'left';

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

  // Lower header row (no bullet dot, NO embossed circular Kruz disc)
  ctx.fillStyle = finish.muted;
  ctx.font = '700 15px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.textBaseline = 'top';
  ctx.fillText(identityLabel.toUpperCase(), cardX + 40, lowerY + 112);

  ctx.fillStyle = finish.ink;
  ctx.font = '800 35px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.fillText('Profile Pass', cardX + 40, lowerY + 132);

  // Scannable QR code framed by architectural corner brackets
  const qrBox = 216;
  const qrPad = 14;
  const qrX = cardX + 40;
  const qrY = lowerY + 190;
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
        ctx.fillRect(qrX + qrPad + c * mod, qrY + qrPad + r * mod, mod + 0.5, mod + 0.5);
      }
    }
  }

  // 3-Row Spec Stack with hairline dividers
  const specX = qrX + qrBox + 34;
  const specRight = cardX + cardW - 40;
  const specs: Array<[string, string]> = [
    ['USERNAME', `@${cleanHandle}`],
    ['CAMPUS', campusLabel],
    ['KRUZ ID', passId],
  ];
  specs.forEach(([lbl, val], idx) => {
    const sy = qrY + 8 + idx * 70;
    ctx.fillStyle = finish.muted;
    ctx.font = '700 15px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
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

  // Grid-Aligned Footer Bar: Inline Affiliation Info + Borderless Code 128B Barcode
  const stripLineY = lowerY + 424;
  const stripMidY = lowerY + 453;
  ctx.strokeStyle = finish.divider;
  ctx.lineWidth = 1.5;
  ctx.beginPath();
  ctx.moveTo(cardX + 40, stripLineY);
  ctx.lineTo(cardX + cardW - 40, stripLineY);
  ctx.stroke();

  if (canShowAffiliate) {
    ctx.textBaseline = 'middle';
    ctx.font = '600 17px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
    ctx.fillStyle = finish.muted;
    const affPrefix = 'Affiliated with ';
    const affPrefixW = ctx.measureText(affPrefix).width;
    ctx.fillText(affPrefix, cardX + 40, stripMidY + 0.5);
    ctx.font = '800 17px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
    ctx.fillStyle = finish.ink;
    ctx.fillText(affOrg.slice(0, 22), cardX + 40 + affPrefixW, stripMidY + 0.5);
    ctx.textBaseline = 'top';
  } else {
    ctx.textBaseline = 'middle';
    ctx.fillStyle = finish.muted;
    ctx.font = '800 13.5px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
    ctx.fillText('K R U Z   P A S S   ·   E S T .   2 0 2 6', cardX + 40, stripMidY + 0.5);
    ctx.textBaseline = 'top';
  }

  drawCode128BarcodeCanvas(ctx, passId, cardX + cardW - 40, stripMidY, finish.qrColor);

  ctx.restore(); // End unified shell clip

  if (stageTheme.isLight) {
    ctx.save();
    roundRect(ctx, cardX, cardY, cardW, cardH, cardR);
    ctx.strokeStyle = stageTheme.cardBorder;
    ctx.lineWidth = 2;
    ctx.stroke();
    ctx.restore();
  }

  // Semicircular ticket-pass punch notches (r=12)
  ctx.fillStyle = stageTheme.backdrop;
  ctx.beginPath(); ctx.arc(cardX, lowerY, 12, 0, Math.PI * 2); ctx.fill();
  ctx.beginPath(); ctx.arc(cardX + cardW, lowerY, 12, 0, Math.PI * 2); ctx.fill();
  if (stageTheme.isLight) {
    ctx.save();
    roundRect(ctx, cardX, cardY, cardW, cardH, cardR);
    ctx.clip();
    ctx.strokeStyle = stageTheme.cardBorder;
    ctx.lineWidth = 2;
    ctx.beginPath(); ctx.arc(cardX, lowerY, 12, 0, Math.PI * 2); ctx.stroke();
    ctx.beginPath(); ctx.arc(cardX + cardW, lowerY, 12, 0, Math.PI * 2); ctx.stroke();
    ctx.restore();
  }

  // Elevated Portrait strictly matching user's org-only profile frame
  const avSize = 176;
  const avX = W / 2 - avSize / 2;
  const avY = lowerY - avSize * 0.52;
  const avR = isSquareFrame ? Math.round(avSize * 0.24) : avSize / 2;

  ctx.save();
  ctx.shadowColor = 'rgba(12,12,14,0.28)';
  ctx.shadowBlur = 26;
  ctx.shadowOffsetY = 12;
  roundRect(ctx, avX - 7, avY - 7, avSize + 14, avSize + 14, isSquareFrame ? avR + 7 : (avSize + 14) / 2);
  ctx.fillStyle = '#F6F6F4';
  ctx.fill();
  ctx.restore();

  ctx.save();
  roundRect(ctx, avX, avY, avSize, avSize, avR);
  ctx.clip();
  if (avatarImg) {
    const sc = Math.max(avSize / avatarImg.width, avSize / avatarImg.height);
    const dw = avatarImg.width * sc;
    const dh = avatarImg.height * sc;
    ctx.drawImage(avatarImg, avX + (avSize - dw) / 2, avY + (avSize - dh) / 2, dw, dh);
  } else {
    ctx.fillStyle = '#16161B';
    ctx.fillRect(avX, avY, avSize, avSize);
    ctx.fillStyle = '#F6F6F4';
    ctx.font = '800 64px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
    ctx.textAlign = 'center';
    ctx.textBaseline = 'middle';
    ctx.fillText((profile.initials || cleanHandle.slice(0, 2) || 'K').toUpperCase(), avX + avSize / 2, avY + avSize / 2 + 2);
    ctx.textAlign = 'left';
  }
  ctx.restore();

  // Single unified badge count pill inside the upper alabaster plate
  const countText = achievementsCount > 0 ? compactCount(achievementsCount) : compactCount(followersCount);
  ctx.font = '800 18px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  const countW = ctx.measureText(countText).width;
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
  ctx.fillText(countText, pillLeft + 6 + discD + 9, discCy + 0.5);

  // Profile Snapshot strip
  const snapY = 858;
  ctx.fillStyle = stageTheme.snapLabel;
  ctx.font = '600 20px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.textBaseline = 'top';
  ctx.fillText('Profile Snapshot', cardX + 4, snapY);

  const tileGap = 16;
  const tileW = (cardW - tileGap * 2) / 3;
  const tileH = 104;
  const tileY = snapY + 36;
  const stats: Array<[string, string]> = [
    [compactCount(followersCount), 'Followers'],
    [compactCount(followingCount), 'Following'],
    [compactCount(karmaCount), 'Karma'],
  ];
  stats.forEach(([num, lbl], idx) => {
    const tx = cardX + idx * (tileW + tileGap);
    roundRect(ctx, tx, tileY, tileW, tileH, 24);
    ctx.fillStyle = idx === 0 ? stageTheme.tilePrimaryBg : stageTheme.tileSecondaryBg;
    ctx.fill();
    ctx.strokeStyle = stageTheme.tileBorder;
    ctx.lineWidth = 1.5;
    ctx.stroke();

    ctx.fillStyle = stageTheme.tileValue;
    ctx.font = '800 34px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
    ctx.fillText(num, tx + 22, tileY + 20);
    ctx.fillStyle = stageTheme.tileLabel;
    ctx.font = '600 18px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
    ctx.fillText(lbl, tx + 22, tileY + 64);
  });

  // Footer URL
  ctx.fillStyle = stageTheme.footerUrl;
  ctx.font = '600 18px Inter, -apple-system, BlinkMacSystemFont, sans-serif';
  ctx.textAlign = 'center';
  ctx.fillText(shareUrl.replace(/^https?:\/\//, ''), W / 2, H - 40);
  ctx.textAlign = 'left';
}

function pickVideoMimeType(): { mime: string; ext: 'mp4' | 'webm' } | null {
  if (typeof MediaRecorder === 'undefined') return null;
  const candidates: Array<{ mime: string; ext: 'mp4' | 'webm' }> = [
    { mime: 'video/mp4;codecs=avc1.42E01E', ext: 'mp4' },
    { mime: 'video/mp4', ext: 'mp4' },
    { mime: 'video/webm;codecs=vp9', ext: 'webm' },
    { mime: 'video/webm;codecs=vp8', ext: 'webm' },
    { mime: 'video/webm', ext: 'webm' },
  ];
  for (const c of candidates) {
    if (typeof MediaRecorder.isTypeSupported !== 'function' || MediaRecorder.isTypeSupported(c.mime)) {
      return c;
    }
  }
  return null;
}

async function recordKruzPassVideo(params: PassDrawParams): Promise<{ blob: Blob; ext: 'mp4' | 'webm'; mime: string } | null> {
  const chosen = pickVideoMimeType();
  if (!chosen) return null;

  const canvas = document.createElement('canvas');
  canvas.width = VIDEO_EXPORT_W;
  canvas.height = VIDEO_EXPORT_H;
  const ctx = canvas.getContext('2d');
  if (!ctx || typeof canvas.captureStream !== 'function') return null;

  const renderScaledFrame = (phase: number) => {
    ctx.save();
    ctx.imageSmoothingEnabled = true;
    ctx.imageSmoothingQuality = 'high';
    ctx.scale(VIDEO_EXPORT_W / STAGE_W, VIDEO_EXPORT_H / STAGE_H);
    drawKruzPassFrame(ctx, params, phase, true);
    ctx.restore();
  };

  const stream = canvas.captureStream(VIDEO_FPS);
  const recorder = new MediaRecorder(stream, {
    mimeType: chosen.mime,
    videoBitsPerSecond: VIDEO_BITRATE,
  });

  const chunks: BlobPart[] = [];
  recorder.ondataavailable = (ev) => {
    if (ev.data && ev.data.size > 0) chunks.push(ev.data);
  };

  renderScaledFrame(0);

  return new Promise((resolve) => {
    recorder.onerror = () => resolve(null);
    recorder.onstop = () => {
      stream.getTracks().forEach((t) => t.stop());
      const blob = new Blob(chunks, { type: chosen.mime });
      resolve(blob.size > 0 ? { blob, ext: chosen.ext, mime: chosen.mime } : null);
    };

    recorder.start(250);
    const started = performance.now();
    const totalFrames = (LOOP_MS / 1000) * VIDEO_FPS;
    let frame = 0;

    const step = () => {
      const elapsed = performance.now() - started;
      const phase = Math.min(1, elapsed / LOOP_MS);
      renderScaledFrame(phase);
      frame += 1;
      if (elapsed >= LOOP_MS || frame >= totalFrames + 2) {
        renderScaledFrame(0.999);
        window.setTimeout(() => {
          if (recorder.state !== 'inactive') recorder.stop();
        }, 60);
        return;
      }
      window.setTimeout(step, Math.round(1000 / VIDEO_FPS));
    };
    window.setTimeout(step, Math.round(1000 / VIDEO_FPS));
  });
}

export interface ProfileShareCardModalProps {
  profile: UserProfile;
  followersCount: number;
  followingCount: number;
  karmaCount: number;
  achievementsCount?: number;
  isSelf?: boolean;
  onFinishChange?: (finish: KruzPassFinish) => void;
  onToast: (msg: string) => void;
  onClose: () => void;
}

export function ProfileShareCardModal({
  profile,
  followersCount,
  followingCount,
  karmaCount,
  achievementsCount = 0,
  isSelf = false,
  onFinishChange,
  onToast,
  onClose,
}: ProfileShareCardModalProps) {
  const initialFinish: KruzPassFinish =
    profile.passFinish === 'obsidian' || profile.passFinish === 'chalk' ? profile.passFinish : 'flame';

  const [finishId, setFinishId] = useState<KruzPassFinish>(initialFinish);
  const [viewMode, setViewMode] = useState<'card' | 'video'>('card');
  const [playing, setPlaying] = useState(true);
  const [videoProgress, setVideoProgress] = useState(0);
  const [copied, setCopied] = useState(false);
  const [busy, setBusy] = useState<
    'share-png' | 'share-video' | 'share-pdf' | 'save-png' | 'save-video' | 'save-pdf' | null
  >(null);
  const [exportMenu, setExportMenu] = useState<'share' | 'download' | null>(null);
  const [themeMode, setThemeMode] = useState<string>(() =>
    typeof document !== 'undefined' ? document.documentElement.getAttribute('data-theme') || 'dark' : 'dark',
  );

  useEffect(() => {
    if (typeof document === 'undefined' || typeof MutationObserver === 'undefined') return;
    const syncTheme = () => {
      setThemeMode(document.documentElement.getAttribute('data-theme') || 'dark');
    };
    syncTheme();
    const obs = new MutationObserver(syncTheme);
    obs.observe(document.documentElement, { attributes: true, attributeFilter: ['data-theme'] });
    return () => obs.disconnect();
  }, []);

  const isLight = themeMode === 'light';
  const stageTheme = useMemo(() => readPassStageTheme(), [themeMode]);

  const stageWrapRef = useRef<HTMLDivElement | null>(null);
  const stageRef = useRef<HTMLDivElement | null>(null);
  const videoCanvasRef = useRef<HTMLCanvasElement | null>(null);
  const copiedTimerRef = useRef<number | null>(null);
  const avatarImgRef = useRef<HTMLImageElement | null>(null);
  const affImgRef = useRef<HTMLImageElement | null>(null);
  const pathsRef = useRef<{ seal: Path2D; check: Path2D; glint: Path2D } | null>(null);

  const finish = FINISHES[finishId];
  const cleanHandle = (profile.handle || 'kruz').trim().replace(/^@+/, '');
  const displayName = (profile.name || cleanHandle || 'Kruz User').trim();
  const shareUrl = useMemo(() => profileShareUrl(cleanHandle), [cleanHandle]);
  const qr = useMemo(() => encodeQrMatrix(shareUrl), [shareUrl]);
  const passId = useMemo(() => formatKruzPassId(profile.id || cleanHandle), [profile.id, cleanHandle]);
  const barcode = useMemo(() => encodeCode128B(passId), [passId]);

  // Strict organization-only square profile frame rule
  const isOrg = Boolean(profile.subscriptionTier?.startsWith('org_'));
  const isGov = Boolean(profile.isGov || profile.subscriptionTier === 'gov_school');
  const isSquareFrame = isOrg && profile.avatarShape === 'square';
  const affOrg = profile.affiliatedOrg?.trim() || '';
  const canShowAffiliate = Boolean((profile.verified || isOrg || isGov) && affOrg);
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
    setFinishId(
      profile.passFinish === 'obsidian' || profile.passFinish === 'chalk' ? profile.passFinish : 'flame',
    );
  }, [profile.passFinish]);

  useEffect(() => {
    let alive = true;
    avatarImgRef.current = null;
    affImgRef.current = null;
    if (profile.avatarUrl) {
      void loadImageCorsSafe(profile.avatarUrl).then((img) => {
        if (alive) avatarImgRef.current = img;
      });
    }
    if (profile.affiliatedOrgAvatarUrl) {
      void loadImageCorsSafe(profile.affiliatedOrgAvatarUrl).then((img) => {
        if (alive) affImgRef.current = img;
      });
    }
    return () => {
      alive = false;
    };
  }, [profile.avatarUrl, profile.affiliatedOrgAvatarUrl]);

  useEffect(() => {
    const syncScale = () => {
      const wrap = stageWrapRef.current;
      const stage = stageRef.current;
      if (!wrap || !stage) return;
      const w = wrap.clientWidth;
      if (w > 0) stage.style.transform = `scale(${w / STAGE_W})`;
    };
    syncScale();
    const ro = typeof ResizeObserver !== 'undefined' ? new ResizeObserver(syncScale) : null;
    if (ro && stageWrapRef.current) ro.observe(stageWrapRef.current);
    window.addEventListener('resize', syncScale);
    return () => {
      ro?.disconnect();
      window.removeEventListener('resize', syncScale);
    };
  }, [viewMode]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') {
        if (exportMenu) setExportMenu(null);
        else onClose();
      }
    };
    window.addEventListener('keydown', onKey);
    return () => {
      window.removeEventListener('keydown', onKey);
      if (copiedTimerRef.current !== null) window.clearTimeout(copiedTimerRef.current);
    };
  }, [onClose, exportMenu]);

  const getPaths = () => {
    if (!pathsRef.current) {
      pathsRef.current = {
        seal: new Path2D(EXES_SEAL_PATH),
        check: new Path2D(EXES_CHECK_PATH),
        glint: new Path2D(GLINT_PATH),
      };
    }
    return pathsRef.current;
  };

  useEffect(() => {
    if (viewMode !== 'video') return;
    let rafId = 0;
    let elapsed = 0;
    let lastTs: number | null = null;
    const paths = getPaths();

    const frame = (ts: number) => {
      if (lastTs === null) lastTs = ts;
      const dt = Math.min(80, ts - lastTs);
      lastTs = ts;
      if (playing) elapsed = (elapsed + dt) % LOOP_MS;
      const phase = elapsed / LOOP_MS;
      const canvas = videoCanvasRef.current;
      const ctx = canvas?.getContext('2d');
      if (ctx) {
        drawKruzPassFrame(
          ctx,
          {
            profile,
            finish,
            stageTheme,
            shareUrl,
            passId,
            campusLabel,
            joinedLabel,
            identityLabel,
            isOrg,
            isGov,
            isSquareFrame,
            followersCount,
            followingCount,
            karmaCount,
            achievementsCount,
            avatarImg: avatarImgRef.current,
            affImg: affImgRef.current,
            qr,
            sealPath: paths.seal,
            checkPath: paths.check,
            glintPath: paths.glint,
          },
          phase,
          true,
        );
      }
      setVideoProgress(phase);
      rafId = window.requestAnimationFrame(frame);
    };
    rafId = window.requestAnimationFrame(frame);
    return () => window.cancelAnimationFrame(rafId);
  }, [
    viewMode,
    playing,
    profile,
    finish,
    stageTheme,
    shareUrl,
    passId,
    campusLabel,
    joinedLabel,
    identityLabel,
    isOrg,
    isGov,
    isSquareFrame,
    followersCount,
    followingCount,
    karmaCount,
    achievementsCount,
    qr,
  ]);

  const handleSelectFinish = (next: KruzPassFinish) => {
    setFinishId(next);
    if (isSelf && onFinishChange) onFinishChange(next);
  };

  const handleCopy = async () => {
    try {
      await navigator.clipboard.writeText(shareUrl);
    } catch {
      // ignore clipboard errors
    }
    setCopied(true);
    onToast('Profile link copied');
    if (copiedTimerRef.current !== null) window.clearTimeout(copiedTimerRef.current);
    copiedTimerRef.current = window.setTimeout(() => setCopied(false), 1800);
  };

  const buildDrawParams = async (): Promise<PassDrawParams> => {
    const [avatarImg, affImg] = await Promise.all([
      avatarImgRef.current
        ? Promise.resolve(avatarImgRef.current)
        : profile.avatarUrl
          ? loadImageCorsSafe(profile.avatarUrl)
          : Promise.resolve(null),
      affImgRef.current
        ? Promise.resolve(affImgRef.current)
        : profile.affiliatedOrgAvatarUrl
          ? loadImageCorsSafe(profile.affiliatedOrgAvatarUrl)
          : Promise.resolve(null),
    ]);
    const paths = getPaths();
    return {
      profile,
      finish,
      stageTheme,
      shareUrl,
      passId,
      campusLabel,
      joinedLabel,
      identityLabel,
      isOrg,
      isGov,
      isSquareFrame,
      followersCount,
      followingCount,
      karmaCount,
      achievementsCount,
      avatarImg,
      affImg,
      qr,
      sealPath: paths.seal,
      checkPath: paths.check,
      glintPath: paths.glint,
    };
  };

  const buildStaticCanvas = async (): Promise<HTMLCanvasElement> => {
    const params = await buildDrawParams();
    const canvas = document.createElement('canvas');
    canvas.width = PNG_EXPORT_W;
    canvas.height = PNG_EXPORT_H;
    const ctx = canvas.getContext('2d');
    if (ctx) {
      ctx.save();
      ctx.imageSmoothingEnabled = true;
      ctx.imageSmoothingQuality = 'high';
      ctx.scale(PNG_EXPORT_W / STAGE_W, PNG_EXPORT_H / STAGE_H);
      drawKruzPassFrame(ctx, params, 0, false);
      ctx.restore();
    }
    return canvas;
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

  const handleDownload = async (format: 'png' | 'video' | 'pdf') => {
    if (busy) return;
    setExportMenu(null);
    setBusy(format === 'pdf' ? 'save-pdf' : format === 'video' ? 'save-video' : 'save-png');
    try {
      if (format === 'video') {
        onToast('Creating Kruz Pass video…');
        const params = await buildDrawParams();
        const vid = await recordKruzPassVideo(params);
        if (!vid) throw new Error('video unsupported');
        triggerBlobDownload(vid.blob, `kruz-pass-${cleanHandle}.${vid.ext}`);
        onToast('Kruz Pass video downloaded');
        return;
      }
      const canvas = await buildStaticCanvas();
      const blob =
        format === 'pdf'
          ? await canvasToPdfBlob(canvas, 0.96)
          : await new Promise<Blob | null>((resolve) => canvas.toBlob((b) => resolve(b), 'image/png'));
      if (!blob) throw new Error('export failed');
      triggerBlobDownload(blob, `kruz-pass-${cleanHandle}.${format}`);
      onToast(format === 'pdf' ? 'Kruz Pass PDF downloaded' : 'Kruz Pass image downloaded');
    } catch {
      onToast(
        format === 'video'
          ? 'Video export is not supported in this browser'
          : format === 'pdf'
            ? 'Could not export Kruz Pass PDF'
            : 'Could not export Kruz Pass image',
      );
    } finally {
      setBusy(null);
    }
  };

  const handleShareFormat = async (format: 'png' | 'video' | 'pdf') => {
    if (busy) return;
    setExportMenu(null);
    setBusy(format === 'pdf' ? 'share-pdf' : format === 'video' ? 'share-video' : 'share-png');
    try {
      let blob: Blob | null = null;
      let filename = `kruz-pass-${cleanHandle}.${format}`;
      let mime = format === 'pdf' ? 'application/pdf' : 'image/png';

      if (format === 'video') {
        onToast('Preparing Kruz Pass video…');
        const params = await buildDrawParams();
        const vid = await recordKruzPassVideo(params);
        if (!vid) throw new Error('video unsupported');
        blob = vid.blob;
        filename = `kruz-pass-${cleanHandle}.${vid.ext}`;
        mime = vid.mime.split(';')[0] || 'video/mp4';
      } else {
        const canvas = await buildStaticCanvas();
        blob =
          format === 'pdf'
            ? await canvasToPdfBlob(canvas, 0.96)
            : await new Promise<Blob | null>((resolve) => canvas.toBlob((b) => resolve(b), 'image/png'));
      }
      if (!blob) throw new Error('export failed');

      if (typeof navigator !== 'undefined' && typeof navigator.share === 'function') {
        const file = new File([blob], filename, { type: mime });
        if (typeof navigator.canShare === 'function' && navigator.canShare({ files: [file] })) {
          await navigator.share({
            title: `${displayName} (@${cleanHandle}) · Kruz Pass`,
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
        // ignore clipboard error
      }
      onToast(
        format === 'video'
          ? 'Kruz Pass video downloaded & link copied'
          : format === 'pdf'
            ? 'Kruz Pass PDF downloaded & link copied'
            : 'Kruz Pass image downloaded & link copied',
      );
    } catch (err) {
      if (!(err instanceof DOMException && err.name === 'AbortError')) {
        onToast(
          format === 'video'
            ? 'Could not share Kruz Pass video'
            : format === 'pdf'
              ? 'Could not share Kruz Pass PDF'
              : 'Could not share Kruz Pass image',
        );
      }
    } finally {
      setBusy(null);
    }
  };

  const handleShareLink = async () => {
    setExportMenu(null);
    await nativeShareUrl({
      title: `${displayName} (@${cleanHandle}) on Kruz`,
      text: profile.bio || `View @${cleanHandle} on Kruz`,
      url: shareUrl,
      onToast,
    });
  };

  const pillCountLabel = achievementsCount > 0 ? compactCount(achievementsCount) : compactCount(followersCount);
  const sealVariant = isOrg ? 'org' : isGov ? 'gov' : 'premium';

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
        background: 'var(--bg-canvas)',
        display: 'flex',
        flexDirection: 'column',
        alignItems: 'center',
        overflowY: 'auto',
        WebkitOverflowScrolling: 'touch',
        padding: '14px 16px 36px',
      }}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        style={{
          width: '100%',
          maxWidth: 404,
          display: 'flex',
          flexDirection: 'column',
          gap: 12,
        }}
      >
        {/* Top studio bar: Close + Card/Video mode switch */}
        <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', height: 42 }}>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close Kruz Pass"
            style={{
              width: 36,
              height: 36,
              borderRadius: '50%',
              background: 'var(--bg-subtle)',
              border: '1px solid var(--border-hairline)',
              color: 'var(--ink-primary)',
              display: 'inline-flex',
              alignItems: 'center',
              justifyContent: 'center',
              cursor: 'pointer',
            }}
          >
            <X size={16} weight="bold" />
          </button>

          <div
            role="tablist"
            aria-label="Pass view mode"
            style={{
              display: 'inline-flex',
              padding: 3,
              borderRadius: 999,
              background: 'var(--bg-subtle)',
              border: '1px solid var(--border-hairline)',
            }}
          >
            {(['card', 'video'] as const).map((m) => (
              <button
                key={m}
                type="button"
                role="tab"
                aria-selected={viewMode === m}
                onClick={() => setViewMode(m)}
                style={{
                  padding: '5px 14px',
                  borderRadius: 999,
                  border: 'none',
                  fontSize: 12,
                  fontWeight: 700,
                  background: viewMode === m ? '#FF4F04' : 'transparent',
                  color: viewMode === m ? '#FFFFFF' : 'var(--ink-secondary)',
                  cursor: 'pointer',
                }}
              >
                {m === 'card' ? 'Card' : 'Video'}
              </button>
            ))}
          </div>

          <button
            type="button"
            onClick={() => setExportMenu('download')}
            disabled={busy !== null}
            aria-label="Download Kruz Pass"
            style={{
              width: 36,
              height: 36,
              borderRadius: '50%',
              background: 'var(--bg-subtle)',
              border: '1px solid var(--border-hairline)',
              color: 'var(--ink-primary)',
              display: 'inline-flex',
              alignItems: 'center',
              justifyContent: 'center',
              cursor: busy ? 'wait' : 'pointer',
            }}
          >
            <DownloadSimple size={16} weight="bold" />
          </button>
        </div>

        {/* Exact 27:37 unified pass frame */}
        {viewMode === 'card' ? (
          <div
            ref={stageWrapRef}
            style={{
              width: '100%',
              aspectRatio: `${STAGE_W}/${STAGE_H}`,
              borderRadius: 22,
              overflow: 'hidden',
              border: '1px solid var(--border-hairline)',
              background: 'var(--bg-canvas)',
              position: 'relative',
            }}
          >
            <div
              ref={stageRef}
              style={{
                position: 'absolute',
                top: 0,
                left: 0,
                width: STAGE_W,
                height: STAGE_H,
                transformOrigin: 'top left',
                background: 'var(--bg-canvas)',
              }}
            >
              {/* Header */}
              <div style={{ position: 'absolute', left: 0, right: 0, top: 38, display: 'flex', alignItems: 'center', justifyContent: 'center', gap: 10 }}>
                <svg width="28" height="28" viewBox="4 10 92 80" aria-hidden="true">
                  <path d="M44.8 18.8 Q50 10 55.2 18.8 L89.2 78.6 Q94.2 87.3 84.2 87.3 L15.8 87.3 Q5.8 87.3 10.8 78.6 Z" fill="#FF4F04" />
                  <rect x="39.4" y="36.8" width="5.6" height="12.8" rx="2.8" fill="#FFFFFF" transform="rotate(23 42.2 43.2)" />
                  <rect x="55" y="36.8" width="5.6" height="12.8" rx="2.8" fill="#FFFFFF" transform="rotate(-23 57.8 43.2)" />
                </svg>
                <span style={{ fontSize: 28, fontWeight: 800, letterSpacing: '-0.025em', color: 'var(--ink-primary)', lineHeight: 1 }}>
                  Kruz Pass
                </span>
              </div>

              {/* Unified clipped shell */}
              <div
                style={{
                  position: 'absolute',
                  left: 52,
                  top: 92,
                  width: 676,
                  height: 732,
                  borderRadius: 52,
                  overflow: 'hidden',
                  background: finish.lowerBg,
                  border: isLight ? '1.5px solid rgba(12,12,14,0.12)' : 'none',
                  boxShadow: isLight ? '0 14px 32px rgba(12,12,14,0.12)' : '0 18px 42px rgba(0,0,0,0.52)',
                }}
              >
                {/* Upper warm alabaster plate with dot grid */}
                <div
                  style={{
                    position: 'absolute',
                    left: 0,
                    top: 0,
                    width: 676,
                    height: 250,
                    backgroundColor: '#F6F6F4',
                    backgroundImage: 'radial-gradient(rgba(12,12,14,0.055) 1.35px, transparent 1.35px)',
                    backgroundSize: '22px 22px',
                    color: '#0C0C0E',
                  }}
                >
                  <div style={{ position: 'absolute', left: 40, top: 42, display: 'flex', alignItems: 'center', gap: 10, maxWidth: 460 }}>
                    <span style={{ fontSize: 43, fontWeight: 800, lineHeight: 1, letterSpacing: '-0.03em', color: '#0C0C0E', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                      {displayName.slice(0, 16)}
                    </span>
                    <span style={{ display: 'inline-flex', alignItems: 'center', gap: 8, flexShrink: 0, transform: 'translateY(1px)' }}>
                      {(profile.verified || isOrg || isGov) && <VerifiedSeal size={32} variant={sealVariant} />}
                      {canShowAffiliate && <AffiliateBadge orgName={affOrg} size={30} avatarUrl={profile.affiliatedOrgAvatarUrl} />}
                    </span>
                  </div>
                  <div style={{ position: 'absolute', left: 40, top: 98, fontSize: 19, fontWeight: 600, color: '#5E5E66', lineHeight: 1.2, fontVariantNumeric: 'tabular-nums' }}>
                    {joinedLabel}
                  </div>

                  {/* Borderless finish-adaptive top-right Kruz logo */}
                  <div style={{ position: 'absolute', right: 41, top: 33, display: 'flex', flexDirection: 'column', alignItems: 'center', width: 66 }}>
                    <svg viewBox="4 10 92 80" width="66" height="58" fill="none" aria-label="Kruz logo">
                      <path
                        fill={finish.logoFill}
                        d="M 44.8 18.8 Q 50 10 55.2 18.8 L 89.2 78.6 Q 94.2 87.3 84.2 87.3 L 15.8 87.3 Q 5.8 87.3 10.8 78.6 Z"
                      />
                      <g transform="rotate(23 42.2 43.2)">
                        <rect x="39.4" y="36.8" width="5.6" height="12.8" rx="2.8" fill={finish.logoEye} />
                      </g>
                      <g transform="rotate(-23 57.8 43.2)">
                        <rect x="55.0" y="36.8" width="5.6" height="12.8" rx="2.8" fill={finish.logoEye} />
                      </g>
                    </svg>
                    <span style={{ marginTop: 8, fontSize: 16, fontWeight: 700, letterSpacing: '0.18em', textTransform: 'uppercase', color: '#5E5E66', lineHeight: 1, whiteSpace: 'nowrap' }}>
                      {campusLabel.slice(0, 10)}
                    </span>
                  </div>

                  {/* Unified white badge count pill fully inside upper plate */}
                  <div
                    style={{
                      position: 'absolute',
                      right: 40,
                      bottom: 22,
                      height: 40,
                      padding: '0 14px 0 6px',
                      gap: 9,
                      borderRadius: 999,
                      background: '#FFFFFF',
                      border: '1.5px solid rgba(12,12,14,0.10)',
                      display: 'inline-flex',
                      alignItems: 'center',
                    }}
                  >
                    <span style={{ width: 28, height: 28, borderRadius: '50%', background: '#0C0C0E', display: 'inline-flex', alignItems: 'center', justifyContent: 'center', flexShrink: 0 }}>
                      <svg width="14" height="14" viewBox="4 10 92 80" aria-hidden="true">
                        <path d="M44.8 18.8 Q50 10 55.2 18.8 L89.2 78.6 Q94.2 87.3 84.2 87.3 L15.8 87.3 Q5.8 87.3 10.8 78.6 Z" fill="#FF4F04" />
                        <rect x="39.4" y="36.8" width="5.6" height="12.8" rx="2.8" fill="#FFFFFF" transform="rotate(23 42.2 43.2)" />
                        <rect x="55" y="36.8" width="5.6" height="12.8" rx="2.8" fill="#FFFFFF" transform="rotate(-23 57.8 43.2)" />
                      </svg>
                    </span>
                    <span style={{ fontSize: 18, fontWeight: 800, color: '#0C0C0E', lineHeight: 1, fontVariantNumeric: 'tabular-nums' }}>
                      {pillCountLabel}
                    </span>
                  </div>
                </div>

                {/* Lower solid matte accent plate */}
                <div
                  style={{
                    position: 'absolute',
                    left: 0,
                    top: 250,
                    width: 676,
                    height: 482,
                    background: finish.lowerBg,
                    color: finish.ink,
                    transition: 'background-color 200ms ease, color 200ms ease',
                  }}
                >
                  <div aria-hidden="true" style={{ position: 'absolute', top: 0, left: 26, right: 26, borderTop: `2px dashed ${finish.seamDash}` }} />

                  <div style={{ position: 'absolute', left: 40, top: 112, fontSize: 15, fontWeight: 700, letterSpacing: '0.06em', textTransform: 'uppercase', color: finish.muted, lineHeight: 1 }}>
                    {identityLabel}
                  </div>
                  <div style={{ position: 'absolute', left: 40, top: 132, fontSize: 35, fontWeight: 800, letterSpacing: '-0.025em', lineHeight: 1 }}>
                    Profile Pass
                  </div>

                  {/* Interactive Copy / Share / Download actions */}
                  <div style={{ position: 'absolute', right: 40, top: 110, display: 'flex', alignItems: 'center', gap: 12 }}>
                    <button
                      type="button"
                      onClick={() => void handleCopy()}
                      aria-label="Copy profile link"
                      style={{
                        width: 52,
                        height: 52,
                        borderRadius: '50%',
                        border: `2px solid ${finish.outline}`,
                        background: 'transparent',
                        color: finish.ink,
                        display: 'inline-flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        cursor: 'pointer',
                      }}
                    >
                      {copied ? <Check size={22} weight="bold" /> : <LinkSimple size={22} weight="bold" />}
                    </button>
                    <button
                      type="button"
                      onClick={() => setExportMenu('share')}
                      disabled={busy !== null}
                      aria-label="Share Kruz Pass"
                      style={{
                        width: 58,
                        height: 58,
                        borderRadius: '50%',
                        border: 'none',
                        background: finish.primaryBtnBg,
                        color: finish.primaryBtnInk,
                        display: 'inline-flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        cursor: busy ? 'wait' : 'pointer',
                      }}
                    >
                      <Export size={24} weight="bold" />
                    </button>
                    <button
                      type="button"
                      onClick={() => setExportMenu('download')}
                      disabled={busy !== null}
                      aria-label="Download Kruz Pass"
                      style={{
                        width: 52,
                        height: 52,
                        borderRadius: '50%',
                        border: `2px solid ${finish.outline}`,
                        background: 'transparent',
                        color: finish.ink,
                        display: 'inline-flex',
                        alignItems: 'center',
                        justifyContent: 'center',
                        cursor: busy ? 'wait' : 'pointer',
                      }}
                    >
                      <DownloadSimple size={22} weight="bold" />
                    </button>
                  </div>

                  {/* Corner-bracketed QR code */}
                  <div style={{ position: 'absolute', left: 40, top: 190, width: 216, height: 216, padding: 14 }}>
                    <span aria-hidden="true" style={{ position: 'absolute', top: 0, left: 0, width: 18, height: 18, borderTop: `3px solid ${finish.muted}`, borderLeft: `3px solid ${finish.muted}` }} />
                    <span aria-hidden="true" style={{ position: 'absolute', top: 0, right: 0, width: 18, height: 18, borderTop: `3px solid ${finish.muted}`, borderRight: `3px solid ${finish.muted}` }} />
                    <span aria-hidden="true" style={{ position: 'absolute', bottom: 0, left: 0, width: 18, height: 18, borderBottom: `3px solid ${finish.muted}`, borderLeft: `3px solid ${finish.muted}` }} />
                    <span aria-hidden="true" style={{ position: 'absolute', bottom: 0, right: 0, width: 18, height: 18, borderBottom: `3px solid ${finish.muted}`, borderRight: `3px solid ${finish.muted}` }} />
                    <svg width="188" height="188" viewBox={`0 0 ${qr.size} ${qr.size}`} shapeRendering="crispEdges" aria-label={`QR code for ${shareUrl}`}>
                      {qr.modules.map((row, r) =>
                        row.map((dark, c) =>
                          dark ? <rect key={`${r}-${c}`} x={c} y={r} width={1.03} height={1.03} fill={finish.qrColor} /> : null,
                        ),
                      )}
                    </svg>
                  </div>

                  {/* 3-row hairline-divided spec stack */}
                  <div style={{ position: 'absolute', left: 290, right: 40, top: 198, display: 'flex', flexDirection: 'column' }}>
                    <div style={{ height: 70, borderBottom: `1.5px solid ${finish.divider}` }}>
                      <div style={{ fontSize: 15, fontWeight: 700, color: finish.muted, lineHeight: 1.2 }}>USERNAME</div>
                      <div style={{ fontSize: 24, fontWeight: 800, letterSpacing: '-0.015em', marginTop: 4, lineHeight: 1.2, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                        @{cleanHandle}
                      </div>
                    </div>
                    <div style={{ height: 70, paddingTop: 10, borderBottom: `1.5px solid ${finish.divider}` }}>
                      <div style={{ fontSize: 15, fontWeight: 700, color: finish.muted, lineHeight: 1.2 }}>CAMPUS</div>
                      <div style={{ fontSize: 24, fontWeight: 800, letterSpacing: '-0.015em', marginTop: 4, lineHeight: 1.2, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                        {campusLabel}
                      </div>
                    </div>
                    <div style={{ paddingTop: 10 }}>
                      <div style={{ fontSize: 15, fontWeight: 700, color: finish.muted, lineHeight: 1.2 }}>KRUZ ID</div>
                      <div style={{ fontSize: 24, fontWeight: 800, letterSpacing: '0.01em', marginTop: 4, lineHeight: 1.2, fontVariantNumeric: 'tabular-nums' }}>
                        {passId}
                      </div>
                    </div>
                  </div>

                  {/* Footer bar: inline affiliation + borderless real Code 128B barcode */}
                  <div
                    style={{
                      position: 'absolute',
                      left: 40,
                      right: 40,
                      top: 424,
                      height: 58,
                      borderTop: `1.5px solid ${finish.divider}`,
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'space-between',
                      gap: 16,
                    }}
                  >
                    <div style={{ minWidth: 0, display: 'flex', alignItems: 'center', gap: 10 }}>
                      {canShowAffiliate ? (
                        <span style={{ fontSize: 17, fontWeight: 600, color: finish.muted, lineHeight: 1, whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                          Affiliated with <strong style={{ color: finish.ink, fontWeight: 800 }}>{affOrg}</strong>
                        </span>
                      ) : (
                        <span style={{ fontSize: 13.5, fontWeight: 800, letterSpacing: '0.18em', textTransform: 'uppercase', color: finish.muted }}>
                          KRUZ PASS · EST. 2026
                        </span>
                      )}
                    </div>
                    <svg
                      width="226"
                      height="24"
                      viewBox={`0 0 ${barcode.totalModules} 24`}
                      preserveAspectRatio="none"
                      shapeRendering="crispEdges"
                      role="img"
                      aria-label={`Code 128 barcode for ${passId}`}
                      style={{ flexShrink: 0, display: 'block' }}
                    >
                      {barcode.bars.map((b, i) => (
                        <rect key={i} x={b.x} y={0} width={b.w} height={24} fill={finish.qrColor} />
                      ))}
                    </svg>
                  </div>
                </div>

                {/* Semicircular punch notches */}
                <div aria-hidden="true" style={{ position: 'absolute', left: -12, top: 238, width: 24, height: 24, borderRadius: '50%', background: 'var(--bg-canvas)', border: isLight ? '1.5px solid rgba(12,12,14,0.12)' : 'none', zIndex: 5 }} />
                <div aria-hidden="true" style={{ position: 'absolute', right: -12, top: 238, width: 24, height: 24, borderRadius: '50%', background: 'var(--bg-canvas)', border: isLight ? '1.5px solid rgba(12,12,14,0.12)' : 'none', zIndex: 5 }} />
              </div>

              {/* Elevated Portrait */}
              <div style={{ position: 'absolute', left: '50%', top: 243, transform: 'translateX(-50%)', width: 190, height: 190, zIndex: 6, pointerEvents: 'none', display: 'flex', alignItems: 'center', justifyContent: 'center' }}>
                <div
                  style={{
                    width: 190,
                    height: 190,
                    borderRadius: isSquareFrame ? 49 : '50%',
                    border: '7px solid #F6F6F4',
                    background: '#16161B',
                    overflow: 'hidden',
                    boxShadow: '0 12px 26px rgba(12,12,14,0.28)',
                    display: 'flex',
                    alignItems: 'center',
                    justifyContent: 'center',
                  }}
                >
                  {profile.avatarUrl ? (
                    <img src={profile.avatarUrl} alt={displayName} style={{ width: '100%', height: '100%', objectFit: 'cover', display: 'block' }} />
                  ) : (
                    <span style={{ color: '#F6F6F4', fontSize: 64, fontWeight: 800 }}>
                      {(profile.initials || cleanHandle.slice(0, 2) || 'K').toUpperCase()}
                    </span>
                  )}
                </div>
              </div>

              {/* Profile Snapshot Strip */}
              <div style={{ position: 'absolute', left: 52, top: 858, width: 676 }}>
                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '0 4px' }}>
                  <span style={{ fontSize: 20, fontWeight: 600, color: 'var(--ink-secondary)', lineHeight: 1 }}>Profile Snapshot</span>
                  <div style={{ display: 'inline-flex', alignItems: 'center', gap: 12 }} role="radiogroup" aria-label="Card finish">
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
                          onClick={() => handleSelectFinish(key)}
                          style={{
                            width: 28,
                            height: 28,
                            borderRadius: '50%',
                            background: f.swatch,
                            border: selected ? '3.5px solid var(--ink-primary)' : '2px solid var(--border-strong)',
                            boxShadow: selected ? '0 0 0 3px rgba(255,79,4,0.45)' : 'none',
                            padding: 0,
                            cursor: 'pointer',
                          }}
                        />
                      );
                    })}
                  </div>
                </div>
                <div style={{ marginTop: 16, display: 'grid', gridTemplateColumns: 'repeat(3, 1fr)', gap: 16 }}>
                  {([
                    [compactCount(followersCount), 'Followers'],
                    [compactCount(followingCount), 'Following'],
                    [compactCount(karmaCount), 'Karma'],
                  ] as const).map(([num, lbl], idx) => (
                    <div
                      key={lbl}
                      style={{
                        height: 104,
                        borderRadius: 24,
                        padding: '20px 22px',
                        background: idx === 0 && !isLight ? 'var(--bg-input)' : 'var(--bg-subtle)',
                        border: '1.5px solid var(--border-hairline)',
                      }}
                    >
                      <div style={{ fontSize: 34, fontWeight: 800, color: 'var(--ink-primary)', lineHeight: 1, fontVariantNumeric: 'tabular-nums' }}>{num}</div>
                      <div style={{ fontSize: 18, fontWeight: 600, color: 'var(--ink-secondary)', marginTop: 10, lineHeight: 1 }}>{lbl}</div>
                    </div>
                  ))}
                </div>
              </div>

              <div style={{ position: 'absolute', left: 0, right: 0, top: 1022, textAlign: 'center', fontSize: 18, fontWeight: 600, color: 'var(--ink-muted)', lineHeight: 1 }}>
                {shareUrl.replace(/^https?:\/\//, '')}
              </div>
            </div>
          </div>
        ) : (
          <div style={{ display: 'flex', flexDirection: 'column', gap: 10 }}>
            <div style={{ width: '100%', borderRadius: 22, overflow: 'hidden', border: '1px solid var(--border-hairline)', background: 'var(--bg-canvas)' }}>
              <canvas ref={videoCanvasRef} width={STAGE_W} height={STAGE_H} style={{ width: '100%', height: 'auto', display: 'block' }} />
            </div>
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: 10,
                padding: '8px 12px',
                borderRadius: 999,
                background: 'var(--bg-subtle)',
                border: '1px solid var(--border-hairline)',
              }}
            >
              <button
                type="button"
                onClick={() => setPlaying((p) => !p)}
                aria-label={playing ? 'Pause preview' : 'Play preview'}
                style={{
                  width: 30,
                  height: 30,
                  borderRadius: '50%',
                  border: 'none',
                  background: '#FF4F04',
                  color: '#FFFFFF',
                  display: 'inline-flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                  cursor: 'pointer',
                  flexShrink: 0,
                }}
              >
                {playing ? <Pause size={13} weight="fill" /> : <Play size={13} weight="fill" />}
              </button>
              <div style={{ flex: 1, height: 5, borderRadius: 99, background: 'var(--border-strong)', overflow: 'hidden' }}>
                <div style={{ width: `${(videoProgress * 100).toFixed(1)}%`, height: '100%', background: '#FF4F04' }} />
              </div>
              <span style={{ fontSize: 12, fontWeight: 700, color: 'var(--ink-secondary)', minWidth: 32, textAlign: 'right', fontVariantNumeric: 'tabular-nums' }}>
                0:0{Math.min(4, Math.floor(videoProgress * 5))}
              </span>
            </div>
          </div>
        )}
      </div>

      {/* Download / Share Sheet */}
      {exportMenu && (
        <div
          onClick={() => setExportMenu(null)}
          style={{
            position: 'fixed',
            inset: 0,
            zIndex: 1450,
            background: isLight ? 'rgba(0,0,0,0.42)' : 'rgba(0,0,0,0.62)',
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
              background: 'var(--sheet-bg)',
              border: '1px solid var(--border-hairline)',
              borderRadius: 22,
              padding: 14,
              display: 'flex',
              flexDirection: 'column',
              gap: 6,
            }}
          >
            <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', padding: '4px 6px 8px' }}>
              <span style={{ fontSize: 15, fontWeight: 800, color: 'var(--ink-primary)', letterSpacing: '-0.02em' }}>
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
                  background: 'var(--bg-input)',
                  border: 'none',
                  color: 'var(--ink-primary)',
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
                <button type="button" role="menuitem" onClick={() => void handleDownload('png')} style={sheetBtnStyle(isLight)}>
                  <span style={sheetIconWrap(true, isLight)}><ImageIcon size={19} weight="bold" /></span>
                  <div style={{ minWidth: 0, flex: 1 }}>
                    <div style={{ fontSize: 14.5, fontWeight: 700 }}>Image (PNG)</div>
                    <div style={{ fontSize: 12, color: 'var(--ink-secondary)', marginTop: 1 }}>Save pass as image</div>
                  </div>
                </button>
                <button type="button" role="menuitem" onClick={() => void handleDownload('video')} style={sheetBtnStyle(isLight)}>
                  <span style={sheetIconWrap(false, isLight)}><VideoCamera size={19} weight="bold" /></span>
                  <div style={{ minWidth: 0, flex: 1 }}>
                    <div style={{ fontSize: 14.5, fontWeight: 700 }}>Video</div>
                    <div style={{ fontSize: 12, color: 'var(--ink-secondary)', marginTop: 1 }}>Animated motion pass</div>
                  </div>
                </button>
                <button type="button" role="menuitem" onClick={() => void handleDownload('pdf')} style={sheetBtnStyle(isLight)}>
                  <span style={sheetIconWrap(false, isLight)}><FilePdf size={19} weight="bold" /></span>
                  <div style={{ minWidth: 0, flex: 1 }}>
                    <div style={{ fontSize: 14.5, fontWeight: 700 }}>PDF Document</div>
                    <div style={{ fontSize: 12, color: 'var(--ink-secondary)', marginTop: 1 }}>Print &amp; share-ready PDF</div>
                  </div>
                </button>
              </>
            ) : (
              <>
                <button type="button" role="menuitem" onClick={() => void handleShareFormat('png')} style={sheetBtnStyle(isLight)}>
                  <span style={sheetIconWrap(true, isLight)}><ImageIcon size={19} weight="bold" /></span>
                  <div style={{ minWidth: 0, flex: 1 }}>
                    <div style={{ fontSize: 14.5, fontWeight: 700 }}>Share as Image (PNG)</div>
                    <div style={{ fontSize: 12, color: 'var(--ink-secondary)', marginTop: 1 }}>Best for socials &amp; chats</div>
                  </div>
                </button>
                <button type="button" role="menuitem" onClick={() => void handleShareFormat('video')} style={sheetBtnStyle(isLight)}>
                  <span style={sheetIconWrap(false, isLight)}><VideoCamera size={19} weight="bold" /></span>
                  <div style={{ minWidth: 0, flex: 1 }}>
                    <div style={{ fontSize: 14.5, fontWeight: 700 }}>Share as Video</div>
                    <div style={{ fontSize: 12, color: 'var(--ink-secondary)', marginTop: 1 }}>Smooth looping card video</div>
                  </div>
                </button>
                <button type="button" role="menuitem" onClick={() => void handleShareFormat('pdf')} style={sheetBtnStyle(isLight)}>
                  <span style={sheetIconWrap(false, isLight)}><FilePdf size={19} weight="bold" /></span>
                  <div style={{ minWidth: 0, flex: 1 }}>
                    <div style={{ fontSize: 14.5, fontWeight: 700 }}>Share as PDF</div>
                    <div style={{ fontSize: 12, color: 'var(--ink-secondary)', marginTop: 1 }}>Send as printable document</div>
                  </div>
                </button>
                <button type="button" role="menuitem" onClick={() => void handleShareLink()} style={sheetBtnStyle(isLight)}>
                  <span style={sheetIconWrap(false, isLight)}><LinkSimple size={19} weight="bold" /></span>
                  <div style={{ minWidth: 0, flex: 1 }}>
                    <div style={{ fontSize: 14.5, fontWeight: 700 }}>Share Profile Link</div>
                    <div style={{ fontSize: 12, color: 'var(--ink-secondary)', marginTop: 1 }}>{shareUrl.replace(/^https?:\/\//, '')}</div>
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

const sheetBtnStyle = (isLight: boolean) =>
  ({
    display: 'flex',
    alignItems: 'center',
    gap: 12,
    width: '100%',
    padding: '12px 12px',
    borderRadius: 14,
    border: '1px solid var(--border-hairline)',
    background: isLight ? 'var(--bg-canvas)' : 'var(--bg-input)',
    color: 'var(--ink-primary)',
    textAlign: 'left',
    cursor: 'pointer',
  }) as const;

const sheetIconWrap = (accent: boolean, isLight: boolean) =>
  ({
    width: 38,
    height: 38,
    borderRadius: 11,
    background: accent ? 'rgba(255,79,4,0.14)' : isLight ? 'var(--bg-input)' : 'rgba(255,255,255,0.08)',
    color: accent ? '#FF4F04' : 'var(--ink-primary)',
    display: 'inline-flex',
    alignItems: 'center',
    justifyContent: 'center',
    flexShrink: 0,
  }) as const;
