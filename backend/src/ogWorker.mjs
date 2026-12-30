import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { parentPort } from 'node:worker_threads';
import { Resvg } from '@resvg/resvg-js';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const FONTS_DIR = path.resolve(__dirname, '../fonts');

const FONT_FILES = [
  path.join(FONTS_DIR, 'inter_regular.ttf'),
  path.join(FONTS_DIR, 'inter_medium.ttf'),
  path.join(FONTS_DIR, 'inter_semibold.ttf'),
  path.join(FONTS_DIR, 'inter_bold.ttf'),
  path.join(FONTS_DIR, 'inter_extrabold.ttf'),
].filter((p) => fs.existsSync(p));

if (parentPort) {
  parentPort.on('message', (msg) => {
    const id = msg?.id;
    try {
      const resvg = new Resvg(String(msg?.svg || ''), {
        background: '#0C0C0E',
        fitTo: { mode: 'width', value: 1200 },
        font: {
          fontFiles: FONT_FILES,
          loadSystemFonts: false,
          defaultFontFamily: 'Inter',
        },
      });
      const rendered = resvg.render().asPng();
      const copy = new Uint8Array(rendered.byteLength);
      copy.set(rendered);
      parentPort.postMessage({ id, png: copy }, [copy.buffer]);
    } catch (err) {
      parentPort.postMessage({ id, error: err instanceof Error ? err.message : 'Resvg render failed' });
    }
  });
}
