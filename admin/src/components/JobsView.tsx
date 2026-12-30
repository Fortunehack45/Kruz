import { useEffect, useMemo, useState } from 'react';
import {
  ArrowLeft,
  ArrowSquareOut,
  Briefcase,
  Check,
  DownloadSimple,
  EnvelopeSimple,
  Eye,
  FileArrowDown,
  FloppyDisk,
  Globe,
  LinkSimple,
  MagnifyingGlass,
  MapPin,
  PencilSimple,
  Plus,
  Star,
  Trash,
  Users,
  X,
} from '@phosphor-icons/react';
import { adminFetch } from '../adminApi';
import { KruzActionMenu, KruzSelect } from './KruzDropdown';

export interface JobPostingRow {
  id: string;
  slug: string;
  title: string;
  team: string;
  location: string;
  work_mode: 'remote' | 'hybrid' | 'onsite';
  employment_type: 'Full-time' | 'Part-time' | 'Contract' | 'Internship' | 'Fellowship';
  experience_level: string;
  compensation_range: string;
  summary: string;
  description_markdown: string;
  responsibilities: string[];
  requirements: string[];
  benefits: string[];
  application_deadline?: string | null;
  featured: boolean;
  status: 'draft' | 'open' | 'paused' | 'closed';
  sort_order: number;
  applications_count: number;
  new_applications_count?: number;
  published_at?: string | null;
  updated_at?: string;
}

export interface JobApplicationRow {
  id: string;
  reference_code: string;
  job_id: string;
  job_title?: string;
  job_slug?: string;
  job_team?: string;
  job_location?: string;
  full_name: string;
  email: string;
  phone_e164?: string | null;
  location: string;
  linkedin_url?: string | null;
  portfolio_url?: string | null;
  github_url?: string | null;
  resume_url?: string | null;
  resume_storage_path?: string | null;
  resume_filename?: string | null;
  resume_mime_type?: string | null;
  resume_size_bytes?: number | null;
  years_experience: string;
  availability: string;
  salary_expectation: string;
  cover_letter: string;
  status: 'new' | 'reviewing' | 'shortlisted' | 'interview' | 'offer' | 'hired' | 'rejected' | 'withdrawn';
  rating?: number | null;
  reviewer_notes: string;
  reviewed_at?: string | null;
  created_at: string;
}

const TEAMS = [
  'Mobile (Kotlin & Swift)',
  'Rust & Backend',
  'Product & Motion',
  'Trust & Safety',
  'Growth & Campus',
  'Operations',
];

const APP_STATUSES: { value: JobApplicationRow['status']; label: string; color: string; pill: string }[] = [
  { value: 'new', label: 'New', color: '#FF4F04', pill: 'pill pill-orange' },
  { value: 'reviewing', label: 'Reviewing', color: '#818cf8', pill: 'pill pill-gov' },
  { value: 'shortlisted', label: 'Shortlisted', color: '#fbbf24', pill: 'pill pill-orange' },
  { value: 'interview', label: 'Interview', color: '#38bdf8', pill: 'pill pill-gov' },
  { value: 'offer', label: 'Offer', color: '#34d399', pill: 'pill pill-green' },
  { value: 'hired', label: 'Hired', color: '#22c55e', pill: 'pill pill-green' },
  { value: 'rejected', label: 'Rejected', color: '#f87171', pill: 'pill pill-red' },
  { value: 'withdrawn', label: 'Withdrawn', color: '#71717a', pill: 'pill pill-muted' },
];

function slugify(raw: string): string {
  return String(raw || '')
    .toLowerCase()
    .trim()
    .replace(/[^a-z0-9]+/g, '-')
    .replace(/^-+|-+$/g, '')
    .slice(0, 72);
}

function csvSafe(val: unknown): string {
  const s = String(val ?? '');
  const guarded = /^[=+\-@\t\r]/.test(s) ? `'${s}` : s;
  return `"${guarded.replace(/"/g, '""')}"`;
}

function statusPill(status: JobPostingRow['status']): string {
  if (status === 'open') return 'pill pill-green';
  if (status === 'paused') return 'pill pill-orange';
  if (status === 'closed') return 'pill pill-red';
  return 'pill pill-muted';
}

function appStatusMeta(status: JobApplicationRow['status']) {
  return APP_STATUSES.find((s) => s.value === status) || APP_STATUSES[0];
}

