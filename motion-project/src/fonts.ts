import { loadFont as loadInter } from '@remotion/google-fonts/Inter';
import { loadFont as loadJetBrainsMono } from '@remotion/google-fonts/JetBrainsMono';
import { loadFont as loadAnton } from '@remotion/google-fonts/Anton';
import { loadFont as loadArchivo } from '@remotion/google-fonts/Archivo';

export const interFont = loadInter('normal', {
  weights: ['400', '500', '600', '700', '800', '900'],
  subsets: ['latin'],
});

export const monoFont = loadJetBrainsMono('normal', {
  weights: ['500', '600', '700'],
  subsets: ['latin'],
});

export const antonFont = loadAnton('normal', {
  weights: ['400'],
  subsets: ['latin'],
});

export const archivoItalicFont = loadArchivo('italic', {
  weights: ['900'],
  subsets: ['latin'],
});

export const INTER_FAMILY = interFont.fontFamily;
export const MONO_FAMILY = monoFont.fontFamily;
export const ANTON_FAMILY = antonFont.fontFamily;
export const ARCHIVO_FAMILY = archivoItalicFont.fontFamily;
