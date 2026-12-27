export function PulsePostSkeleton({ withMedia = false }: { withMedia?: boolean }) {
  return (
    <div className="k-card" aria-hidden="true">
      <div style={{ display: 'flex', alignItems: 'center', gap: 11, marginBottom: 12 }}>
        <div className="k-skel" style={{ width: 38, height: 38, borderRadius: '50%', flexShrink: 0 }} />
        <div style={{ display: 'flex', flexDirection: 'column', gap: 6, flex: 1 }}>
          <div className="k-skel" style={{ width: 128, height: 12, borderRadius: 99 }} />
          <div className="k-skel" style={{ width: 84, height: 10, borderRadius: 99 }} />
        </div>
      </div>
      <div style={{ display: 'flex', flexDirection: 'column', gap: 8, marginBottom: withMedia ? 12 : 14 }}>
        <div className="k-skel" style={{ width: '100%', height: 13, borderRadius: 99 }} />
        <div className="k-skel" style={{ width: '74%', height: 13, borderRadius: 99 }} />
      </div>
      {withMedia && (
        <div className="k-skel" style={{ width: '100%', height: 204, borderRadius: 14, marginBottom: 14 }} />
      )}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <div style={{ display: 'flex', gap: 18 }}>
          <div className="k-skel" style={{ width: 34, height: 14, borderRadius: 99 }} />
          <div className="k-skel" style={{ width: 34, height: 14, borderRadius: 99 }} />
          <div className="k-skel" style={{ width: 34, height: 14, borderRadius: 99 }} />
        </div>
        <div className="k-skel" style={{ width: 54, height: 22, borderRadius: 99 }} />
      </div>
    </div>
  );
}

export function SquadThreadSkeleton({ withMedia = false }: { withMedia?: boolean }) {
  return (
    <div className="k-card" aria-hidden="true">
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: 10 }}>
        <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
          <div className="k-skel" style={{ width: 26, height: 26, borderRadius: '50%' }} />
          <div style={{ display: 'flex', flexDirection: 'column', gap: 4 }}>
            <div className="k-skel" style={{ width: 96, height: 11, borderRadius: 99 }} />
            <div className="k-skel" style={{ width: 70, height: 9, borderRadius: 99 }} />
          </div>
        </div>
        <div className="k-skel" style={{ width: 56, height: 28, borderRadius: 99 }} />
      </div>
      <div className="k-skel" style={{ width: '86%', height: 16, borderRadius: 99, marginBottom: 9 }} />
      <div className="k-skel" style={{ width: 76, height: 20, borderRadius: 99, marginBottom: 10 }} />
      <div style={{ display: 'flex', flexDirection: 'column', gap: 6, marginBottom: withMedia ? 12 : 14 }}>
        <div className="k-skel" style={{ width: '96%', height: 12, borderRadius: 99 }} />
        <div className="k-skel" style={{ width: '68%', height: 12, borderRadius: 99 }} />
      </div>
      {withMedia && (
        <div className="k-skel" style={{ width: '100%', height: 176, borderRadius: 14, marginBottom: 14 }} />
      )}
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <div style={{ display: 'flex', gap: 8 }}>
          <div className="k-skel" style={{ width: 96, height: 32, borderRadius: 99 }} />
          <div className="k-skel" style={{ width: 56, height: 32, borderRadius: 99 }} />
          <div className="k-skel" style={{ width: 52, height: 32, borderRadius: 99 }} />
        </div>
        <div className="k-skel" style={{ width: 32, height: 32, borderRadius: '50%' }} />
      </div>
    </div>
  );
}

export function SquadCommunityChipsSkeleton() {
  return (
    <div style={{ display: 'flex', gap: 8, padding: '6px 16px' }} aria-hidden="true">
      <div className="k-skel" style={{ width: 74, height: 34, borderRadius: 99 }} />
      <div className="k-skel" style={{ width: 68, height: 34, borderRadius: 99 }} />
      <div className="k-skel" style={{ width: 88, height: 34, borderRadius: 99 }} />
      <div className="k-skel" style={{ width: 82, height: 34, borderRadius: 99 }} />
    </div>
  );
}

export function PersonRowSkeleton({
  isSquare = false,
  showButton = true,
}: {
  isSquare?: boolean;
  showButton?: boolean;
}) {
  return (
    <div
      aria-hidden="true"
      style={{
        display: 'flex',
        alignItems: 'center',
        gap: 11,
        padding: '12px 14px',
        borderRadius: 16,
        background: 'var(--bg-subtle)',
      }}
    >
      <div
        className="k-skel"
        style={{ width: 42, height: 42, borderRadius: isSquare ? 12 : '50%', flexShrink: 0 }}
      />
      <div style={{ flex: 1, display: 'flex', flexDirection: 'column', gap: 6, minWidth: 0 }}>
        <div className="k-skel" style={{ width: 124, height: 12.5, borderRadius: 99 }} />
        <div className="k-skel" style={{ width: 84, height: 10.5, borderRadius: 99 }} />
      </div>
      {showButton && <div className="k-skel" style={{ width: 74, height: 30, borderRadius: 99, flexShrink: 0 }} />}
    </div>
  );
}

