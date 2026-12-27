import { createClient } from '@supabase/supabase-js';

const env = (import.meta as ImportMeta & { env?: Record<string, string | undefined> }).env ?? {};

export const KRUZ_SUPABASE_URL =
  (env.VITE_SUPABASE_URL || 'https://zdtajtdueppkadhjqvgb.supabase.co').replace(/\/+$/, '');

export const KRUZ_SUPABASE_PUBLISHABLE_KEY =
  env.VITE_SUPABASE_PUBLISHABLE_KEY || 'sb_publishable_yNtK77eGmAlp2Nr9J-BkzQ_8wnADAHy';

export const supabase = createClient(KRUZ_SUPABASE_URL, KRUZ_SUPABASE_PUBLISHABLE_KEY, {
  auth: {
    persistSession: true,
    autoRefreshToken: true,
    detectSessionInUrl: true,
  },
});

export async function uploadKruzMedia(userId: string, file: File, folder = 'uploads'): Promise<string | null> {
  const ext = (file.name.split('.').pop() || 'jpg').replace(/[^a-z0-9]/gi, '').toLowerCase() || 'jpg';
  const path = `${userId}/${folder}/${Date.now()}-${Math.random().toString(36).slice(2, 8)}.${ext}`;
  const cleanType = (file.type || 'image/jpeg').split(';')[0].trim().toLowerCase() || 'image/jpeg';
  const { error } = await supabase.storage.from('kruz-media').upload(path, file, {
    upsert: true,
    contentType: cleanType,
  });
  if (error) return null;
  const { data } = supabase.storage.from('kruz-media').getPublicUrl(path);
  return data.publicUrl || null;
}
