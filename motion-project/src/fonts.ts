import { loadFont as loadInter } from '@remotion/google-fonts/Inter';
import { loadFont as loadJetBrainsMono } from '@remotion/google-fonts/JetBrainsMono';

export const interFont = loadInter('normal', {
  weights: ['400', '500', '600', '700', '800', '900'],
  subsets: ['latin'],
});

export const monoFont = loadJetBrainsMono('normal', {
  weights: ['500', '600'],
  subsets: ['latin'],
});

export const INTER_FAMILY = interFont.fontFamily;
export const MONO_FAMILY = monoFont.fontFamily;
