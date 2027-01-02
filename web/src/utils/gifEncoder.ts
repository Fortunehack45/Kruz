/**
 * Pure TypeScript GIF89a + LZW animated GIF encoder for Kruz Motion Emoji Studio.
 * Encodes 128x128 looping animated GIFs from any static image using Discord-style motion presets.
 */

export type EmojiMotionPreset = 'static' | 'bounce' | 'spin' | 'shake' | 'wiggle' | 'pulse' | 'party';

export const EMOJI_MOTION_PRESETS: Array<{ id: EmojiMotionPreset; label: string }> = [
  { id: 'static', label: 'Static' },
  { id: 'bounce', label: 'Bounce' },
  { id: 'spin', label: 'Spin' },
  { id: 'shake', label: 'Shake' },
  { id: 'wiggle', label: 'Wiggle' },
  { id: 'pulse', label: 'Pulse' },
  { id: 'party', label: 'Party' },
];

class ByteWriter {
  bytes: number[] = [];
  writeByte(b: number) { this.bytes.push(b & 0xff); }
  writeU16(v: number) { this.bytes.push(v & 0xff, (v >> 8) & 0xff); }
  writeStr(s: string) { for (let i = 0; i < s.length; i++) this.bytes.push(s.charCodeAt(i) & 0xff); }
  writeBytes(arr: Uint8Array | number[]) { for (let i = 0; i < arr.length; i++) this.bytes.push(arr[i] & 0xff); }
  toUint8Array() { return new Uint8Array(this.bytes); }
}

// 3-3-2 RGB quantized palette (255 opaque colors + index 255 reserved for transparency)
function buildPalette(): Uint8Array {
  const pal = new Uint8Array(256 * 3);
  for (let i = 0; i < 255; i++) {
    const r = ((i >> 5) & 0x07) * 36;
    const g = ((i >> 2) & 0x07) * 36;
    const b = (i & 0x03) * 85;
    pal[i * 3] = Math.min(255, r);
    pal[i * 3 + 1] = Math.min(255, g);
    pal[i * 3 + 2] = Math.min(255, b);
  }
  return pal;
}

function quantizeFrame(img: ImageData): Uint8Array {
  const out = new Uint8Array(img.width * img.height);
  const d = img.data;
  for (let i = 0, p = 0; i < out.length; i++, p += 4) {
    if (d[p + 3] < 96) {
      out[i] = 255; // transparent index
      continue;
    }
    const r = (d[p] >> 5) & 0x07;
    const g = (d[p + 1] >> 5) & 0x07;
    const b = (d[p + 2] >> 6) & 0x03;
    const idx = (r << 5) | (g << 2) | b;
    out[i] = idx === 255 ? 254 : idx;
  }
  return out;
}

function lzwEncode(indices: Uint8Array, minCodeSize = 8): Uint8Array {
  const clearCode = 1 << minCodeSize;
  const endCode = clearCode + 1;
  let codeSize = minCodeSize + 1;
  let nextCode = endCode + 1;
  let table = new Map<number, number>();

  const out: number[] = [];
  let bitBuf = 0;
  let bitCount = 0;

  const emit = (code: number) => {
    bitBuf |= code << bitCount;
    bitCount += codeSize;
    while (bitCount >= 8) {
      out.push(bitBuf & 0xff);
      bitBuf >>= 8;
      bitCount -= 8;
    }
  };

  const resetTable = () => {
    table = new Map<number, number>();
    codeSize = minCodeSize + 1;
    nextCode = endCode + 1;
  };

  emit(clearCode);
  let prefix = indices[0];
  for (let i = 1; i < indices.length; i++) {
    const k = indices[i];
    const key = (prefix << 12) | k;
    const hit = table.get(key);
    if (hit !== undefined) {
      prefix = hit;
    } else {
      emit(prefix);
      if (nextCode < 4096) {
        table.set(key, nextCode++);
        if (nextCode > (1 << codeSize) && codeSize < 12) {
          codeSize++;
        }
      } else {
        emit(clearCode);
        resetTable();
      }
      prefix = k;
    }
  }
  emit(prefix);
  emit(endCode);
  if (bitCount > 0) out.push(bitBuf & 0xff);
  return new Uint8Array(out);
}

