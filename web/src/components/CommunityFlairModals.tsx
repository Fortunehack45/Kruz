import { useState } from 'react';
import { Check, Lock, X } from '@phosphor-icons/react';
import {
  createCommunityFlair,
  deleteCommunityFlair,
  setCommunityFlairSettings,
  updateCommunityFlair,
} from '../services/kruzApi';
import type { CommunityFlair } from '../types';

export const KRUZ_FLAIR_SWATCHES = [
  '#FF4F04',
  '#E11D48',
  '#2563EB',
  '#16A34A',
  '#7C3AED',
  '#D97706',
  '#0D9488',
  '#475569',
  '#FACC15',
  '#18181B',
];

export function FlairPill({
  name,
  bgColor,
  textColor,
  emoji,
  modOnly,
  outlined = false,
  onClick,
}: {
  name: string;
  bgColor?: string | null;
  textColor?: string | null;
  emoji?: string | null;
  modOnly?: boolean;
  outlined?: boolean;
  onClick?: (e: React.MouseEvent) => void;
}) {
  const hasColor = Boolean(bgColor && /^#[0-9a-f]{6}$/i.test(bgColor));
  const style: React.CSSProperties = outlined
    ? {
        background: 'var(--bg-subtle)',
        color: 'var(--ink-secondary)',
        border: `1px solid ${hasColor ? `${bgColor}99` : 'var(--border-hairline)'}`,
      }
    : {
        background: hasColor ? bgColor! : 'var(--bg-card)',
        color: textColor && /^#[0-9a-f]{6}$/i.test(textColor) ? textColor : hasColor ? '#FFFFFF' : 'var(--ink-secondary)',
        border: '1px solid transparent',
      };
  return (
    <span
      onClick={onClick}
      style={{
        display: 'inline-flex',
        alignItems: 'center',
        gap: 4,
        padding: '3px 10px',
        borderRadius: 99,
        fontSize: 11.5,
        fontWeight: 700,
        lineHeight: 1.3,
        whiteSpace: 'nowrap',
        cursor: onClick ? 'pointer' : 'default',
        ...style,
      }}
    >
      {emoji && <span>{emoji}</span>}
      <span>{name}</span>
      {modOnly && <Lock size={10} weight="bold" style={{ opacity: 0.85 }} />}
    </span>
  );
}

export function FlairPickerModal({
  communitySlug,
  flairs,
  selectedFlairId,
  requirePostFlair,
  isAdmin,
  onSelect,
  onOpenManage,
  onClose,
}: {
  communitySlug: string;
  flairs: CommunityFlair[];
  selectedFlairId?: string | null;
  requirePostFlair: boolean;
  isAdmin: boolean;
  onSelect: (flair: CommunityFlair | null) => void;
  onOpenManage: () => void;
  onClose: () => void;
}) {
  const selectable = flairs.filter((f) => !f.mod_only || isAdmin);
  return (
    <div
      onClick={onClose}
      style={{
        position: 'fixed',
        inset: 0,
        zIndex: 1200,
        background: 'rgba(0,0,0,0.65)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        padding: 16,
      }}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        style={{
          width: '100%',
          maxWidth: 440,
          maxHeight: '86vh',
          borderRadius: 20,
          background: 'var(--bg-subtle)',
          border: '1px solid var(--border-hairline)',
          padding: 16,
          display: 'flex',
          flexDirection: 'column',
          gap: 12,
          overflow: 'hidden',
        }}
      >
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <div>
            <strong style={{ fontSize: 16, color: 'var(--ink-primary)' }}>Add tag for {communitySlug}</strong>
            {requirePostFlair && (
              <div style={{ fontSize: 12, color: 'var(--brand)', fontWeight: 600 }}>Required by community rules</div>
            )}
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            {isAdmin && (
              <button
                type="button"
                onClick={() => {
                  onClose();
                  onOpenManage();
                }}
                style={{
                  padding: '5px 10px',
                  borderRadius: 99,
                  background: 'rgba(255,79,4,0.14)',
                  color: 'var(--brand)',
                  fontSize: 12,
                  fontWeight: 700,
                }}
              >
                + Manage
              </button>
            )}
            <button
              type="button"
              onClick={onClose}
              style={{
                width: 30,
                height: 30,
                borderRadius: '50%',
                background: 'var(--bg-card)',
                display: 'inline-flex',
                alignItems: 'center',
                justifyContent: 'center',
              }}
            >
              <X size={14} weight="bold" />
            </button>
          </div>
        </div>
        <div style={{ display: 'flex', flexDirection: 'column', gap: 6, maxHeight: 'min(62vh, 520px)', minHeight: 0, overflowY: 'auto' }}>
          {!requirePostFlair && (
            <button
              type="button"
              onClick={() => {
                onSelect(null);
                onClose();
              }}
              style={{
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'space-between',
                padding: '10px 12px',
                borderRadius: 12,
                background: !selectedFlairId ? 'var(--bg-card)' : 'var(--bg-canvas)',
                border: !selectedFlairId ? '1px solid rgba(255,79,4,0.45)' : '1px solid var(--border-hairline)',
                color: 'var(--ink-secondary)',
                fontSize: 13.5,
                fontWeight: 600,
              }}
            >
              <span>No tag</span>
              {!selectedFlairId && <Check size={15} weight="bold" color="var(--brand)" />}
            </button>
          )}
          {selectable.map((f) => {
            const isSel = selectedFlairId === f.id;
            return (
              <button
                key={f.id}
                type="button"
                onClick={() => {
                  onSelect(f);
                  onClose();
                }}
                style={{
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'space-between',
                  padding: '10px 12px',
                  borderRadius: 12,
                  background: isSel ? 'var(--bg-card)' : 'var(--bg-canvas)',
                  border: isSel ? '1px solid rgba(255,79,4,0.45)' : '1px solid var(--border-hairline)',
                }}
              >
                <FlairPill name={f.name} bgColor={f.bg_color} textColor={f.text_color} emoji={f.emoji} modOnly={f.mod_only} />
                {isSel && <Check size={15} weight="bold" color="var(--brand)" />}
              </button>
            );
          })}
          {selectable.length === 0 && (
            <div style={{ padding: 20, textAlign: 'center', color: 'var(--ink-muted)', fontSize: 13 }}>
              No tags configured for {communitySlug} yet.
            </div>
          )}
        </div>
      </div>
    </div>
  );
}

export function ManageCommunityFlairsModal({
  communitySlug,
  initialFlairs,
  initialRequirePostFlair,
  onUpdated,
  onToast,
  onClose,
}: {
  communitySlug: string;
  initialFlairs: CommunityFlair[];
  initialRequirePostFlair: boolean;
  onUpdated: (flairs: CommunityFlair[], requirePostFlair: boolean) => void;
  onToast: (msg: string) => void;
  onClose: () => void;
}) {
  const [flairs, setFlairs] = useState<CommunityFlair[]>(initialFlairs);
  const [requireFlair, setRequireFlair] = useState<boolean>(initialRequirePostFlair);
  const [editingId, setEditingId] = useState<string | null>(null);
  const [nameInput, setNameInput] = useState('');
  const [bgColor, setBgColor] = useState(KRUZ_FLAIR_SWATCHES[0]);
  const [darkText, setDarkText] = useState(false);
  const [modOnly, setModOnly] = useState(false);
  const [saving, setSaving] = useState(false);

  const resetForm = () => {
    setEditingId(null);
    setNameInput('');
    setBgColor(KRUZ_FLAIR_SWATCHES[0]);
    setDarkText(false);
    setModOnly(false);
  };

  const handleToggleRequire = async () => {
    const next = !requireFlair;
    setRequireFlair(next);
    const res = await setCommunityFlairSettings(communitySlug, next);
    if (!res.ok) {
      setRequireFlair(!next);
      onToast(res.error || 'Could not update tag setting');
      return;
    }
    onUpdated(flairs, next);
    onToast(next ? 'Post tags are now required' : 'Post tags are now optional');
  };

  const handleSave = async () => {
    const clean = nameInput.trim();
    if (!clean || saving) return;
    setSaving(true);
    const textColor = darkText ? '#111827' : '#FFFFFF';
    if (!editingId) {
      const res = await createCommunityFlair({ communitySlug, name: clean, bgColor, textColor, modOnly });
      if (res.ok && res.flair) {
        const next = [...flairs, res.flair];
        setFlairs(next);
        onUpdated(next, requireFlair);
        resetForm();
        onToast('Tag created');
      } else {
        onToast(res.error || 'Could not create tag');
      }
    } else {
      const res = await updateCommunityFlair({ flairId: editingId, name: clean, bgColor, textColor, modOnly });
      if (res.ok && res.flair) {
        const next = flairs.map((f) => (f.id === res.flair!.id ? res.flair! : f));
        setFlairs(next);
        onUpdated(next, requireFlair);
        resetForm();
        onToast('Tag updated');
      } else {
        onToast(res.error || 'Could not update tag');
      }
    }
    setSaving(false);
  };

  const handleDelete = async (id: string) => {
    const res = await deleteCommunityFlair(id);
    if (res.ok) {
      const next = flairs.filter((f) => f.id !== id);
      setFlairs(next);
      if (editingId === id) resetForm();
      onUpdated(next, requireFlair);
      onToast('Tag deleted');
    } else {
      onToast(res.error || 'Could not delete tag');
    }
  };

  return (
    <div
      onClick={onClose}
      style={{
        position: 'fixed',
        inset: 0,
        zIndex: 1250,
        background: 'rgba(0,0,0,0.68)',
        display: 'flex',
        alignItems: 'center',
        justifyContent: 'center',
        padding: 16,
      }}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        style={{
          width: '100%',
          maxWidth: 500,
          maxHeight: '88vh',
          display: 'flex',
          flexDirection: 'column',
          gap: 12,
          borderRadius: 22,
          background: 'var(--bg-canvas)',
          border: '1px solid var(--border-hairline)',
          padding: 18,
          overflow: 'hidden',
        }}
      >
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
          <div>
            <strong style={{ fontSize: 17.5, color: 'var(--ink-primary)' }}>Manage post tags</strong>
            <div style={{ fontSize: 12.5, color: 'var(--ink-muted)' }}>{communitySlug}</div>
          </div>
          <button
            type="button"
            onClick={onClose}
            style={{
              width: 32,
              height: 32,
              borderRadius: '50%',
              background: 'var(--bg-card)',
              display: 'inline-flex',
              alignItems: 'center',
              justifyContent: 'center',
            }}
          >
            <X size={14} weight="bold" />
          </button>
        </div>

        <div
          style={{
            display: 'flex',
            justifyContent: 'space-between',
            alignItems: 'center',
            padding: '11px 14px',
            borderRadius: 14,
            background: 'var(--bg-subtle)',
            border: '1px solid var(--border-hairline)',
            gap: 12,
          }}
        >
          <div>
            <div style={{ fontSize: 14, fontWeight: 700, color: 'var(--ink-primary)' }}>Require post tag</div>
            <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>Members must pick a tag before posting in {communitySlug}.</div>
          </div>
          <button type="button" className={`toggle-btn ${requireFlair ? 'on' : ''}`} onClick={handleToggleRequire}>
            <span className="toggle-knob" />
          </button>
        </div>

        <div
          style={{
            padding: 14,
            borderRadius: 16,
            background: 'var(--bg-subtle)',
            border: '1px solid var(--border-hairline)',
            display: 'flex',
            flexDirection: 'column',
            gap: 10,
          }}
        >
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
            <strong style={{ fontSize: 13.5, color: 'var(--ink-primary)' }}>{editingId ? 'Edit tag' : 'New tag'}</strong>
            <FlairPill
              name={nameInput.trim() || 'Tag preview'}
              bgColor={bgColor}
              textColor={darkText ? '#111827' : '#FFFFFF'}
              modOnly={modOnly}
            />
          </div>
          <input
            value={nameInput}
            maxLength={32}
            onChange={(e) => setNameInput(e.target.value)}
            placeholder="Tag name (e.g. Showcase, Help, Meme)"
            style={{
              width: '100%',
              padding: '9px 12px',
              borderRadius: 10,
              background: 'var(--bg-canvas)',
              border: '1px solid var(--border-hairline)',
              color: 'var(--ink-primary)',
              fontSize: 14,
            }}
          />
          <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
            {KRUZ_FLAIR_SWATCHES.map((hex) => {
              const active = bgColor.toLowerCase() === hex.toLowerCase();
              return (
                <button
                  key={hex}
                  type="button"
                  onClick={() => {
                    setBgColor(hex);
                    setDarkText(hex.toUpperCase() === '#FACC15');
                  }}
                  aria-label={`Color ${hex}`}
                  style={{
                    width: 24,
                    height: 24,
                    borderRadius: '50%',
                    background: hex,
                    border: active ? '2.5px solid var(--ink-primary)' : '1px solid var(--border-hairline)',
                    cursor: 'pointer',
                  }}
                />
              );
            })}
          </div>
          <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', flexWrap: 'wrap', gap: 8 }}>
            <div style={{ display: 'flex', gap: 8 }}>
              <button
                type="button"
                onClick={() => setDarkText((v) => !v)}
                style={{ padding: '5px 10px', borderRadius: 99, fontSize: 12, fontWeight: 700, background: 'var(--bg-card)', color: 'var(--ink-secondary)' }}
              >
                {darkText ? 'Dark text' : 'Light text'}
              </button>
              <button
                type="button"
                onClick={() => setModOnly((v) => !v)}
                style={{
                  padding: '5px 10px',
                  borderRadius: 99,
                  fontSize: 12,
                  fontWeight: 700,
                  background: modOnly ? 'rgba(255,79,4,0.14)' : 'var(--bg-card)',
                  color: modOnly ? 'var(--brand)' : 'var(--ink-secondary)',
                }}
              >
                {modOnly ? 'Mods only: ON' : 'Mods only: OFF'}
              </button>
            </div>
            <div style={{ display: 'flex', gap: 8, alignItems: 'center' }}>
              {editingId && (
                <button type="button" onClick={resetForm} style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--ink-muted)' }}>
                  Cancel
                </button>
              )}
              <button
                type="button"
                disabled={!nameInput.trim() || saving}
                onClick={handleSave}
                style={{
                  padding: '6px 14px',
                  borderRadius: 99,
                  background: nameInput.trim() ? 'var(--brand)' : 'var(--bg-card)',
                  color: nameInput.trim() ? '#FFFFFF' : 'var(--ink-muted)',
                  fontSize: 12.5,
                  fontWeight: 700,
                }}
              >
                {saving ? 'Saving…' : editingId ? 'Save' : 'Add tag'}
              </button>
            </div>
          </div>
        </div>

        <div style={{ fontSize: 11, fontWeight: 800, color: 'var(--ink-muted)', letterSpacing: '0.05em' }}>
          CURRENT TAGS ({flairs.length}/30)
        </div>
        <div style={{ flex: 1, minHeight: 0, overflowY: 'auto', display: 'flex', flexDirection: 'column', gap: 8 }}>
          {flairs.map((item) => (
            <div
              key={item.id}
              style={{
                display: 'flex',
                justifyContent: 'space-between',
                alignItems: 'center',
                padding: '10px 12px',
                borderRadius: 12,
                background: 'var(--bg-subtle)',
                border: '1px solid var(--border-hairline)',
              }}
            >
              <FlairPill name={item.name} bgColor={item.bg_color} textColor={item.text_color} emoji={item.emoji} modOnly={item.mod_only} />
              <div style={{ display: 'flex', gap: 12 }}>
                <button
                  type="button"
                  onClick={() => {
                    setEditingId(item.id);
                    setNameInput(item.name);
                    setBgColor(item.bg_color);
                    setDarkText(item.text_color.toUpperCase() === '#111827' || item.text_color.toUpperCase() === '#000000');
                    setModOnly(item.mod_only);
                  }}
                  style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--brand)' }}
                >
                  Edit
                </button>
                <button
                  type="button"
                  onClick={() => handleDelete(item.id)}
                  style={{ fontSize: 12.5, fontWeight: 700, color: 'var(--crimson)' }}
                >
                  Delete
                </button>
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
}
