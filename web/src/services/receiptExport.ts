import type { CashLedgerEntry } from '../types';

export interface KruzReceiptData {
  id: string;
  reference: string;
  entryType: string;
  status: string;
  amountKobo: number;
  title: string;
  subtitle: string;
  note?: string;
  createdAtIso?: string;
  availableAtIso?: string;
  channelLabel?: string;
}

export function receiptTypeLabel(entryType: string): string {
  switch (entryType) {
    case 'wallet_deposit':
      return 'Wallet Deposit';
    case 'p2p_sent':
      return 'Money Sent';
    case 'p2p_received':
      return 'Money Received';
    case 'creator_tip':
      return 'Creator Tip Received';
    case 'tip_sent':
      return 'Creator Tip Sent';
    case 'subscription_earned':
      return 'Subscription Earned';
    case 'subscription_sent':
      return 'Creator Subscription';
    case 'content_reward':
      return 'Content Reward';
    default:
      return entryType.startsWith('withdrawal') ? 'Bank Withdrawal' : 'Wallet Transaction';
  }
}

export function receiptStatusLabel(status: string): string {
  const s = (status || '').toLowerCase();
  if (['available', 'completed', 'success', 'paid', 'settled'].includes(s)) return 'Completed';
  if (['pending', 'processing'].includes(s)) return 'Pending';
  if (['failed', 'rejected', 'reversed'].includes(s)) return 'Failed';
  return s ? s.charAt(0).toUpperCase() + s.slice(1) : 'Completed';
}