export function encodeAnimatedGif(frames: ImageData[], delayCs = 7): Blob {
  if (!frames.length) throw new Error('No frames to encode');
  const w = frames[0].width;
  const h = frames[0].height;
  const writer = new ByteWriter();
  const pal = buildPalette();

  // Header + Logical Screen Descriptor
  writer.writeStr('GIF89a');
  writer.writeU16(w);
  writer.writeU16(h);
  writer.writeByte(0xf7); // GCT flag, color res 8, 256 colors
  writer.writeByte(255);  // bg color index (transparent)
  writer.writeByte(0);    // pixel aspect ratio
  writer.writeBytes(pal);

  // Netscape 2.0 infinite loop extension
  writer.writeByte(0x21);
  writer.writeByte(0xff);
  writer.writeByte(0x0b);
  writer.writeStr('NETSCAPE2.0');
  writer.writeByte(0x03);
  writer.writeByte(0x01);
  writer.writeU16(0); // loop forever
  writer.writeByte(0x00);

  for (const frame of frames) {
    // Graphic Control Extension (transparent + restore to bg)
    writer.writeByte(0x21);
    writer.writeByte(0xf9);
    writer.writeByte(0x04);
    writer.writeByte(0x09); // disposal=2 (restore bg), transparency flag=1
    writer.writeU16(delayCs);
    writer.writeByte(255);  // transparent index
    writer.writeByte(0x00);

    // Image Descriptor
    writer.writeByte(0x2c);
    writer.writeU16(0);
    writer.writeU16(0);
    writer.writeU16(w);
    writer.writeU16(h);
    writer.writeByte(0x00);

    // LZW Image Data
    writer.writeByte(8);
    const compressed = lzwEncode(quantizeFrame(frame), 8);
    for (let i = 0; i < compressed.length; i += 255) {
      const chunk = compressed.subarray(i, Math.min(compressed.length, i + 255));
      writer.writeByte(chunk.length);
      writer.writeBytes(chunk);
    }
    writer.writeByte(0x00);
  }

  writer.writeByte(0x3b); // Trailer
  return new Blob([writer.toUint8Array()], { type: 'image/gif' });
}

export function drawMotionFrame(
  ctx: CanvasRenderingContext2D,
  img: CanvasImageSource,
  srcW: number,
  srcH: number,
  motion: EmojiMotionPreset,
  t: number, // 0..1
  size: number,
) {
  ctx.clearRect(0, 0, size, size);
  const cx = size / 2;
  const cy = size / 2;
  let tx = 0;
  let ty = 0;
  let rot = 0;
  let sx = 1;
  let sy = 1;
  let hueFilter = 'none';
  const phase = t * Math.PI * 2;

  switch (motion) {
    case 'bounce': {
      const b = Math.abs(Math.sin(phase));
      ty = size * 0.08 - b * size * 0.16;
      const squash = b < 0.15 ? 1.12 : 1.0;
      sx = squash;
      sy = b < 0.15 ? 0.88 : 1.0;
      break;
    }
    case 'spin': {
      rot = phase;
      break;
    }
    case 'shake': {
      tx = Math.sin(phase * 3) * size * 0.08;
      ty = Math.cos(phase * 2) * size * 0.04;
      rot = Math.sin(phase * 3) * 0.12;
      break;
    }
    case 'wiggle': {
      rot = Math.sin(phase) * 0.34;
      break;
    }
    case 'pulse': {
      const s = 0.86 + Math.sin(phase) * 0.14;
      sx = s;
      sy = s;
      break;
    }
    case 'party': {
      tx = Math.sin(phase) * size * 0.07;
      ty = Math.abs(Math.cos(phase)) * -size * 0.08;
      rot = Math.sin(phase) * 0.25;
      hueFilter = `hue-rotate(${Math.round(t * 360)}deg) saturate(1.45)`;
      break;
    }
    default:
      break;
  }

  // Fit inside 84% square for motion headroom (100% for static)
  const padScale = motion === 'static' ? 0.96 : 0.78;
  const maxDim = size * padScale;
  const ratio = Math.min(maxDim / Math.max(1, srcW), maxDim / Math.max(1, srcH));
  const dw = srcW * ratio;
  const dh = srcH * ratio;

  ctx.save();
  ctx.filter = hueFilter;
  ctx.translate(cx + tx, cy + ty);
  ctx.rotate(rot);
  ctx.scale(sx, sy);
  ctx.drawImage(img, -dw / 2, -dh / 2, dw, dh);
  ctx.restore();
}

export async function renderMotionEmojiBlob(
  img: HTMLImageElement,
  motion: EmojiMotionPreset,
  size = 128,
): Promise<{ blob: Blob; isAnimated: boolean; format: 'png' | 'gif' }> {
  const canvas = document.createElement('canvas');
  canvas.width = size;
  canvas.height = size;
  const ctx = canvas.getContext('2d', { willReadFrequently: true });
  if (!ctx) throw new Error('Canvas unavailable');

  const srcW = img.naturalWidth || img.width || size;
  const srcH = img.naturalHeight || img.height || size;

  if (motion === 'static') {
    drawMotionFrame(ctx, img, srcW, srcH, 'static', 0, size);
    const blob = await new Promise<Blob>((resolve, reject) => {
      canvas.toBlob((b) => (b ? resolve(b) : reject(new Error('PNG export failed'))), 'image/png');
    });
    return { blob, isAnimated: false, format: 'png' };
  }

  const frameCount = motion === 'party' || motion === 'spin' ? 14 : 12;
  const delayCs = motion === 'shake' ? 5 : 7;
  const frames: ImageData[] = [];
  for (let i = 0; i < frameCount; i++) {
    drawMotionFrame(ctx, img, srcW, srcH, motion, i / frameCount, size);
    frames.push(ctx.getImageData(0, 0, size, size));
  }
  const blob = encodeAnimatedGif(frames, delayCs);
  return { blob, isAnimated: true, format: 'gif' };
}
