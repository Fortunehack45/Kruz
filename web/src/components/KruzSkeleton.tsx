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

export function SquadThreadSkeleton() {
  return (
    <div className="k-card" aria-hidden="true">
      <div style={{ display: 'flex', alignItems: 'center', gap: 8, marginBottom: 10 }}>
        <div className="k-skel" style={{ width: 26, height: 26, borderRadius: '50%' }} />
        <div className="k-skel" style={{ width: 112, height: 11, borderRadius: 99 }} />
      </div>
      <div className="k-skel" style={{ width: '86%', height: 15, borderRadius: 99, marginBottom: 10 }} />
      <div className="k-skel" style={{ width: 76, height: 20, borderRadius: 99, marginBottom: 10 }} />
      <div className="k-skel" style={{ width: '94%', height: 12, borderRadius: 99, marginBottom: 14 }} />
      <div style={{ display: 'flex', gap: 10 }}>
        <div className="k-skel" style={{ width: 68, height: 30, borderRadius: 99 }} />
        <div className="k-skel" style={{ width: 54, height: 30, borderRadius: 99 }} />
      </div>
    </div>
  );
}
