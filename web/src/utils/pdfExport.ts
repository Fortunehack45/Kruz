/**
 * Pure zero-dependency single-page PDF 1.4 builder from JPEG bytes.
 * Uses raw Uint8Array chunk concatenation so binary JPEG streams are never corrupted.
 */

const PDF_BINARY_HEADER = new Uint8Array([0x25, 0xe2, 0xe3, 0xcf, 0xd3, 0x0a]);
const textEncoder = new TextEncoder();

function encodeAscii(str: string): Uint8Array {
  return textEncoder.encode(str);
}

function concatBytes(chunks: Uint8Array[]): Uint8Array {
  let total = 0;
  for (const chunk of chunks) total += chunk.length;
  const out = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) {
    out.set(chunk, offset);
    offset += chunk.length;
  }
  return out;
}

function padOffset(offset: number): string {
  return String(offset).padStart(10, '0');
}

export function buildSinglePagePdfFromJpeg(
  jpegBytes: Uint8Array,
  pixelWidth: number,
  pixelHeight: number,
  pageWidthPt?: number,
  pageHeightPt?: number,
): Uint8Array {
  const safePixelW = Math.max(1, Math.round(pixelWidth));
  const safePixelH = Math.max(1, Math.round(pixelHeight));
  const pageW = Math.max(1, Math.round(pageWidthPt ?? safePixelW / 2));
  const pageH = Math.max(1, Math.round(pageHeightPt ?? safePixelH / 2));

  const chunks: Uint8Array[] = [];
  let cursor = 0;
  const push = (bytes: Uint8Array) => {
    chunks.push(bytes);
    cursor += bytes.length;
  };
  const pushStr = (s: string) => push(encodeAscii(s));

  const offsets: number[] = [0];

  // Header + binary comment marker
  pushStr('%PDF-1.4\n');
  push(PDF_BINARY_HEADER);

  // Object 1: Catalog
  offsets.push(cursor);
  pushStr('1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n');

  // Object 2: Pages
  offsets.push(cursor);
  pushStr('2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n');

  // Object 3: Page
  offsets.push(cursor);
  pushStr(
    `3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${pageW} ${pageH}] ` +
      `/Resources << /XObject << /Im0 4 0 R >> >> /Contents 5 0 R >>\nendobj\n`,
  );

  // Object 4: Image XObject (raw JPEG stream, DCTDecode)
  offsets.push(cursor);
  pushStr(
    `4 0 obj\n<< /Type /XObject /Subtype /Image /Width ${safePixelW} /Height ${safePixelH} ` +
      `/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpegBytes.length} >>\nstream\n`,
  );
  push(jpegBytes);
  pushStr('\nendstream\nendobj\n');

  // Object 5: Page content stream drawing /Im0 full-bleed
  const contentStream = `q\n${pageW} 0 0 ${pageH} 0 0 cm\n/Im0 Do\nQ\n`;
  const contentBytes = encodeAscii(contentStream);
  offsets.push(cursor);
  pushStr(`5 0 obj\n<< /Length ${contentBytes.length} >>\nstream\n`);
  push(contentBytes);
  pushStr('endstream\nendobj\n');

  // Cross-reference table
  const xrefOffset = cursor;
  pushStr(`xref\n0 ${offsets.length}\n`);
  pushStr('0000000000 65535 f \n');
  for (let i = 1; i < offsets.length; i += 1) {
    pushStr(`${padOffset(offsets[i])} 00000 n \n`);
  }

  pushStr(`trailer\n<< /Size ${offsets.length} /Root 1 0 R >>\nstartxref\n${xrefOffset}\n%%EOF\n`);

  return concatBytes(chunks);
}

function decodeDataUrlToBytes(dataUrl: string): Uint8Array {
  const commaIdx = dataUrl.indexOf(',');
  const base64 = commaIdx >= 0 ? dataUrl.slice(commaIdx + 1) : dataUrl;
  const binary = atob(base64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

export async function canvasToPdfBlob(canvas: HTMLCanvasElement, quality = 0.96): Promise<Blob> {
  const jpegBlob = await new Promise<Blob | null>((resolve) => {
    if (typeof canvas.toBlob === 'function') {
      canvas.toBlob((blob) => resolve(blob), 'image/jpeg', quality);
    } else {
      resolve(null);
    }
  });

  const jpegBytes = jpegBlob
    ? new Uint8Array(await jpegBlob.arrayBuffer())
    : decodeDataUrlToBytes(canvas.toDataURL('image/jpeg', quality));

  const pdfBytes = buildSinglePagePdfFromJpeg(jpegBytes, canvas.width, canvas.height);
  return new Blob([pdfBytes.slice().buffer], { type: 'application/pdf' });
}
