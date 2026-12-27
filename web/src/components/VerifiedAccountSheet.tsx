import { CalendarBlank } from '@phosphor-icons/react';
import type { SubscriptionTier } from '../types';
import { AffiliateBadge, VerifiedSeal } from './Icons';
import { useDraggableSheet } from './useDraggableSheet';

interface VerifiedAccountSheetProps {
  accountName: string;
  handle: string;
  tier?: SubscriptionTier;
  isSelf?: boolean;
  affiliatedOrg?: string;
  affiliatedOrgAvatarUrl?: string;
  verifiedSince?: string;
  onOpenPremium: () => void;
  onDismiss: () => void;
}

const TIER_LABELS: Record<SubscriptionTier, string> = {
  free: 'Kruz Premium',
  premium: 'Kruz Premium',
  premium_pro: 'Kruz Premium Pro',
  gov_school: 'Campus & SUG Official',
  org_starter: 'Starter Org',
  org_growth: 'Growth Business',
  org_scale: 'Scale Enterprise',
  org_custom: 'Custom Enterprise',
};

export function VerifiedAccountSheet({
  accountName,
  handle,
  tier = 'premium',
  isSelf = false,
  affiliatedOrg,
  affiliatedOrgAvatarUrl,
  verifiedSince = 'Recently',
  onOpenPremium,
  onDismiss,
}: VerifiedAccountSheetProps) {
  const { panelStyle, backdropStyle, handleProps } = useDraggableSheet({ onDismiss, allowExpand: false });
  const isOrg = tier.startsWith('org_');
  const isGov = tier === 'gov_school';
  const variant: 'premium' | 'org' | 'gov' = isOrg ? 'org' : isGov ? 'gov' : 'premium';
  const tierLabel = TIER_LABELS[tier] || 'Kruz Premium';

  return (
    <div className="sheet-backdrop" style={backdropStyle} onClick={onDismiss}>
      <div
        className="sheet-panel verified-sheet-panel"
        style={panelStyle}
        onClick={(e) => e.stopPropagation()}
        role="dialog"
        aria-modal="true"
        aria-label={isGov ? 'Official campus & SUG' : isOrg ? 'Verified organization' : 'Verified account'}
      >
        <div {...handleProps} style={{ paddingTop: 10, paddingBottom: 8, display: 'flex', justifyContent: 'center' }}>
          <div className="sheet-handle" />
        </div>

        <div className="verified-sheet-body">
          <div className="verified-sheet-head">
            <VerifiedSeal size={30} variant={variant} />
            <div>
              <h2 className="verified-sheet-title">
                {isGov ? 'Official campus & SUG' : isOrg ? 'Verified organization' : 'Verified account'}
              </h2>
              <div className="verified-sheet-sub">
                {accountName} · @{handle}
              </div>
            </div>
          </div>

          <div className="verified-sheet-divider" />

          <div className="verified-sheet-rows">
            <div className="verified-sheet-row">
              <span style={{ flexShrink: 0, marginTop: 2, display: 'inline-flex' }}>
                <VerifiedSeal size={21} variant={variant} />
              </span>
              <div>
                <div className="verified-sheet-row-title">
                  {isGov
                    ? 'This account is verified as an official Nigerian university, faculty, or SUG organization on Kruz.'
                    : isOrg
                      ? 'This account is verified as an official organization on Kruz.'
                      : `This account is verified because it's subscribed to ${tierLabel}.`}
                </div>
                <div className="verified-sheet-row-sub">
                  {isGov
                    ? 'Verified campus authority accounts are free for recognized unions and institutions.'
                    : 'Verified accounts receive priority visibility and creator tools across Kruz.'}
                </div>
              </div>
            </div>

            <div className="verified-sheet-row">
              <CalendarBlank size={20} color="var(--ink-secondary)" style={{ flexShrink: 0, marginTop: 2 }} />
              <div>
                <div className="verified-sheet-row-title">Verified since {verifiedSince}</div>
                <div className="verified-sheet-row-sub">
                  Identity confirmed · Active campus verification
                </div>
              </div>
            </div>

            {affiliatedOrg && affiliatedOrg.trim() !== '' && affiliatedOrg.trim().toLowerCase() !== 'null' && (
              <div className="verified-sheet-row">
                <span style={{ flexShrink: 0, marginTop: 1, display: 'inline-flex' }}>
                  <AffiliateBadge orgName={affiliatedOrg} avatarUrl={affiliatedOrgAvatarUrl} size={21} />
                </span>
                <div>
                  <div className="verified-sheet-row-title">Affiliated with {affiliatedOrg}</div>
                  <div className="verified-sheet-row-sub">Official campus community badge</div>
                </div>
              </div>
            )}
          </div>

          <div className="verified-sheet-actions">
            <button
              type="button"
              className="verified-sheet-cta"
              onClick={() => {
                onDismiss();
                onOpenPremium();
              }}
            >
              {isSelf ? 'Manage Kruz Premium' : 'Subscribe to get verified'}
            </button>
            <button type="button" className="verified-sheet-secondary" onClick={onDismiss}>
              Got it
            </button>
          </div>
        </div>
      </div>
    </div>
  );
}