export function ChatRowSkeleton({ isGroup = false }: { isGroup?: boolean }) {
  return (
    <div
      aria-hidden="true"
      style={{
        display: 'flex',
        alignItems: 'center',
        gap: 12,
        padding: '12px 14px',
        borderRadius: 18,
        background: 'var(--bg-subtle)',
      }}
    >
      <div
        className="k-skel"
        style={{ width: 48, height: 48, borderRadius: isGroup ? 14 : '50%', flexShrink: 0 }}
      />
      <div style={{ flex: 1, display: 'flex', flexDirection: 'column', gap: 8, minWidth: 0 }}>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
          <div className="k-skel" style={{ width: 132, height: 13, borderRadius: 99 }} />
          <div className="k-skel" style={{ width: 34, height: 10, borderRadius: 99 }} />
        </div>
        <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 10 }}>
          <div className="k-skel" style={{ width: '74%', height: 11, borderRadius: 99 }} />
          <div className="k-skel" style={{ width: 18, height: 18, borderRadius: '50%', flexShrink: 0 }} />
        </div>
      </div>
    </div>
  );
}

export function ProfilePageSkeleton({ isOrg = false }: { isOrg?: boolean }) {
  return (
    <div style={{ display: 'flex', flexDirection: 'column', height: '100%', background: 'var(--bg-canvas)' }} aria-hidden="true">
      <div style={{ position: 'relative', height: 198 }}>
        <div className="k-skel" style={{ width: '100%', height: 156 }} />
        <div
          style={{
            position: 'absolute',
            left: 16,
            bottom: 0,
            width: 84,
            height: 84,
            borderRadius: isOrg ? 22 : '50%',
            background: 'var(--bg-canvas)',
            padding: 4,
          }}
        >
          <div className="k-skel" style={{ width: '100%', height: '100%', borderRadius: isOrg ? 18 : '50%' }} />
        </div>
        <div style={{ position: 'absolute', right: 16, bottom: 6, display: 'flex', gap: 8 }}>
          <div className="k-skel" style={{ width: 34, height: 34, borderRadius: '50%' }} />
          <div className="k-skel" style={{ width: 96, height: 34, borderRadius: 99 }} />
        </div>
      </div>

      <div style={{ padding: '12px 16px', display: 'flex', flexDirection: 'column', gap: 10 }}>
        <div className="k-skel" style={{ width: 156, height: 19, borderRadius: 99 }} />
        <div className="k-skel" style={{ width: 102, height: 12, borderRadius: 99 }} />
        <div className="k-skel" style={{ width: '92%', height: 12, borderRadius: 99, marginTop: 2 }} />
        <div className="k-skel" style={{ width: '62%', height: 12, borderRadius: 99 }} />
        <div style={{ display: 'flex', gap: 12 }}>
          <div className="k-skel" style={{ width: 74, height: 11, borderRadius: 99 }} />
          <div className="k-skel" style={{ width: 98, height: 11, borderRadius: 99 }} />
        </div>
        <div style={{ display: 'flex', gap: 16, paddingTop: 4 }}>
          <div className="k-skel" style={{ width: 78, height: 13, borderRadius: 99 }} />
          <div className="k-skel" style={{ width: 78, height: 13, borderRadius: 99 }} />
          <div className="k-skel" style={{ width: 62, height: 13, borderRadius: 99 }} />
        </div>
      </div>

      <div style={{ display: 'flex', gap: 20, padding: '10px 16px' }}>
        <div className="k-skel" style={{ width: 46, height: 14, borderRadius: 99 }} />
        <div className="k-skel" style={{ width: 56, height: 14, borderRadius: 99 }} />
        <div className="k-skel" style={{ width: 46, height: 14, borderRadius: 99 }} />
        <div className="k-skel" style={{ width: 52, height: 14, borderRadius: 99 }} />
      </div>

      <div style={{ display: 'flex', flexDirection: 'column', gap: 10, padding: '6px 12px 24px' }}>
        <PulsePostSkeleton withMedia />
        <PulsePostSkeleton />
      </div>
    </div>
  );
}

export function SearchCommunityStripSkeleton() {
  return (
    <div style={{ display: 'flex', gap: 10, overflowX: 'hidden', padding: '0 16px' }} aria-hidden="true">
      {[0, 1, 2].map((i) => (
        <div
          key={i}
          style={{
            width: 172,
            flexShrink: 0,
            borderRadius: 16,
            background: 'var(--bg-subtle)',
            padding: 12,
            display: 'flex',
            flexDirection: 'column',
            gap: 9,
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: 8 }}>
            <div className="k-skel" style={{ width: 32, height: 32, borderRadius: '50%', flexShrink: 0 }} />
            <div style={{ display: 'flex', flexDirection: 'column', gap: 5 }}>
              <div className="k-skel" style={{ width: 82, height: 11, borderRadius: 99 }} />
              <div className="k-skel" style={{ width: 54, height: 9, borderRadius: 99 }} />
            </div>
          </div>
          <div className="k-skel" style={{ width: '92%', height: 10, borderRadius: 99 }} />
          <div className="k-skel" style={{ width: '64%', height: 10, borderRadius: 99 }} />
          <div className="k-skel" style={{ width: '100%', height: 30, borderRadius: 99 }} />
        </div>
      ))}
    </div>
  );
}

export function SearchReelGridSkeleton() {
  return (
    <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10, padding: '0 14px' }} aria-hidden="true">
      <div className="k-skel" style={{ aspectRatio: '9 / 13', borderRadius: 16 }} />
      <div className="k-skel" style={{ aspectRatio: '9 / 13', borderRadius: 16 }} />
    </div>
  );
}