function formatFileSize(bytes?: number | null): string {
  if (!bytes || bytes <= 0) return '';
  if (bytes < 1024) return `${bytes} B`;
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(0)} KB`;
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

export function JobsView({
  onToast,
  onCountsChanged,
}: {
  onToast: (msg: string) => void;
  onCountsChanged?: () => void;
}) {
  const [subTab, setSubTab] = useState<'roles' | 'applicants'>('roles');
  const [jobs, setJobs] = useState<JobPostingRow[]>([]);
  const [apps, setApps] = useState<JobApplicationRow[]>([]);
  const [jobsLoading, setJobsLoading] = useState(false);
  const [appsLoading, setAppsLoading] = useState(false);

  const [roleStatus, setRoleStatus] = useState('all');
  const [roleQuery, setRoleQuery] = useState('');

  const [appStatus, setAppStatus] = useState('all');
  const [appJobFilter, setAppJobFilter] = useState('all');
  const [appQuery, setAppQuery] = useState('');

  // Role Editor state
  const [editing, setEditing] = useState<JobPostingRow | 'new' | null>(null);
  const [previewMode, setPreviewMode] = useState(false);
  const [savingRole, setSavingRole] = useState(false);
  const [formId, setFormId] = useState<string | null>(null);
  const [formTitle, setFormTitle] = useState('');
  const [formSlug, setFormSlug] = useState('');
  const [formTeam, setFormTeam] = useState(TEAMS[0]);
  const [formLocation, setFormLocation] = useState('Lagos / Remote');
  const [formMode, setFormMode] = useState<JobPostingRow['work_mode']>('remote');
  const [formType, setFormType] = useState<JobPostingRow['employment_type']>('Full-time');
  const [formLevel, setFormLevel] = useState('Senior / 4+ yrs');
  const [formComp, setFormComp] = useState('Competitive + Equity');
  const [formDeadline, setFormDeadline] = useState('');
  const [formSort, setFormSort] = useState('50');
  const [formFeatured, setFormFeatured] = useState(false);
  const [formStatus, setFormStatus] = useState<JobPostingRow['status']>('open');
  const [formSummary, setFormSummary] = useState('');
  const [formDesc, setFormDesc] = useState('');
  const [formResp, setFormResp] = useState('');
  const [formReq, setFormReq] = useState('');
  const [formBen, setFormBen] = useState('');

  // Applicant Drawer / Modal state
  const [selectedApp, setSelectedApp] = useState<JobApplicationRow | null>(null);
  const [appEditStatus, setAppEditStatus] = useState<JobApplicationRow['status']>('new');
  const [appEditRating, setAppEditRating] = useState<number>(0);
  const [appEditNotes, setAppEditNotes] = useState('');
  const [savingApp, setSavingApp] = useState(false);
  const [resumeLoading, setResumeLoading] = useState(false);

  const loadJobs = async (st = roleStatus, q = roleQuery) => {
    setJobsLoading(true);
    const res = await adminFetch<{ ok: boolean; data?: JobPostingRow[] }>(
      `/v1/admin/jobs?status=${encodeURIComponent(st)}&q=${encodeURIComponent(q.trim())}&limit=200`,
    );
    setJobsLoading(false);
    if (res.ok) setJobs(Array.isArray(res.data?.data) ? res.data.data : []);
    else onToast(res.error);
  };

  const loadApps = async (jobId = appJobFilter, st = appStatus, q = appQuery) => {
    setAppsLoading(true);
    const qs = new URLSearchParams({ status: st, q: q.trim(), limit: '300' });
    if (jobId && jobId !== 'all') qs.set('job_id', jobId);
    const res = await adminFetch<{ ok: boolean; data?: JobApplicationRow[] }>(
      `/v1/admin/job-applications?${qs.toString()}`,
    );
    setAppsLoading(false);
    if (res.ok) setApps(Array.isArray(res.data?.data) ? res.data.data : []);
    else onToast(res.error);
  };

  useEffect(() => {
    void loadJobs(roleStatus, roleQuery);
  }, [roleStatus]);

  useEffect(() => {
    void loadApps(appJobFilter, appStatus, appQuery);
  }, [appJobFilter, appStatus]);

  const stats = useMemo(() => {
    const openRoles = jobs.filter((j) => j.status === 'open').length;
    const draftRoles = jobs.filter((j) => j.status === 'draft').length;
    const totalApps = apps.filter((a) => a.status !== 'withdrawn').length;
    const newApps = apps.filter((a) => a.status === 'new').length;
    return { openRoles, draftRoles, totalApps, newApps };
  }, [jobs, apps]);

  const openRoleEditor = (row: JobPostingRow | 'new') => {
    setEditing(row);
    setPreviewMode(false);
    if (row === 'new') {
      setFormId(null);
      setFormTitle('');
      setFormSlug('');
      setFormTeam(TEAMS[0]);
      setFormLocation('Lagos / Remote');
      setFormMode('remote');
      setFormType('Full-time');
      setFormLevel('Mid-Senior');
      setFormComp('Competitive + Equity');
      setFormDeadline('');
      setFormSort('100');
      setFormFeatured(false);
      setFormStatus('open');
      setFormSummary('');
      setFormDesc('');
      setFormResp('');
      setFormReq('');
      setFormBen('');
    } else {
      setFormId(row.id);
      setFormTitle(row.title);
      setFormSlug(row.slug);
      setFormTeam(row.team);
      setFormLocation(row.location);
      setFormMode(row.work_mode);
      setFormType(row.employment_type);
      setFormLevel(row.experience_level || '');
      setFormComp(row.compensation_range || '');
      setFormDeadline(row.application_deadline || '');
      setFormSort(String(row.sort_order ?? 100));
      setFormFeatured(Boolean(row.featured));
      setFormStatus(row.status);
      setFormSummary(row.summary || '');
      setFormDesc(row.description_markdown || '');
      setFormResp(Array.isArray(row.responsibilities) ? row.responsibilities.join('\n') : '');
      setFormReq(Array.isArray(row.requirements) ? row.requirements.join('\n') : '');
      setFormBen(Array.isArray(row.benefits) ? row.benefits.join('\n') : '');
    }
  };

  const handleSaveRole = async (nextStatus?: JobPostingRow['status']) => {
    if (formTitle.trim().length < 2) {
      onToast('Role title must be at least 2 characters.');
      return;
    }
    if (formSummary.trim().length < 10) {
      onToast('Short summary must be at least 10 characters.');
      return;
    }
    setSavingRole(true);
    const statusToSave = nextStatus || formStatus;
    const splitLines = (s: string) =>
      s
        .split(/\r?\n/)
        .map((x) => x.replace(/^[-*•]\s*/, '').trim())
        .filter(Boolean);
    const res = await adminFetch<{ ok: boolean; job?: JobPostingRow; error?: string }>('/v1/admin/jobs', {
      method: 'POST',
      body: JSON.stringify({
        id: formId || undefined,
        slug: formSlug.trim() || slugify(formTitle),
        title: formTitle.trim(),
        team: formTeam.trim(),
        location: formLocation.trim() || 'Lagos / Remote',
        work_mode: formMode,
        employment_type: formType,
        experience_level: formLevel.trim() || 'Mid-Senior',
        compensation_range: formComp.trim(),
        summary: formSummary.trim(),
        description_markdown: formDesc.trim(),
        responsibilities: splitLines(formResp),
        requirements: splitLines(formReq),
        benefits: splitLines(formBen),
        application_deadline: formDeadline.trim() || null,
        featured: formFeatured,
        status: statusToSave,
        sort_order: Number(formSort) || 100,
      }),
    });
    setSavingRole(false);
    if (!res.ok) {
      onToast(res.error);
      return;
    }
    onToast(formId ? `Updated "${formTitle.trim()}"` : `Published "${formTitle.trim()}" (${statusToSave})`);
    setEditing(null);
    void loadJobs();
    onCountsChanged?.();
  };

  const quickToggleJobStatus = async (row: JobPostingRow, nextStatus: JobPostingRow['status']) => {
    const res = await adminFetch('/v1/admin/jobs', {
      method: 'POST',
      body: JSON.stringify({
        ...row,
        status: nextStatus,
      }),
    });
    if (!res.ok) {
      onToast(res.error);
      return;
    }
    onToast(`${row.title} marked ${nextStatus}`);
    void loadJobs();
    onCountsChanged?.();
  };

  const handleDeleteRole = async (row: JobPostingRow) => {
    if (!window.confirm(`Delete "${row.title}" and all ${row.applications_count} associated applications?`)) return;
    const res = await adminFetch(`/v1/admin/jobs?id=${encodeURIComponent(row.id)}`, { method: 'DELETE' });
    if (!res.ok) {
      onToast(res.error);
      return;
    }
    onToast(`Deleted "${row.title}"`);
    void loadJobs();
    void loadApps();
    onCountsChanged?.();
  };

  const openApplicantModal = (app: JobApplicationRow) => {
    setSelectedApp(app);
    setAppEditStatus(app.status);
    setAppEditRating(Number(app.rating || 0));
    setAppEditNotes(app.reviewer_notes || '');
  };

  const handleSaveApplicant = async () => {
    if (!selectedApp) return;
    setSavingApp(true);
    const res = await adminFetch<{ ok: boolean; application?: JobApplicationRow }>('/v1/admin/job-applications', {
      method: 'PATCH',
      body: JSON.stringify({
        id: selectedApp.id,
        status: appEditStatus,
        rating: appEditRating > 0 ? appEditRating : null,
        clear_rating: appEditRating === 0,
        reviewer_notes: appEditNotes,
      }),
    });
    setSavingApp(false);
    if (!res.ok) {
      onToast(res.error);
      return;
    }
    onToast(`Updated ${selectedApp.full_name} → ${appEditStatus}`);
    setSelectedApp(null);
    void loadApps();
    void loadJobs();
    onCountsChanged?.();
  };

  const quickUpdateAppStatus = async (app: JobApplicationRow, nextStatus: JobApplicationRow['status']) => {
    const res = await adminFetch('/v1/admin/job-applications', {
      method: 'PATCH',
      body: JSON.stringify({ id: app.id, status: nextStatus }),
    });
    if (!res.ok) {
      onToast(res.error);
      return;
    }
    onToast(`${app.full_name} → ${nextStatus}`);
    void loadApps();
    void loadJobs();
    onCountsChanged?.();
  };

  const handleOpenResume = async (app: JobApplicationRow) => {
    if (app.resume_storage_path) {
      setResumeLoading(true);
      const res = await adminFetch<{ ok: boolean; signedUrl?: string }>(
        `/v1/admin/job-applications/resume-url?path=${encodeURIComponent(app.resume_storage_path)}`,
      );
      setResumeLoading(false);
      if (!res.ok || !res.data?.signedUrl) {
        onToast(res.ok ? 'Could not generate resume link.' : res.error);
        return;
      }
      window.open(res.data.signedUrl, '_blank', 'noopener,noreferrer');
      return;
    }
    if (app.resume_url) {
      window.open(app.resume_url, '_blank', 'noopener,noreferrer');
    }
  };

  const handleDeleteApp = async (app: JobApplicationRow) => {
    if (!window.confirm(`Permanently delete application ${app.reference_code} from ${app.full_name}?`)) return;
    const res = await adminFetch(`/v1/admin/job-applications?id=${encodeURIComponent(app.id)}`, { method: 'DELETE' });
    if (!res.ok) {
      onToast(res.error);
      return;
    }
    if (selectedApp?.id === app.id) setSelectedApp(null);
    onToast(`Deleted ${app.reference_code}`);
    void loadApps();
    void loadJobs();
    onCountsChanged?.();
  };

  const exportAppsCsv = () => {
    const header = [
      'Ref', 'Role', 'Team', 'Full Name', 'Email', 'Phone', 'Location',
      'Experience', 'Availability', 'Salary Expectation', 'Status', 'Rating',
      'LinkedIn', 'Portfolio', 'GitHub', 'Resume File', 'Resume URL', 'Submitted',
    ];
    const lines = [
      header.map(csvSafe).join(','),
      ...apps.map((a) =>
        [
          a.reference_code, a.job_title || '', a.job_team || '', a.full_name, a.email,
          a.phone_e164 || '', a.location, a.years_experience, a.availability,
          a.salary_expectation, a.status, a.rating || '', a.linkedin_url || '',
          a.portfolio_url || '', a.github_url || '', a.resume_filename || '',
          a.resume_url || '', a.created_at,
        ].map(csvSafe).join(','),
      ),
    ];
    const blob = new Blob([lines.join('\n')], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `kruz-applicants-${new Date().toISOString().slice(0, 10)}.csv`;
    a.click();
    URL.revokeObjectURL(url);
    onToast(`Exported ${apps.length} applications`);
  };

  // Full-screen role editor view
  if (editing !== null) {
    const splitPreview = (s: string) =>
      s.split(/\r?\n/).map((x) => x.replace(/^[-*•]\s*/, '').trim()).filter(Boolean);
    return (
      <div className="dash-stack">
        <div className="obs-card" style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: 10 }}>
          <div style={{ display: 'flex', alignItems: 'center', gap: 10 }}>
            <button type="button" className="btn btn-ghost btn-sm" onClick={() => setEditing(null)}>
              <ArrowLeft size={14} /> Back to Roles
            </button>
            <strong style={{ fontSize: 15 }}>
              {formId ? `Edit Role · ${formTitle || 'Untitled'}` : 'Post New Open Role'}
            </strong>
          </div>
          <div style={{ display: 'flex', alignItems: 'center', gap: 8, flexWrap: 'wrap' }}>
            <button type="button" className="btn btn-ghost btn-sm" onClick={() => setPreviewMode((p) => !p)}>
              {previewMode ? <PencilSimple size={14} /> : <Eye size={14} />}
              {previewMode ? 'Edit Fields' : 'Preview Card'}
            </button>
            <button type="button" className="btn btn-ghost btn-sm" disabled={savingRole} onClick={() => void handleSaveRole('draft')}>
              <FloppyDisk size={14} /> Save Draft
            </button>
            <button type="button" className="btn btn-primary btn-sm" disabled={savingRole} onClick={() => void handleSaveRole('open')}>
              <Globe size={14} weight="bold" /> {savingRole ? 'Saving...' : 'Publish Open'}
            </button>
          </div>
        </div>

        {previewMode ? (
          <div className="obs-card" style={{ background: '#FFFFFF', color: '#0C0C0E', borderRadius: 24, padding: 28 }}>
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8, fontSize: 12, fontWeight: 700, marginBottom: 10 }}>
              <span style={{ background: '#FF5A36', color: '#0C0C0E', padding: '4px 12px', borderRadius: 999 }}>{formTeam}</span>
              <span style={{ background: '#F3F3F3', padding: '4px 12px', borderRadius: 999 }}>{formLocation} · {formMode}</span>
              <span style={{ background: '#F3F3F3', padding: '4px 12px', borderRadius: 999 }}>{formType}</span>
              {formComp && <span style={{ background: '#0C0C0E', color: '#FFF', padding: '4px 12px', borderRadius: 999 }}>{formComp}</span>}
            </div>
            <h2 style={{ fontSize: 30, fontWeight: 900, margin: '8px 0' }}>{formTitle || 'Untitled Role'}</h2>
            <p style={{ color: '#444', fontSize: 15, lineHeight: 1.6 }}>{formSummary || 'Short role summary appears here.'}</p>
            {formDesc && <p style={{ color: '#333', fontSize: 14, lineHeight: 1.7, marginTop: 14, whiteSpace: 'pre-wrap' }}>{formDesc}</p>}
            {splitPreview(formResp).length > 0 && (
              <div style={{ marginTop: 18 }}>
                <strong style={{ fontSize: 14 }}>What you&apos;ll do</strong>
                <ul style={{ marginTop: 8, paddingLeft: 20, color: '#333', lineHeight: 1.65, fontSize: 14 }}>
                  {splitPreview(formResp).map((item, idx) => <li key={idx}>{item}</li>)}
                </ul>
              </div>
            )}
            {splitPreview(formReq).length > 0 && (
              <div style={{ marginTop: 18 }}>
                <strong style={{ fontSize: 14 }}>What we&apos;re looking for</strong>
                <ul style={{ marginTop: 8, paddingLeft: 20, color: '#333', lineHeight: 1.65, fontSize: 14 }}>
                  {splitPreview(formReq).map((item, idx) => <li key={idx}>{item}</li>)}
                </ul>
              </div>
            )}
            {splitPreview(formBen).length > 0 && (
              <div style={{ marginTop: 18 }}>
                <strong style={{ fontSize: 14 }}>Benefits &amp; perks</strong>
                <ul style={{ marginTop: 8, paddingLeft: 20, color: '#333', lineHeight: 1.65, fontSize: 14 }}>
                  {splitPreview(formBen).map((item, idx) => <li key={idx}>{item}</li>)}
                </ul>
              </div>
            )}
          </div>
        ) : (
          <div className="obs-card" style={{ display: 'flex', flexDirection: 'column', gap: 14 }}>
            <div className="editor-meta-grid-3">
              <div className="field">
                <label>Role Title *</label>
                <input
                  className="input"
                  value={formTitle}
                  onChange={(e) => {
                    const next = e.target.value;
                    setFormTitle(next);
                    if (!formId) setFormSlug(slugify(next));
                  }}
                  placeholder="e.g. Senior Backend Engineer"
                />
              </div>
              <div className="field">
                <label>URL Slug</label>
                <input
                  className="input"
                  value={formSlug}
                  onChange={(e) => setFormSlug(slugify(e.target.value))}
                  placeholder="senior-backend-engineer"
                />
              </div>
              <div className="field">
                <label>Team / Department</label>
                <KruzSelect
                  value={formTeam}
                  onChange={setFormTeam}
                  searchable
                  ariaLabel="Team"
                  options={Array.from(new Set([...TEAMS, formTeam])).map((t) => ({ value: t, label: t }))}
                />
              </div>
            </div>

            <div className="editor-meta-grid-3">
              <div className="field">
                <label>Location</label>
                <input className="input" value={formLocation} onChange={(e) => setFormLocation(e.target.value)} placeholder="Lagos / Remote" />
              </div>
              <div className="field">
                <label>Work Mode</label>
                <KruzSelect
                  value={formMode}
                  onChange={(v) => setFormMode(v as JobPostingRow['work_mode'])}
                  options={[
                    { value: 'remote', label: 'Remote' },
                    { value: 'hybrid', label: 'Hybrid' },
                    { value: 'onsite', label: 'On-site' },
                  ]}
                />
              </div>
              <div className="field">
                <label>Employment Type</label>
                <KruzSelect
                  value={formType}
                  onChange={(v) => setFormType(v as JobPostingRow['employment_type'])}
                  options={[
                    { value: 'Full-time', label: 'Full-time' },
                    { value: 'Part-time', label: 'Part-time' },
                    { value: 'Contract', label: 'Contract' },
                    { value: 'Internship', label: 'Internship' },
                    { value: 'Fellowship', label: 'Fellowship' },
                  ]}
                />
              </div>
            </div>

            <div className="editor-meta-grid-3">
              <div className="field">
                <label>Experience Level</label>
                <input className="input" value={formLevel} onChange={(e) => setFormLevel(e.target.value)} placeholder="Senior / 4+ yrs" />
              </div>
              <div className="field">
                <label>Compensation Range</label>
                <input className="input" value={formComp} onChange={(e) => setFormComp(e.target.value)} placeholder="₦1.5M–₦2.5M / mo + Equity" />
              </div>
              <div className="field">
                <label>Status</label>
                <KruzSelect
                  value={formStatus}
                  onChange={(v) => setFormStatus(v as JobPostingRow['status'])}
                  options={[
                    { value: 'open', label: 'Open (Accepting applications)', dotColor: '#34d399' },
                    { value: 'draft', label: 'Draft (Hidden)', dotColor: '#71717a' },
                    { value: 'paused', label: 'Paused', dotColor: '#FF4F04' },
                    { value: 'closed', label: 'Closed', dotColor: '#f87171' },
                  ]}
                />
              </div>
            </div>

            <div className="editor-meta-grid-3">
              <div className="field">
                <label>Application Deadline (optional)</label>
                <input className="input" type="date" value={formDeadline} onChange={(e) => setFormDeadline(e.target.value)} />
              </div>
              <div className="field">
                <label>Sort Order (lower appears first)</label>
                <input className="input" type="number" value={formSort} onChange={(e) => setFormSort(e.target.value)} />
              </div>
              <div className="field" style={{ justifyContent: 'flex-end' }}>
                <label style={{ display: 'inline-flex', alignItems: 'center', gap: 8, paddingTop: 24, cursor: 'pointer' }}>
                  <input type="checkbox" checked={formFeatured} onChange={(e) => setFormFeatured(e.target.checked)} />
                  <span>Feature this role at the top</span>
                </label>
              </div>
            </div>

            <div className="field">
              <label>Short Card Summary * (shown in Careers list)</label>
              <textarea className="textarea" rows={2} value={formSummary} onChange={(e) => setFormSummary(e.target.value)} placeholder="One crisp sentence describing what this person owns..." />
            </div>

            <div className="field">
              <label>Full Role Description (optional)</label>
              <textarea className="textarea" rows={4} value={formDesc} onChange={(e) => setFormDesc(e.target.value)} placeholder="Overview of the team, mission, and scope of the role..." />
            </div>

            <div className="editor-meta-grid-3">
              <div className="field">
                <label>Responsibilities (one per line)</label>
                <textarea className="textarea" rows={5} value={formResp} onChange={(e) => setFormResp(e.target.value)} placeholder="Own Jetpack Compose architecture&#10;Partner with backend & Rust teams" />
              </div>
              <div className="field">
                <label>Requirements (one per line)</label>
                <textarea className="textarea" rows={5} value={formReq} onChange={(e) => setFormReq(e.target.value)} placeholder="4+ years shipping production apps&#10;Strong systems intuition" />
              </div>
              <div className="field">
                <label>Benefits &amp; Perks (one per line)</label>
                <textarea className="textarea" rows={5} value={formBen} onChange={(e) => setFormBen(e.target.value)} placeholder="Remote-first flexibility&#10;Equity ownership in Kruz" />
              </div>
            </div>

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: 8, paddingTop: 6 }}>
              <button type="button" className="btn btn-ghost" onClick={() => setEditing(null)}>Cancel</button>
              <button type="button" className="btn btn-primary" disabled={savingRole} onClick={() => void handleSaveRole()}>
                <FloppyDisk size={14} /> {savingRole ? 'Saving...' : formId ? 'Save Changes' : 'Create Role'}
              </button>
            </div>
          </div>
        )}
      </div>
    );
  }

  return (
    <div className="dash-stack">
      {/* Top KPI Row */}
      <div className="kpi-grid-obs">
        <div className="obs-card kpi-obs">
          <div className="kpi-obs-top"><span className="kpi-obs-label">Open Roles</span><span className="delta-pill is-up">Live</span></div>
          <div className="kpi-obs-row"><span className="kpi-obs-value">{stats.openRoles}</span><span className="kpi-obs-meta">{stats.draftRoles} drafts</span></div>
        </div>
        <div className="obs-card kpi-obs">
          <div className="kpi-obs-top"><span className="kpi-obs-label">Total Postings</span></div>
          <div className="kpi-obs-row"><span className="kpi-obs-value">{jobs.length}</span><span className="kpi-obs-meta">all statuses</span></div>
        </div>
        <div className="obs-card kpi-obs">
          <div className="kpi-obs-top"><span className="kpi-obs-label">Applicants</span></div>
          <div className="kpi-obs-row"><span className="kpi-obs-value">{stats.totalApps}</span><span className="kpi-obs-meta">active pipeline</span></div>
        </div>
        <div className="obs-card kpi-obs">
          <div className="kpi-obs-top"><span className="kpi-obs-label">New Applications</span>{stats.newApps > 0 && <span className="delta-pill is-brand">Needs review</span>}</div>
          <div className="kpi-obs-row"><span className="kpi-obs-value" style={{ color: stats.newApps > 0 ? 'var(--brand)' : undefined }}>{stats.newApps}</span></div>
        </div>
      </div>

      {/* Sub-tab switch */}
      <div className="obs-card" style={{ padding: '10px 14px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: 10 }}>
        <div className="seg-group">
          <button type="button" className={`seg-btn ${subTab === 'roles' ? 'is-active' : ''}`} onClick={() => setSubTab('roles')}>
            <Briefcase size={13} style={{ verticalAlign: -2, marginRight: 5 }} />
            Job Postings ({jobs.length})
          </button>
          <button type="button" className={`seg-btn ${subTab === 'applicants' ? 'is-active' : ''}`} onClick={() => setSubTab('applicants')}>
            <Users size={13} style={{ verticalAlign: -2, marginRight: 5 }} />
            Applications ({apps.length})
          </button>
        </div>
        <div style={{ display: 'flex', gap: 8, flexWrap: 'wrap' }}>
          {subTab === 'applicants' && (
            <button type="button" className="btn btn-solid btn-sm" onClick={exportAppsCsv} disabled={apps.length === 0}>
              <DownloadSimple size={14} weight="bold" /> Export CSV
            </button>
          )}
          <button type="button" className="btn btn-primary btn-sm" onClick={() => openRoleEditor('new')}>
            <Plus size={14} weight="bold" /> Post New Role
          </button>
        </div>
      </div>

      {subTab === 'roles' ? (
        <div className="obs-card">
          <div className="toolbar" style={{ marginBottom: 14 }}>
            <div className="search-input-wrap" style={{ flex: 1, maxWidth: 320 }}>
              <MagnifyingGlass size={14} className="search-input-icon" />
              <input
                className="input search-input-pad"
                placeholder="Search title, team, location..."
                value={roleQuery}
                onChange={(e) => setRoleQuery(e.target.value)}
                onKeyDown={(e) => { if (e.key === 'Enter') void loadJobs(); }}
              />
            </div>
            <KruzSelect
              value={roleStatus}
              onChange={setRoleStatus}
              ariaLabel="Filter role status"
              options={[
                { value: 'all', label: 'All statuses' },
                { value: 'open', label: 'Open', dotColor: '#34d399' },
                { value: 'draft', label: 'Draft', dotColor: '#71717a' },
                { value: 'paused', label: 'Paused', dotColor: '#FF4F04' },
                { value: 'closed', label: 'Closed', dotColor: '#f87171' },
              ]}
            />
            <button type="button" className="btn btn-ghost btn-sm" onClick={() => void loadJobs()} disabled={jobsLoading}>
              {jobsLoading ? 'Loading...' : 'Search'}
            </button>
          </div>

          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Role</th>
                  <th>Team</th>
                  <th>Location</th>
                  <th>Applicants</th>
                  <th>Status</th>
                  <th style={{ textAlign: 'right' }}>Actions</th>
                </tr>
              </thead>
              <tbody>
                {jobs.length === 0 ? (
                  <tr><td colSpan={6} style={{ textAlign: 'center', color: 'var(--ink-muted)', padding: 32 }}>No job postings found. Click &ldquo;Post New Role&rdquo; to publish one.</td></tr>
                ) : (
                  jobs.map((job) => (
                    <tr key={job.id}>
                      <td>
                        <div style={{ display: 'flex', alignItems: 'center', gap: 6 }}>
                          <strong>{job.title}</strong>
                          {job.featured && <Star size={12} weight="fill" color="#FF4F04" />}
                        </div>
                        <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>
                          {job.employment_type}{job.compensation_range ? ` · ${job.compensation_range}` : ''}
                        </div>
                      </td>
                      <td><span className="pill pill-muted">{job.team}</span></td>
                      <td style={{ fontSize: 12.5 }}>
                        <span style={{ display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                          <MapPin size={12} /> {job.location}
                        </span>
                        <div style={{ fontSize: 11, color: 'var(--ink-muted)', textTransform: 'capitalize' }}>{job.work_mode}</div>
                      </td>
                      <td>
                        <button
                          type="button"
                          className="btn btn-ghost btn-sm"
                          style={{ padding: '4px 10px' }}
                          onClick={() => {
                            setAppJobFilter(job.id);
                            setSubTab('applicants');
                          }}
                        >
                          {job.applications_count}
                          {(job.new_applications_count ?? 0) > 0 && (
                            <span style={{ marginLeft: 5, color: 'var(--brand)', fontWeight: 700 }}>
                              ({job.new_applications_count} new)
                            </span>
                          )}
                        </button>
                      </td>
                      <td><span className={statusPill(job.status)}>{job.status}</span></td>
                      <td style={{ textAlign: 'right' }}>
                        <KruzActionMenu
                          ariaLabel={`Actions for ${job.title}`}
                          items={[
                            { label: 'Edit Role', icon: <PencilSimple size={14} />, onClick: () => openRoleEditor(job) },
                            {
                              label: 'View Applicants',
                              icon: <Users size={14} />,
                              onClick: () => {
                                setAppJobFilter(job.id);
                                setSubTab('applicants');
                              },
                            },
                            ...(job.status !== 'open' ? [{ label: 'Publish Open', icon: <Check size={14} />, onClick: () => void quickToggleJobStatus(job, 'open') }] : []),
                            ...(job.status === 'open' ? [{ label: 'Pause Role', icon: <Globe size={14} />, onClick: () => void quickToggleJobStatus(job, 'paused') }] : []),
                            ...(job.status !== 'closed' ? [{ label: 'Close Role', icon: <X size={14} />, onClick: () => void quickToggleJobStatus(job, 'closed') }] : []),
                            { label: 'Delete Role', icon: <Trash size={14} />, danger: true, onClick: () => void handleDeleteRole(job) },
                          ]}
                        />
                      </td>
                    </tr>
                  ))
                )}
              </tbody>
            </table>
          </div>
        </div>
      ) : (
        <div className="obs-card">
          <div className="toolbar" style={{ marginBottom: 14 }}>
            <div className="search-input-wrap" style={{ flex: 1, maxWidth: 280 }}>
              <MagnifyingGlass size={14} className="search-input-icon" />
              <input
                className="input search-input-pad"
                placeholder="Search name, email, ref..."
                value={appQuery}
                onChange={(e) => setAppQuery(e.target.value)}
                onKeyDown={(e) => { if (e.key === 'Enter') void loadApps(); }}
              />
            </div>
            <KruzSelect
              value={appJobFilter}
              onChange={setAppJobFilter}
              ariaLabel="Filter by role"
              searchable
              options={[
                { value: 'all', label: 'All roles' },
                ...jobs.map((j) => ({ value: j.id, label: j.title })),
              ]}
            />
            <KruzSelect
              value={appStatus}
              onChange={setAppStatus}
              ariaLabel="Filter application status"
              options={[
                { value: 'all', label: 'All stages' },
                ...APP_STATUSES.map((s) => ({ value: s.value, label: s.label, dotColor: s.color })),
              ]}
            />
            <button type="button" className="btn btn-ghost btn-sm" onClick={() => void loadApps()} disabled={appsLoading}>
              {appsLoading ? 'Loading...' : 'Search'}
            </button>
          </div>

          <div className="table-wrap">
            <table>
              <thead>
                <tr>
                  <th>Candidate</th>
                  <th>Role</th>
                  <th>Resume</th>
                  <th>Stage</th>
                  <th>Rating</th>
                  <th>Submitted</th>
                  <th style={{ textAlign: 'right' }}>Actions</th>
                </tr>
              </thead>
              <tbody>
                {apps.length === 0 ? (
                  <tr><td colSpan={7} style={{ textAlign: 'center', color: 'var(--ink-muted)', padding: 32 }}>No job applications match your filters yet.</td></tr>
                ) : (
                  apps.map((a) => {
                    const st = appStatusMeta(a.status);
                    return (
                      <tr key={a.id}>
                        <td>
                          <button
                            type="button"
                            onClick={() => openApplicantModal(a)}
                            style={{ background: 'none', border: 'none', color: 'inherit', textAlign: 'left', padding: 0, cursor: 'pointer' }}
                          >
                            <strong>{a.full_name}</strong>
                            <div style={{ fontSize: 11.5, color: 'var(--ink-muted)' }}>{a.email} · {a.reference_code}</div>
                          </button>
                        </td>
                        <td>
                          <div style={{ fontWeight: 600, fontSize: 13 }}>{a.job_title || 'Role'}</div>
                          <div style={{ fontSize: 11, color: 'var(--ink-muted)' }}>{a.job_team || ''}</div>
                        </td>
                        <td>
                          {a.resume_storage_path || a.resume_url ? (
                            <button type="button" className="btn btn-ghost btn-sm" onClick={() => void handleOpenResume(a)}>
                              <FileArrowDown size={13} /> {a.resume_storage_path ? 'CV' : 'Link'}
                            </button>
                          ) : (
                            <span style={{ fontSize: 12, color: 'var(--ink-muted)' }}>—</span>
                          )}
                        </td>
                        <td><span className={st.pill}>{st.label}</span></td>
                        <td>
                          {a.rating ? (
                            <span style={{ display: 'inline-flex', alignItems: 'center', gap: 2, color: '#fbbf24', fontSize: 12.5, fontWeight: 700 }}>
                              <Star size={12} weight="fill" /> {a.rating}/5
                            </span>
                          ) : (
                            <span style={{ fontSize: 12, color: 'var(--ink-muted)' }}>—</span>
                          )}
                        </td>
                        <td style={{ fontSize: 12, color: 'var(--ink-muted)', whiteSpace: 'nowrap' }}>
                          {String(a.created_at || '').slice(0, 10)}
                        </td>
                        <td style={{ textAlign: 'right' }}>
                          <KruzActionMenu
                            ariaLabel={`Actions for ${a.full_name}`}
                            items={[
                              { label: 'Review Application', icon: <Eye size={14} />, onClick: () => openApplicantModal(a) },
                              { label: 'Move to Reviewing', onClick: () => void quickUpdateAppStatus(a, 'reviewing') },
                              { label: 'Shortlist', icon: <Check size={14} />, onClick: () => void quickUpdateAppStatus(a, 'shortlisted') },
                              { label: 'Schedule Interview', onClick: () => void quickUpdateAppStatus(a, 'interview') },
                              { label: 'Mark Hired', onClick: () => void quickUpdateAppStatus(a, 'hired') },
                              { label: 'Reject', onClick: () => void quickUpdateAppStatus(a, 'rejected') },
                              { label: 'Delete Application', icon: <Trash size={14} />, danger: true, onClick: () => void handleDeleteApp(a) },
                            ]}
                          />
                        </td>
                      </tr>
                    );
                  })
                )}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* Applicant Review Modal */}
      {selectedApp && (
        <div className="modal-backdrop" onClick={() => setSelectedApp(null)}>
          <div className="modal-card" style={{ maxWidth: 640, maxHeight: '90vh', overflowY: 'auto' }} onClick={(e) => e.stopPropagation()}>
            <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start', gap: 10 }}>
              <div>
                <div style={{ fontSize: 11.5, color: 'var(--brand)', fontWeight: 700, fontFamily: 'monospace' }}>{selectedApp.reference_code}</div>
                <h2 style={{ margin: '2px 0 0', fontSize: 20 }}>{selectedApp.full_name}</h2>
                <div style={{ fontSize: 13, color: 'var(--ink-muted)', marginTop: 2 }}>
                  Applied for <strong style={{ color: 'var(--ink-primary)' }}>{selectedApp.job_title}</strong> · {String(selectedApp.created_at || '').slice(0, 10)}
                </div>
              </div>
              <button type="button" className="btn btn-ghost btn-sm" onClick={() => setSelectedApp(null)} aria-label="Close">
                <X size={16} />
              </button>
            </div>

            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(180px, 1fr))', gap: 10, padding: 12, borderRadius: 12, background: 'var(--bg-canvas)', fontSize: 12.5 }}>
              <div>
                <div style={{ color: 'var(--ink-muted)', fontSize: 11 }}>Email</div>
                <a href={`mailto:${selectedApp.email}`} style={{ color: 'var(--brand)', display: 'inline-flex', alignItems: 'center', gap: 4 }}>
                  <EnvelopeSimple size={13} /> {selectedApp.email}
                </a>
              </div>
              {selectedApp.phone_e164 && (
                <div>
                  <div style={{ color: 'var(--ink-muted)', fontSize: 11 }}>Phone</div>
                  <div>{selectedApp.phone_e164}</div>
                </div>
              )}
              {selectedApp.location && (
                <div>
                  <div style={{ color: 'var(--ink-muted)', fontSize: 11 }}>Location</div>
                  <div>{selectedApp.location}</div>
                </div>
              )}
              {selectedApp.years_experience && (
                <div>
                  <div style={{ color: 'var(--ink-muted)', fontSize: 11 }}>Experience</div>
                  <div>{selectedApp.years_experience}</div>
                </div>
              )}
              {selectedApp.availability && (
                <div>
                  <div style={{ color: 'var(--ink-muted)', fontSize: 11 }}>Availability</div>
                  <div>{selectedApp.availability}</div>
                </div>
              )}
              {selectedApp.salary_expectation && (
                <div>
                  <div style={{ color: 'var(--ink-muted)', fontSize: 11 }}>Expectation</div>
                  <div>{selectedApp.salary_expectation}</div>
                </div>
              )}
            </div>

            {/* Links & Resume */}
            <div style={{ display: 'flex', flexWrap: 'wrap', gap: 8 }}>
              {(selectedApp.resume_storage_path || selectedApp.resume_url) && (
                <button type="button" className="btn btn-primary btn-sm" disabled={resumeLoading} onClick={() => void handleOpenResume(selectedApp)}>
                  <FileArrowDown size={14} weight="bold" />
                  {resumeLoading
                    ? 'Opening...'
                    : selectedApp.resume_filename
                      ? `${selectedApp.resume_filename} ${formatFileSize(selectedApp.resume_size_bytes)}`
                      : 'Open Resume / CV'}
                </button>
              )}
              {selectedApp.linkedin_url && (
                <a className="btn btn-ghost btn-sm" href={selectedApp.linkedin_url} target="_blank" rel="noreferrer">
                  <LinkSimple size={14} /> LinkedIn <ArrowSquareOut size={12} />
                </a>
              )}
              {selectedApp.portfolio_url && (
                <a className="btn btn-ghost btn-sm" href={selectedApp.portfolio_url} target="_blank" rel="noreferrer">
                  <Globe size={14} /> Portfolio <ArrowSquareOut size={12} />
                </a>
              )}
              {selectedApp.github_url && (
                <a className="btn btn-ghost btn-sm" href={selectedApp.github_url} target="_blank" rel="noreferrer">
                  <LinkSimple size={14} /> GitHub <ArrowSquareOut size={12} />
                </a>
              )}
            </div>

            {selectedApp.cover_letter && (
              <div className="field">
                <label>Cover Note / Why Kruz</label>
                <div style={{ padding: 12, borderRadius: 12, background: 'var(--bg-canvas)', fontSize: 13.5, lineHeight: 1.65, whiteSpace: 'pre-wrap' }}>
                  {selectedApp.cover_letter}
                </div>
              </div>
            )}

            <div style={{ borderTop: '1px solid var(--border-subtle)', paddingTop: 12, display: 'flex', flexDirection: 'column', gap: 10 }}>
              <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: 10 }}>
                <div className="field">
                  <label>Application Stage</label>
                  <KruzSelect
                    value={appEditStatus}
                    onChange={(v) => setAppEditStatus(v as JobApplicationRow['status'])}
                    options={APP_STATUSES.map((s) => ({ value: s.value, label: s.label, dotColor: s.color }))}
                  />
                </div>
                <div className="field">
                  <label>Candidate Rating</label>
                  <div style={{ display: 'flex', alignItems: 'center', gap: 6, height: 38 }}>
                    {[1, 2, 3, 4, 5].map((n) => (
                      <button
                        key={n}
                        type="button"
                        onClick={() => setAppEditRating(appEditRating === n ? 0 : n)}
                        aria-label={`Rate ${n} stars`}
                        style={{ background: 'none', border: 'none', padding: 2, cursor: 'pointer', color: n <= appEditRating ? '#fbbf24' : 'var(--ink-muted)' }}
                      >
                        <Star size={20} weight={n <= appEditRating ? 'fill' : 'regular'} />
                      </button>
                    ))}
                    {appEditRating > 0 && (
                      <button type="button" className="btn btn-ghost btn-sm" style={{ padding: '2px 8px', fontSize: 11 }} onClick={() => setAppEditRating(0)}>
                        Clear
                      </button>
                    )}
                  </div>
                </div>
              </div>

              <div className="field">
                <label>Internal Reviewer Notes</label>
                <textarea
                  className="textarea"
                  rows={3}
                  value={appEditNotes}
                  onChange={(e) => setAppEditNotes(e.target.value)}
                  placeholder="Feedback from screening call, portfolio notes, next steps..."
                />
              </div>

              <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', gap: 8 }}>
                <button type="button" className="btn btn-danger btn-sm" onClick={() => void handleDeleteApp(selectedApp)}>
                  <Trash size={14} /> Delete
                </button>
                <div style={{ display: 'flex', gap: 8 }}>
                  <button type="button" className="btn btn-ghost" onClick={() => setSelectedApp(null)}>Cancel</button>
                  <button type="button" className="btn btn-primary" disabled={savingApp} onClick={() => void handleSaveApplicant()}>
                    {savingApp ? 'Saving...' : 'Save Review'}
                  </button>
                </div>
              </div>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
