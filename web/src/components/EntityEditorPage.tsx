import { useRef, useState } from 'react';
import { Camera, CaretRight, X } from '@phosphor-icons/react';
import { ImageCropModal, type CropAspect } from './ImageCropModal';

export interface EntityEditorResult {
  name: string;
  slug: string;
  description: string;
  rules: string[];
  toggleValue: boolean;
  campus: string;
  avatarDataUrl?: string;
  avatarFile?: File;
  bannerDataUrl?: string;
  bannerFile?: File;
}

interface EntityEditorPageProps {
  modeTitle: string;
  ctaLabel: string;
  isCommunity: boolean;
  isEdit: boolean;
  initialName?: string;
  initialSlug?: string;
  initialDescription?: string;
  initialRules?: string[];
  initialAvatarUrl?: string;
  initialBannerUrl?: string;
  initialToggleValue?: boolean;
  initialCampus?: string;
  toggleLabel: string;
  toggleSubtitle: string;
  saving?: boolean;
  onCancel: () => void;
  onSubmit: (res: EntityEditorResult) => void;
}

export function EntityEditorPage({
  modeTitle,
  ctaLabel,
  isCommunity,
  isEdit,
  initialName = '',
  initialSlug = '',
  initialDescription = '',
  initialRules = [],
  initialAvatarUrl,
  initialBannerUrl,
  initialToggleValue = false,
  initialCampus = 'ALL',
  toggleLabel,
  toggleSubtitle,
  saving = false,
  onCancel,
  onSubmit,
}: EntityEditorPageProps) {
  const [name, setName] = useState(initialName);
  const [slugRaw, setSlugRaw] = useState(initialSlug.replace(/^k\//, ''));
  const [description, setDescription] = useState(initialDescription);
  const [rules, setRules] = useState<string[]>(initialRules);
  const [ruleDraft, setRuleDraft] = useState('');
  const [toggleValue, setToggleValue] = useState(initialToggleValue);
  const [avatarUrl, setAvatarUrl] = useState<string | undefined>(initialAvatarUrl);
  const [avatarFile, setAvatarFile] = useState<File | undefined>();
  const [bannerUrl, setBannerUrl] = useState<string | undefined>(initialBannerUrl);
  const [bannerFile, setBannerFile] = useState<File | undefined>();
  const [cropReq, setCropReq] = useState<{ src: string; aspect: CropAspect; kind: 'avatar' | 'banner' } | null>(null);

  const avatarInputRef = useRef<HTMLInputElement>(null);
  const bannerInputRef = useRef<HTMLInputElement>(null);

  const cleanSlug = slugRaw.toLowerCase().replace(/[^a-z0-9_-]/g, '').slice(0, 24);
  const canSubmit = name.trim().length >= 2 && (!isCommunity || isEdit || cleanSlug.length >= 3) && !saving;

  const openPicker = (e: React.ChangeEvent<HTMLInputElement>, kind: 'avatar' | 'banner') => {
    const file = e.target.files?.[0];
    if (!file) return;
    const reader = new FileReader();
    reader.onload = () => {
      if (typeof reader.result === 'string') {
        setCropReq({
          src: reader.result,
          aspect: kind === 'banner' ? 'banner' : isCommunity ? 'avatar-circle' : 'avatar-square',
          kind,
        });
      }
    };
    reader.readAsDataURL(file);
    e.target.value = '';
  };

  return (
    <div className="edit-profile-page" style={{ zIndex: 130 }}>
      {cropReq && (
        <ImageCropModal
          src={cropReq.src}
          aspect={cropReq.aspect}
          title={cropReq.kind === 'banner' ? 'Adjust banner' : 'Adjust photo'}
          onCancel={() => setCropReq(null)}
          onApply={({ dataUrl, file }) => {
            if (cropReq.kind === 'banner') {
              setBannerUrl(dataUrl);
              setBannerFile(file);
            } else {
              setAvatarUrl(dataUrl);
              setAvatarFile(file);
            }
            setCropReq(null);
          }}
        />
      )}

      <header className="edit-profile-header">
        <button type="button" onClick={onCancel} style={{ fontSize: 15, fontWeight: 500, color: 'var(--ink-secondary)' }}>
          Cancel
        </button>
        <span style={{ fontSize: 16, fontWeight: 800, color: 'var(--ink-primary)' }}>{modeTitle}</span>
        <button
          type="button"
          className="composer-cta"
          disabled={!canSubmit}
          onClick={() =>
            onSubmit({
              name: name.trim(),
              slug: isCommunity ? `k/${cleanSlug}` : '',
              description: description.trim(),
              rules: rules.map((r) => r.trim()).filter(Boolean).slice(0, 10),
              toggleValue,
              campus: initialCampus,
              avatarDataUrl: avatarUrl,
              avatarFile,
              bannerDataUrl: bannerUrl,
              bannerFile,
            })
          }
        >
          {saving ? 'Saving...' : ctaLabel}
        </button>
      </header>

      <div className="edit-profile-scroll">
        <input ref={bannerInputRef} type="file" accept="image/*" style={{ display: 'none' }} onChange={(e) => openPicker(e, 'banner')} />
        <input ref={avatarInputRef} type="file" accept="image/*" style={{ display: 'none' }} onChange={(e) => openPicker(e, 'avatar')} />

        <div className="edit-banner-box" onClick={() => bannerInputRef.current?.click()} role="button" aria-label="Change banner">
          {bannerUrl && <img src={bannerUrl} alt="" />}
          <div className="edit-media-overlay">
            <span className="edit-cam-btn">
              <Camera size={20} weight="bold" />
            </span>
          </div>
        </div>

        <div className="edit-avatar-row">
          <div
            className={`edit-avatar-box ${isCommunity ? 'circle' : 'square'}`}
            onClick={() => avatarInputRef.current?.click()}
            role="button"
            aria-label="Change icon"
          >
            {avatarUrl ? (
              <img src={avatarUrl} alt="" />
            ) : (
              <div style={{ width: '100%', height: '100%', background: 'var(--bg-card)' }} />
            )}
            <div className="edit-media-overlay">
              <span className="edit-cam-btn" style={{ width: 32, height: 32 }}>
                <Camera size={15} weight="bold" />
              </span>
            </div>
          </div>
          <span style={{ fontSize: 11.5, color: 'var(--ink-muted)', paddingBottom: 10 }}>Drag and zoom to adjust</span>
        </div>

        <div className="edit-fields-wrap">
          <label className="edit-field-group">
            <div className="edit-field-head">
              <span>{isCommunity ? 'Community name' : 'Group name'}</span>
              <span>{name.length}/{isCommunity ? 36 : 40}</span>
            </div>
            <input
              className="edit-field-input"
              maxLength={isCommunity ? 36 : 40}
              placeholder={isCommunity ? 'e.g. Lagos Rust Builders' : 'e.g. Final Year Project'}
              value={name}
              onChange={(e) => setName(e.target.value)}
            />
          </label>

          {isCommunity && (
            <label className="edit-field-group">
              <div className="edit-field-head">
                <span>Community handle</span>
                <span>{isEdit ? 'Fixed' : `${cleanSlug.length}/24`}</span>
              </div>
              <div style={{ display: 'flex', alignItems: 'center', gap: 2 }}>
                <span style={{ color: 'var(--brand)', fontWeight: 800, fontSize: 15 }}>k/</span>
                <input
                  className="edit-field-input"
                  disabled={isEdit}
                  placeholder="your-squad"
                  value={cleanSlug}
                  onChange={(e) => setSlugRaw(e.target.value.toLowerCase().replace(/[^a-z0-9_-]/g, '').slice(0, 24))}
                />
              </div>
            </label>
          )}

          <label className="edit-field-group">
            <div className="edit-field-head">
              <span>Description</span>
              <span>{description.length}/{isCommunity ? 300 : 240}</span>
            </div>
            <textarea
              className="edit-field-input"
              rows={3}
              maxLength={isCommunity ? 300 : 240}
              placeholder={isCommunity ? 'What is this community about?' : 'What is this group for?'}
              value={description}
              onChange={(e) => setDescription(e.target.value)}
            />
          </label>

          <div className="edit-field-group" style={{ flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' }}>
            <div>
              <div style={{ fontSize: 14.5, fontWeight: 700, color: 'var(--ink-primary)' }}>{toggleLabel}</div>
              <div style={{ fontSize: 12, color: 'var(--ink-muted)' }}>{toggleSubtitle}</div>
            </div>
            <button type="button" className={`toggle-btn ${toggleValue ? 'on' : ''}`} onClick={() => setToggleValue((v) => !v)}>
              <span className="toggle-knob" />
            </button>
          </div>

          <div className="edit-field-group" style={{ gap: 10 }}>
            <div className="edit-field-head">
              <span>{isCommunity ? 'Community rules' : 'Group rules'}</span>
              <span>{rules.length}/10</span>
            </div>
            {rules.map((r, i) => (
              <div
                key={`${i}-${r}`}
                style={{ display: 'flex', alignItems: 'center', gap: 8, padding: '8px 12px', borderRadius: 10, background: 'var(--bg-input)' }}
              >
                <span style={{ color: 'var(--brand)', fontWeight: 800, fontSize: 13 }}>{i + 1}.</span>
                <span style={{ flex: 1, fontSize: 13.5, color: 'var(--ink-primary)' }}>{r}</span>
                <button type="button" onClick={() => setRules(rules.filter((_, idx) => idx !== i))} aria-label="Remove rule">
                  <X size={14} weight="bold" color="var(--ink-muted)" />
                </button>
              </div>
            ))}
            {rules.length < 10 && (
              <div style={{ display: 'flex', alignItems: 'center', gap: 8, padding: '8px 12px', borderRadius: 12, background: 'var(--bg-canvas)', border: '1px solid var(--border-hairline)' }}>
                <input
                  className="edit-field-input"
                  style={{ flex: 1, fontSize: 13.5 }}
                  placeholder="Add a rule (e.g. Stay respectful)"
                  maxLength={120}
                  value={ruleDraft}
                  onChange={(e) => setRuleDraft(e.target.value)}
                  onKeyDown={(e) => {
                    if (e.key === 'Enter' && ruleDraft.trim()) {
                      e.preventDefault();
                      setRules([...rules, ruleDraft.trim()]);
                      setRuleDraft('');
                    }
                  }}
                />
                <button
                  type="button"
                  disabled={!ruleDraft.trim()}
                  style={{ color: ruleDraft.trim() ? 'var(--brand)' : 'var(--ink-muted)', fontWeight: 800, fontSize: 13 }}
                  onClick={() => {
                    if (!ruleDraft.trim()) return;
                    setRules([...rules, ruleDraft.trim()]);
                    setRuleDraft('');
                  }}
                >
                  Add
                </button>
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  );
}
void CaretRight;
