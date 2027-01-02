import { useEffect, useState } from 'react';
import { supabase } from './supabase';
import { uploadKruzMedia } from './kruzApi';

export interface KruzStickerItem {
  id: string;
  creatorId?: string;
  title: string;
  packName: string;
  imageUrl: string;
  isAnimated: boolean;
  usageCount: number;
  creatorHandle?: string;
  creatorName?: string;
  isSaved: boolean;
  isMine: boolean;
}

interface StickerSnapshot {
  myStickers: KruzStickerItem[];
  discoverStickers: KruzStickerItem[];
  loading: boolean;
}

let snapshot: StickerSnapshot = { myStickers: [], discoverStickers: [], loading: false };
const listeners = new Set<() => void>();

function emit() {
  listeners.forEach((fn) => fn());
}

function mapStickerRow(r: any): KruzStickerItem | null {
  const id = String(r?.id || r?.sticker_id || '').trim();
  const imageUrl = String(r?.image_url || '').trim();
  if (!id || !imageUrl) return null;
  return {
    id,
    creatorId: r?.creator_id ? String(r.creator_id) : undefined,
    title: String(r?.title || ''),
    packName: String(r?.pack_name || 'My Stickers'),
    imageUrl,
    isAnimated: Boolean(r?.is_animated || /\.gif(\?|$)/i.test(imageUrl)),
    usageCount: Number(r?.usage_count || 0),
    creatorHandle: r?.creator_handle ? String(r.creator_handle) : undefined,
    creatorName: r?.creator_name ? String(r.creator_name) : undefined,
    isSaved: Boolean(r?.is_saved),
    isMine: Boolean(r?.is_mine),
  };
}

export async function refreshStickers(): Promise<StickerSnapshot> {
  snapshot = { ...snapshot, loading: true };
  emit();
  try {
    const { data, error } = await supabase.rpc('list_my_stickers', { p_limit: 120 });
    if (!error && data && typeof data === 'object') {
      const obj = data as any;
      const mine = (Array.isArray(obj.my_stickers) ? obj.my_stickers : []).map(mapStickerRow).filter(Boolean) as KruzStickerItem[];
      const disc = (Array.isArray(obj.discover_stickers) ? obj.discover_stickers : []).map(mapStickerRow).filter(Boolean) as KruzStickerItem[];
      snapshot = { myStickers: mine, discoverStickers: disc, loading: false };
      emit();
      return snapshot;
    }
  } catch {
    // ignore
  }
  snapshot = { ...snapshot, loading: false };
  emit();
  return snapshot;
}

export async function createStickerFromFile(
  file: File | Blob,
  opts: { title?: string; packName?: string; isAnimated?: boolean } = {},
): Promise<{ item?: KruzStickerItem; error?: string }> {
  const { data: userRes } = await supabase.auth.getUser();
  const uid = userRes?.user?.id;
  if (!uid) return { error: 'Please sign in to create stickers' };

  const isGif = Boolean(opts.isAnimated) || file.type === 'image/gif';
  const uploadFile = file instanceof File
    ? file
    : new File([file], isGif ? `sticker_${Date.now()}.gif` : `sticker_${Date.now()}.png`, { type: isGif ? 'image/gif' : 'image/png' });
  const imageUrl = await uploadKruzMedia(uid, uploadFile, 'stickers');
  if (!imageUrl) return { error: 'Could not upload sticker image' };

  const { data, error } = await supabase.rpc('create_sticker', {
    p_image_url: imageUrl,
    p_title: (opts.title || '').trim().slice(0, 40),
    p_pack_name: (opts.packName || 'My Stickers').trim().slice(0, 40) || 'My Stickers',
    p_is_animated: Boolean(opts.isAnimated),
  });
  if (error) return { error: error.message || 'Could not create sticker' };
  const item = mapStickerRow(data);
  if (!item) return { error: 'Invalid sticker response' };
  snapshot = {
    ...snapshot,
    myStickers: [item, ...snapshot.myStickers.filter((s) => s.id !== item.id && s.imageUrl !== item.imageUrl)],
  };
  emit();
  return { item };
}

export async function saveStickerToCollection(params: {
  stickerId?: string | null;
  imageUrl?: string | null;
  title?: string;
  packName?: string;
}): Promise<{ item?: KruzStickerItem; error?: string }> {
  const uuidRe = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
  const { data, error } = await supabase.rpc('save_sticker_to_collection', {
    p_sticker_id: params.stickerId && uuidRe.test(params.stickerId) ? params.stickerId : null,
    p_image_url: params.imageUrl || null,
    p_title: (params.title || '').trim().slice(0, 40),
    p_pack_name: (params.packName || 'Saved Stickers').trim().slice(0, 40),
  });
  if (error) return { error: error.message || 'Could not save sticker' };
  const item = mapStickerRow({ ...(data as any), is_saved: true });
  if (item) {
    snapshot = {
      ...snapshot,
      myStickers: [item, ...snapshot.myStickers.filter((s) => s.id !== item.id && s.imageUrl !== item.imageUrl)],
      discoverStickers: snapshot.discoverStickers.map((s) =>
        s.id === item.id || s.imageUrl === item.imageUrl ? { ...s, isSaved: true } : s,
      ),
    };
    emit();
    return { item };
  }
  return { error: 'Could not save sticker' };
}

export async function removeStickerFromCollection(stickerId: string, deleteIfOwner = false): Promise<{ ok: boolean; error?: string }> {
  const { error } = await supabase.rpc('remove_sticker_from_collection', {
    p_sticker_id: stickerId,
    p_delete_if_owner: deleteIfOwner,
  });
  if (error) return { ok: false, error: error.message };
  snapshot = {
    ...snapshot,
    myStickers: snapshot.myStickers.filter((s) => s.id !== stickerId),
    discoverStickers: snapshot.discoverStickers.map((s) => (s.id === stickerId ? { ...s, isSaved: false } : s)),
  };
  emit();
  return { ok: true };
}

export function useStickers() {
  const [state, setState] = useState<StickerSnapshot>(snapshot);
  useEffect(() => {
    const onChange = () => setState({ ...snapshot });
    listeners.add(onChange);
    if (snapshot.myStickers.length === 0 && snapshot.discoverStickers.length === 0 && !snapshot.loading) {
      void refreshStickers();
    }
    return () => {
      listeners.delete(onChange);
    };
  }, []);
  return state;
}