export function formatReceiptNgn(kobo: number): string {
  const abs = Math.abs(kobo) / 100;
  const sign = kobo < 0 ? '-' : '+';
  return `${sign}₦${abs.toLocaleString('en-US', { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;
}

export function formatReceiptDate(iso?: string): string {
  if (!iso) return '';
  const dt = new Date(iso);
  if (Number.isNaN(dt.getTime())) return iso.slice(0, 19).replace('T', ' ');
  const datePart = dt.toLocaleDateString('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
  const timePart = dt.toLocaleTimeString('en-US', { hour: 'numeric', minute: '2-digit' });
  return `${datePart} · ${timePart}`;
}

export function ledgerEntryToReceipt(entry: CashLedgerEntry): KruzReceiptData {
  const meta = entry.metadata || {};
  const srcRef = entry.source_ref || '';
  const cleanRef =
    String(meta.reference || '').trim() ||
    (srcRef.includes(':') ? srcRef.split(':').slice(1).join(':') : srcRef) ||
    entry.id.slice(0, 12);

  let channelLabel = '';
  if (entry.entry_type === 'wallet_deposit') channelLabel = 'Bank Transfer / USSD';
  else if (entry.entry_type === 'p2p_sent' || entry.entry_type === 'p2p_received') channelLabel = 'Kruz Cash Wallet';
  else if (entry.entry_type.startsWith('withdrawal')) channelLabel = 'Nigerian Bank Transfer';
  else if (entry.entry_type === 'creator_tip' || entry.entry_type === 'tip_sent') channelLabel = 'Kruz Creator Tips';
  else if (entry.entry_type.startsWith('subscription')) channelLabel = 'Kruz Subscriptions';
  else if (entry.entry_type === 'content_reward') channelLabel = 'Content Rewards Pool';

  return {
    id: entry.id,
    reference: cleanRef,
    entryType: entry.entry_type,
    status: entry.status,
    amountKobo: entry.amount_kobo,
    title: entry.title,
    subtitle: entry.subtitle || '',
    note: String(meta.note || '').trim(),
    createdAtIso: entry.created_at,
    availableAtIso: entry.available_at,
    channelLabel,
  };
}

function safeFileSlug(ref: string): string {
  const clean = (ref || '').replace(/[^A-Za-z0-9_-]/g, '').slice(0, 28);
  return clean || String(Date.now());
}

export function buildReceiptRows(data: KruzReceiptData): Array<[string, string]> {
  const rows: Array<[string, string]> = [];
  if (data.title) rows.push(['Description', data.title]);
  if (data.subtitle) rows.push(['Details', data.subtitle]);
  if (data.note && data.note.toLowerCase() !== data.subtitle.toLowerCase()) rows.push(['Note', data.note]);
  if (data.channelLabel) rows.push(['Channel', data.channelLabel]);
  const dt = formatReceiptDate(data.createdAtIso);
  if (dt) rows.push(['Date & Time', dt]);
  const s = (data.status || '').toLowerCase();
  if (s === 'pending' || s === 'processing') {
    const clears = formatReceiptDate(data.availableAtIso);
    rows.push(['Settlement', clears ? `Clears ${clears}` : 'Pending hold']);
  } else if (s === 'failed' || s === 'rejected' || s === 'reversed') {
    rows.push(['Settlement', 'Reversed / Failed']);
  } else {
    rows.push(['Settlement', 'Available now']);
  }
  const ref = data.reference || data.id.slice(0, 12);
  if (ref) rows.push(['Reference', ref]);
  return rows;
}

function roundRectPath(ctx: CanvasRenderingContext2D, x: number, y: number, w: number, h: number, r: number) {
  ctx.beginPath();
  ctx.moveTo(x + r, y);
  ctx.lineTo(x + w - r, y);
  ctx.quadraticCurveTo(x + w, y, x + w, y + r);
  ctx.lineTo(x + w, y + h - r);
  ctx.quadraticCurveTo(x + w, y + h, x + w - r, y + h);
  ctx.lineTo(x + r, y + h);
  ctx.quadraticCurveTo(x, y + h, x, y + h - r);
  ctx.lineTo(x, y + r);
  ctx.quadraticCurveTo(x, y, x + r, y);
  ctx.closePath();
}

function wrapLines(ctx: CanvasRenderingContext2D, text: string, maxWidth: number): string[] {
  const words = text.split(/\s+/);
  const lines: string[] = [];
  let cur = '';
  for (const w of words) {
    const next = cur ? `${cur} ${w}` : w;
    if (ctx.measureText(next).width <= maxWidth) {
      cur = next;
    } else {
      if (cur) lines.push(cur);
      if (ctx.measureText(w).width > maxWidth) {
        // Hard-break long unbroken reference strings cleanly
        let chunk = '';
        for (const ch of w) {
          if (ctx.measureText(chunk + ch).width > maxWidth && chunk) {
            lines.push(chunk);
            chunk = ch;
          } else {
            chunk += ch;
          }
        }
        cur = chunk;
      } else {
        cur = w;
      }
    }
  }
  if (cur) lines.push(cur);
  return lines.slice(0, 2);
}

function drawKruzLogoCanvas(ctx: CanvasRenderingContext2D, left: number, top: number, size: number) {
  const s = size / 100;
  ctx.save();
  ctx.translate(left, top);
  ctx.scale(s, s);
  ctx.fillStyle = '#FF5A36';
  ctx.beginPath();
  ctx.moveTo(44.8, 18.8);
  ctx.quadraticCurveTo(50, 10, 55.2, 18.8);
  ctx.lineTo(89.2, 78.6);
  ctx.quadraticCurveTo(94.2, 87.3, 84.2, 87.3);
  ctx.lineTo(15.8, 87.3);
  ctx.quadraticCurveTo(5.8, 87.3, 10.8, 78.6);
  ctx.closePath();
  ctx.fill();

  ctx.fillStyle = '#FFFFFF';
  ctx.save();
  ctx.translate(42.2, 43.2);
  ctx.rotate((23 * Math.PI) / 180);
  roundRectPath(ctx, -2.8, -6.4, 5.6, 12.8, 2.8);
  ctx.fill();
  ctx.restore();

  ctx.save();
  ctx.translate(57.8, 43.2);
  ctx.rotate((-23 * Math.PI) / 180);
  roundRectPath(ctx, -2.8, -6.4, 5.6, 12.8, 2.8);
  ctx.fill();
  ctx.restore();

  ctx.restore();
}

export function renderReceiptCanvas(data: KruzReceiptData): HTMLCanvasElement {
  const W = 1080;
  const H = 1520;
  const canvas = document.createElement('canvas');
  canvas.width = W;
  canvas.height = H;
  const ctx = canvas.getContext('2d');
  if (!ctx) return canvas;

  const s = (data.status || '').toLowerCase();
  const isPending = s === 'pending' || s === 'processing';
  const isFailed = s === 'failed' || s === 'rejected' || s === 'reversed';

  const statusBg = isFailed ? '#FEE2E2' : isPending ? '#FFF0EC' : '#E6F7EF';
  const statusInk = isFailed ? '#DC2626' : isPending ? '#FF5A36' : '#10B981';
  const amountColor = isFailed ? '#DC2626' : data.amountKobo >= 0 && !isPending ? '#10B981' : '#121216';

  ctx.fillStyle = '#F5F5F7';
  ctx.fillRect(0, 0, W, H);

  const cardX = 72;
  const cardY = 76;
  const cardW = W - 144;
  const cardH = H - 152;
  const cardR = 40;

  // Card fill + bottom accent stripe
  ctx.save();
  roundRectPath(ctx, cardX, cardY, cardW, cardH, cardR);
  ctx.fillStyle = '#FFFFFF';
  ctx.fill();
  ctx.clip();
  ctx.fillStyle = '#FF5A36';
  ctx.fillRect(cardX, cardY + cardH - 12, cardW, 12);
  ctx.restore();

  roundRectPath(ctx, cardX, cardY, cardW, cardH, cardR);
  ctx.strokeStyle = '#E6E6EC';
  ctx.lineWidth = 2;
  ctx.stroke();

  const innerL = cardX + 64;
  const innerR = cardX + cardW - 64;
  const innerW = innerR - innerL;
  let y = cardY + 66;

  // Header: Kruz triangle + Kruz Pay | RECEIPT
  drawKruzLogoCanvas(ctx, innerL, y, 54);
  ctx.fillStyle = '#121216';
  ctx.font = '800 40px -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif';
  ctx.textAlign = 'left';
  ctx.textBaseline = 'middle';
  ctx.fillText('Kruz Pay', innerL + 72, y + 29);

  const tag = 'RECEIPT';
  ctx.font = '700 22px -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif';
  const tagW = ctx.measureText(tag).width + 48;
  roundRectPath(ctx, innerR - tagW, y + 6, tagW, 44, 22);
  ctx.fillStyle = '#F4F4F7';
  ctx.fill();
  ctx.fillStyle = '#5A5A66';
  ctx.textAlign = 'center';
  ctx.fillText(tag, innerR - tagW / 2, y + 28);

  y += 118;
  ctx.strokeStyle = '#E6E6EC';
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(innerL, y);
  ctx.lineTo(innerR, y);
  ctx.stroke();
  y += 70;

  // Status pill
  const statusLabel = receiptStatusLabel(data.status);
  ctx.font = '700 26px -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif';
  const sTextW = ctx.measureText(statusLabel).width;
  const sPillW = sTextW + 56 + 14 + 12;
  const sPillX = (W - sPillW) / 2;
  roundRectPath(ctx, sPillX, y, sPillW, 52, 26);
  ctx.fillStyle = statusBg;
  ctx.fill();
  ctx.fillStyle = statusInk;
  ctx.beginPath();
  ctx.arc(sPillX + 28 + 7, y + 26, 7, 0, Math.PI * 2);
  ctx.fill();
  ctx.textAlign = 'left';
  ctx.textBaseline = 'middle';
  ctx.fillText(statusLabel, sPillX + 28 + 14 + 12, y + 27);
  y += 108;

  // Hero amount
  const amtText = formatReceiptNgn(data.amountKobo);
  let amtPx = 86;
  ctx.font = `800 ${amtPx}px -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif`;
  while (ctx.measureText(amtText).width > innerW - 16 && amtPx > 44) {
    amtPx -= 4;
    ctx.font = `800 ${amtPx}px -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif`;
  }
  ctx.fillStyle = amountColor;
  ctx.textAlign = 'center';
  ctx.textBaseline = 'top';
  ctx.fillText(amtText, W / 2, y);
  y += amtPx + 24;

  // Type label
  ctx.fillStyle = '#5A5A66';
  ctx.font = '500 31px -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif';
  ctx.fillText(receiptTypeLabel(data.entryType), W / 2, y);
  y += 96;

  // Notched dashed tear divider
  const notchR = 20;
  ctx.fillStyle = '#F5F5F7';
  ctx.beginPath();
  ctx.arc(cardX, y, notchR, 0, Math.PI * 2);
  ctx.fill();
  ctx.beginPath();
  ctx.arc(cardX + cardW, y, notchR, 0, Math.PI * 2);
  ctx.fill();
  ctx.strokeStyle = '#E6E6EC';
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.arc(cardX, y, notchR, -Math.PI / 2, Math.PI / 2);
  ctx.stroke();
  ctx.beginPath();
  ctx.arc(cardX + cardW, y, notchR, Math.PI / 2, (3 * Math.PI) / 2);
  ctx.stroke();

  ctx.save();
  ctx.strokeStyle = '#DDDDE5';
  ctx.lineWidth = 2.5;
  ctx.setLineDash([12, 10]);
  ctx.beginPath();
  ctx.moveTo(cardX + notchR + 18, y);
  ctx.lineTo(cardX + cardW - notchR - 18, y);
  ctx.stroke();
  ctx.restore();
  y += 58;

  // Key-value rows
  const rows = buildReceiptRows(data);
  const maxValW = innerW * 0.62;
  rows.forEach(([label, value], idx) => {
    if (y > cardY + cardH - 160) return;
    ctx.textAlign = 'left';
    ctx.textBaseline = 'top';
    ctx.fillStyle = '#7B7B88';
    ctx.font = '500 27px -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif';
    ctx.fillText(label, innerL, y);

    const isRef = label === 'Reference';
    ctx.font = isRef
      ? '700 23px ui-monospace, SFMono-Regular, Menlo, monospace'
      : '700 27px -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif';
    ctx.fillStyle = '#121216';
    ctx.textAlign = 'right';
    const lines = wrapLines(ctx, value, maxValW);
    const lineH = isRef ? 32 : 36;
    lines.forEach((ln, li) => {
      ctx.fillText(ln, innerR, y + li * lineH);
    });
    const rowH = Math.max(36, lines.length * lineH);
    y += rowH + 26;

    if (idx < rows.length - 1) {
      ctx.strokeStyle = '#F0F0F4';
      ctx.lineWidth = 1.5;
      ctx.beginPath();
      ctx.moveTo(innerL, y);
      ctx.lineTo(innerR, y);
      ctx.stroke();
      y += 26;
    }
  });

  // Footer
  ctx.textAlign = 'center';
  ctx.textBaseline = 'middle';
  ctx.fillStyle = '#7B7B88';
  ctx.font = '500 23px -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif';
  ctx.fillText('Verified digital receipt  ·  kruzsocial.xyz', W / 2, cardY + cardH - 76);

  return canvas;
}

function triggerBlobDownload(blob: Blob, filename: string) {
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  document.body.appendChild(a);
  a.click();
  document.body.removeChild(a);
  window.setTimeout(() => URL.revokeObjectURL(url), 1500);
}

export async function downloadReceiptPng(data: KruzReceiptData): Promise<void> {
  const canvas = renderReceiptCanvas(data);
  const blob = await new Promise<Blob>((resolve, reject) => {
    canvas.toBlob((b) => (b ? resolve(b) : reject(new Error('Could not generate PNG receipt'))), 'image/png');
  });
  triggerBlobDownload(blob, `kruz-receipt-${safeFileSlug(data.reference)}.png`);
}

function dataUrlToBytes(dataUrl: string): Uint8Array {
  const b64 = dataUrl.split(',')[1] || '';
  const bin = atob(b64);
  const bytes = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i += 1) bytes[i] = bin.charCodeAt(i);
  return bytes;
}

/** Wraps the high-DPI receipt JPEG into a valid standalone PDF 1.4 file with zero external deps. */
export async function downloadReceiptPdf(data: KruzReceiptData): Promise<void> {
  const canvas = renderReceiptCanvas(data);
  const jpegUrl = canvas.toDataURL('image/jpeg', 0.96);
  const imgBytes = dataUrlToBytes(jpegUrl);
  const imgW = canvas.width;
  const imgH = canvas.height;
  const pageW = 420;
  const pageH = 591;

  const enc = new TextEncoder();
  const chunks: Uint8Array[] = [];
  const offsets: number[] = [0];
  let cursor = 0;

  const pushStr = (s: string) => {
    const b = enc.encode(s);
    chunks.push(b);
    cursor += b.length;
  };
  const pushBytes = (b: Uint8Array) => {
    chunks.push(b);
    cursor += b.length;
  };
  const startObj = (num: number) => {
    offsets[num] = cursor;
    pushStr(`${num} 0 obj\n`);
  };
  const endObj = () => pushStr('\nendobj\n');

  pushStr('%PDF-1.4\n%\xE2\xE3\xCF\xD3\n');

  startObj(1);
  pushStr('<< /Type /Catalog /Pages 2 0 R >>');
  endObj();

  startObj(2);
  pushStr('<< /Type /Pages /Kids [3 0 R] /Count 1 >>');
  endObj();

  startObj(3);
  pushStr(`<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${pageW} ${pageH}] /Resources << /XObject << /Im0 4 0 R >> >> /Contents 5 0 R >>`);
  endObj();

  startObj(4);
  pushStr(`<< /Type /XObject /Subtype /Image /Width ${imgW} /Height ${imgH} /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${imgBytes.length} >>\nstream\n`);
  pushBytes(imgBytes);
  pushStr('\nendstream');
  endObj();

  const contentStream = `q\n${pageW} 0 0 ${pageH} 0 0 cm\n/Im0 Do\nQ\n`;
  startObj(5);
  pushStr(`<< /Length ${enc.encode(contentStream).length} >>\nstream\n${contentStream}endstream`);
  endObj();

  const xrefOffset = cursor;
  pushStr(`xref\n0 6\n`);
  pushStr('0000000000 65535 f \n');
  for (let i = 1; i <= 5; i += 1) {
    pushStr(`${String(offsets[i]).padStart(10, '0')} 00000 n \n`);
  }
  pushStr(`trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n${xrefOffset}\n%%EOF\n`);

  const totalLen = chunks.reduce((sum, c) => sum + c.length, 0);
  const out = new Uint8Array(totalLen);
  let pos = 0;
  for (const c of chunks) {
    out.set(c, pos);
    pos += c.length;
  }

  const blob = new Blob([out], { type: 'application/pdf' });
  triggerBlobDownload(blob, `kruz-receipt-${safeFileSlug(data.reference)}.pdf`);
}
