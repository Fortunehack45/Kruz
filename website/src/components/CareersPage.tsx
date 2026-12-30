import React, { useEffect, useMemo, useRef, useState } from 'react';
import {
  ArrowRight,
  Briefcase,
  Calendar,
  Check,
  ChevronDown,
  FileText,
  MapPin,
  Search,
  Sparkles,
  Upload,
  X,
} from 'lucide-react';
import { CAREER_OPENINGS } from '../data/yuboPagesData';
import {
  DIAL_CODES,
  fetchOpenJobPostings,
  submitJobApplication,
} from '../services/kruzWebsiteApi';
import type { JobPosting } from '../services/kruzWebsiteApi';

interface CareersPageProps {
  initialRoleSlug?: string;
  onSelectRoleSlug?: (slug: string | null) => void;
}

const FALLBACK_JOBS: JobPosting[] = CAREER_OPENINGS.map((c) => ({
  id: c.id,
  slug: c.id,
  title: c.title,
  team: c.team,
  location: c.location,
  work_mode: c.location.toLowerCase().includes('hybrid') ? 'hybrid' : 'remote',
  employment_type: c.type,
  experience_level: 'Mid-Senior',
  compensation_range: 'Competitive + Equity',
  summary: c.summary,
  description_markdown: '',
  responsibilities: [],
  requirements: [],
  benefits: [],
  featured: false,
  status: 'open',
}));

function isUuid(v: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(v);
}

function readFileAsDataUrl(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result || ''));
    reader.onerror = () => reject(new Error('Could not read file.'));
    reader.readAsDataURL(file);
  });
}

function formatDeadline(iso?: string | null): string | null {
  if (!iso) return null;
  const d = new Date(`${iso}T00:00:00`);
  if (Number.isNaN(d.getTime())) return null;
  return d.toLocaleDateString('en-US', { month: 'short', day: 'numeric', year: 'numeric' });
}

export function CareersPage({ initialRoleSlug, onSelectRoleSlug }: CareersPageProps) {
  const [jobs, setJobs] = useState<JobPosting[]>([]);
  const [loading, setLoading] = useState(true);
  const [usingFallback, setUsingFallback] = useState(false);

  const [selectedTeam, setSelectedTeam] = useState<string>('All');
  const [selectedMode, setSelectedMode] = useState<string>('all');
  const [searchQuery, setSearchQuery] = useState('');
  const [expandedSlug, setExpandedSlug] = useState<string | null>(initialRoleSlug || null);

  // Application Modal state
  const [applyingJob, setApplyingJob] = useState<JobPosting | null>(null);
  const [fullName, setFullName] = useState('');
  const [email, setEmail] = useState('');
  const [dialCode, setDialCode] = useState('+234');
  const [phone, setPhone] = useState('');
  const [location, setLocation] = useState('');
  const [yearsExperience, setYearsExperience] = useState('');
  const [availability, setAvailability] = useState('');
  const [salaryExpectation, setSalaryExpectation] = useState('');
  const [linkedinUrl, setLinkedinUrl] = useState('');
  const [portfolioUrl, setPortfolioUrl] = useState('');
  const [githubUrl, setGithubUrl] = useState('');
  const [resumeUrl, setResumeUrl] = useState('');
  const [resumeFile, setResumeFile] = useState<File | null>(null);
  const [coverLetter, setCoverLetter] = useState('');
  const [formError, setFormError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);
  const [confirmation, setConfirmation] = useState<{
    roleId: string;
    roleTitle: string;
    referenceCode: string;
  } | null>(null);
  const [submittedRefs, setSubmittedRefs] = useState<Record<string, string>>({});

  const fileInputRef = useRef<HTMLInputElement | null>(null);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    void fetchOpenJobPostings().then((live) => {
      if (cancelled) return;
      if (live) {
        setJobs(live);
        setUsingFallback(false);
        if (initialRoleSlug) {
          const hit = live.find((j) => j.slug.toLowerCase() === initialRoleSlug.toLowerCase());
          if (hit) setExpandedSlug(hit.slug);
        }
      } else {
        setJobs(FALLBACK_JOBS);
        setUsingFallback(true);
      }
      setLoading(false);
    });
    return () => {
      cancelled = true;
    };
  }, [initialRoleSlug]);

  const teams = useMemo(() => {
    const set = new Set<string>(['All']);
    for (const j of jobs) {
      if (j.team) set.add(j.team);
    }
    return Array.from(set);
  }, [jobs]);

  const visibleJobs = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return jobs.filter((role) => {
      if (selectedTeam !== 'All' && role.team !== selectedTeam) return false;
      if (selectedMode !== 'all' && role.work_mode !== selectedMode) return false;
      if (q) {
        const hay = `${role.title} ${role.team} ${role.location} ${role.summary} ${role.employment_type}`.toLowerCase();
        if (!hay.includes(q)) return false;
      }
      return true;
    });
  }, [jobs, selectedTeam, selectedMode, searchQuery]);

  const openApplyModal = (role: JobPosting) => {
    setApplyingJob(role);
    setConfirmation(null);
    setFormError(null);
    onSelectRoleSlug?.(role.slug);
  };

  const closeApplyModal = () => {
    setApplyingJob(null);
    setFormError(null);
    setConfirmation(null);
  };

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0] || null;
    if (!file) {
      setResumeFile(null);
      return;
    }
    const allowed = new Set([
      'application/pdf',
      'application/msword',
      'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
    ]);
    const extOk = /\.(pdf|doc|docx)$/i.test(file.name);
    if (!allowed.has(file.type) && !extOk) {
      setFormError('Please upload a PDF, DOC, or DOCX resume file.');
      setResumeFile(null);
      e.target.value = '';
      return;
    }
    if (file.size > 10 * 1024 * 1024) {
      setFormError('Resume file must be 10 MB or smaller.');
      setResumeFile(null);
      e.target.value = '';
      return;
    }
    setFormError(null);
    setResumeFile(file);
  };

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!applyingJob) return;

    if (fullName.trim().length < 2) {
      setFormError('Please enter your full name.');
      return;
    }
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim())) {
      setFormError('Please enter a valid email address.');
      return;
    }
    const hasLinkOrNote =
      Boolean(resumeFile) ||
      resumeUrl.trim().length > 0 ||
      linkedinUrl.trim().length > 0 ||
      portfolioUrl.trim().length > 0 ||
      githubUrl.trim().length > 0 ||
      coverLetter.trim().length >= 10;
    if (!hasLinkOrNote) {
      setFormError('Please attach your resume, share a portfolio/LinkedIn link, or include a short note about your work.');
      return;
    }

    for (const [label, val] of [
      ['LinkedIn URL', linkedinUrl],
      ['Portfolio URL', portfolioUrl],
      ['GitHub URL', githubUrl],
      ['Resume link', resumeUrl],
    ] as const) {
      const trimmed = val.trim();
      if (trimmed && !/^https?:\/\//i.test(trimmed)) {
        setFormError(`${label} must start with https:// or http://.`);
        return;
      }
    }

    if (!isUuid(applyingJob.id)) {
      setFormError('Applications are temporarily offline. Please email fortunedomination@gmail.com with your CV and role title.');
      return;
    }

    setSubmitting(true);
    setFormError(null);

    let encodedResume: { filename: string; contentType: string; dataUrl: string } | null = null;
    if (resumeFile) {
      try {
        const dataUrl = await readFileAsDataUrl(resumeFile);
        const contentType =
          resumeFile.type ||
          (/\.docx$/i.test(resumeFile.name)
            ? 'application/vnd.openxmlformats-officedocument.wordprocessingml.document'
            : /\.doc$/i.test(resumeFile.name)
              ? 'application/msword'
              : 'application/pdf');
        encodedResume = {
          filename: resumeFile.name,
          contentType,
          dataUrl,
        };
      } catch {
        setSubmitting(false);
        setFormError('Could not read the selected resume file. Try pasting a link instead.');
        return;
      }
    }

    const res = await submitJobApplication({
      jobId: applyingJob.id,
      fullName: fullName.trim(),
      email: email.trim().toLowerCase(),
      dialCode,
      phone: phone.trim() || undefined,
      location: location.trim(),
      linkedinUrl: linkedinUrl.trim() || undefined,
      portfolioUrl: portfolioUrl.trim() || undefined,
      githubUrl: githubUrl.trim() || undefined,
      resumeUrl: resumeUrl.trim() || undefined,
      resumeFile: encodedResume,
      yearsExperience: yearsExperience.trim(),
      availability: availability.trim(),
      salaryExpectation: salaryExpectation.trim(),
      coverLetter: coverLetter.trim(),
    });
    setSubmitting(false);

    if (!res.ok) {
      setFormError(res.error || 'Could not submit your application. Please try again.');
      return;
    }

    const refCode = res.reference_code || 'KRZ-JOB-RECEIVED';
    setSubmittedRefs((prev) => ({ ...prev, [applyingJob.id]: refCode }));
    setConfirmation({
      roleId: applyingJob.id,
      roleTitle: applyingJob.title,
      referenceCode: refCode,
    });
    setResumeFile(null);
    setResumeUrl('');
    setCoverLetter('');
    if (fileInputRef.current) fileInputRef.current.value = '';
  };

  return (
    <div className="w-full bg-white text-[#0C0C0E]">
      {/* Flame Orange Hero */}
      <section className="w-full bg-[#FF5A36] pt-28 sm:pt-36 pb-14 px-6 text-center">
        <div className="max-w-[960px] mx-auto">
          <div className="inline-flex items-center gap-2 px-4 py-1.5 rounded-full bg-[#0C0C0E] text-white text-[12px] font-bold uppercase tracking-wider mb-5">
            <Briefcase className="w-3.5 h-3.5 text-[#FF5A36]" />
            <span>{loading ? 'Loading Open Roles...' : `${jobs.length} Open ${jobs.length === 1 ? 'Role' : 'Roles'}`}</span>
          </div>
          <h1 className="font-yubo-title text-[56px] sm:text-[84px] lg:text-[96px] leading-[0.94]">
            Careers
          </h1>
          <p className="mt-5 max-w-[620px] mx-auto text-[16px] sm:text-[17px] text-[#0C0C0E]/85 font-medium">
            Help build fast, dependable social software for millions of students and creators across mobile and web.
          </p>

          {/* Search bar */}
          <div className="mt-8 max-w-[560px] mx-auto relative">
            <Search className="w-5 h-5 text-[#555555] absolute left-4 top-1/2 -translate-y-1/2 pointer-events-none" />
            <input
              type="search"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search roles, teams, or locations..."
              aria-label="Search open roles"
              className="w-full rounded-full bg-white border-2 border-[#0C0C0E] pl-12 pr-5 py-3.5 text-[14.5px] text-[#0C0C0E] placeholder:text-[#666666] outline-none"
            />
          </div>
        </div>
      </section>

      <section className="max-w-[1060px] mx-auto py-14 sm:py-20 px-6 sm:px-10">
        {usingFallback && (
          <div className="mb-8 rounded-2xl border border-[#FF5A36]/40 bg-[#FF5A36]/10 px-5 py-3.5 text-[13.5px] text-[#0C0C0E]">
            Showing cached roles while live sync reconnects. You can also send your CV directly to{' '}
            <a className="font-bold underline" href="mailto:fortunedomination@gmail.com">
              fortunedomination@gmail.com
            </a>.
          </div>
        )}

        {/* Filter Bar */}
        <div className="flex flex-col md:flex-row md:items-center justify-between gap-4 mb-10">
          <div className="flex flex-wrap items-center gap-2" role="tablist" aria-label="Filter open roles by team">
            {teams.map((team) => {
              const active = selectedTeam === team;
              return (
                <button
                  key={team}
                  type="button"
                  role="tab"
                  aria-selected={active}
                  onClick={() => setSelectedTeam(team)}
                  className={`px-4 py-2 rounded-full text-[13px] font-bold transition-colors cursor-pointer ${
                    active
                      ? 'bg-[#0C0C0E] text-[#FF5A36]'
                      : 'bg-[#F3F3F3] text-[#0C0C0E] hover:bg-[#E7E7E7]'
                  }`}
                >
                  {team}
                </button>
              );
            })}
          </div>

          <div className="flex items-center gap-1.5 bg-[#F3F3F3] p-1 rounded-full self-start md:self-auto">
            {[
              { id: 'all', label: 'All' },
              { id: 'remote', label: 'Remote' },
              { id: 'hybrid', label: 'Hybrid' },
              { id: 'onsite', label: 'On-site' },
            ].map((m) => (
              <button
                key={m.id}
                type="button"
                onClick={() => setSelectedMode(m.id)}
                className={`px-3.5 py-1.5 rounded-full text-[12.5px] font-bold transition-colors cursor-pointer ${
                  selectedMode === m.id
                    ? 'bg-white text-[#0C0C0E] shadow-sm'
                    : 'text-[#555555] hover:text-[#0C0C0E]'
                }`}
              >
                {m.label}
              </button>
            ))}
          </div>
        </div>

        {/* Open Roles List */}
        {loading ? (
          <div className="space-y-4">
            {[1, 2, 3].map((n) => (
              <div key={n} className="rounded-[24px] border border-[#0C0C0E]/10 p-7 animate-pulse bg-[#FAFAFA]">
                <div className="h-4 w-32 bg-[#E5E5E5] rounded-full mb-3" />
                <div className="h-7 w-72 bg-[#E5E5E5] rounded-full mb-3" />
                <div className="h-4 w-full max-w-[520px] bg-[#ECECEC] rounded-full" />
              </div>
            ))}
          </div>
        ) : visibleJobs.length === 0 ? (
          <div className="rounded-[28px] border border-[#0C0C0E]/12 bg-[#FAFAFA] p-10 text-center">
            <h2 className="font-yubo-title text-[28px] text-[#0C0C0E]">No matching open roles</h2>
            <p className="mt-2 text-[14.5px] text-[#555555] max-w-[460px] mx-auto">
              Try clearing your filters, or send us a note at{' '}
              <a className="font-bold text-[#FF5A36] hover:underline" href="mailto:fortunedomination@gmail.com">
                fortunedomination@gmail.com
              </a>.
            </p>
            {(selectedTeam !== 'All' || selectedMode !== 'all' || searchQuery) && (
              <button
                type="button"
                onClick={() => {
                  setSelectedTeam('All');
                  setSelectedMode('all');
                  setSearchQuery('');
                }}
                className="mt-5 px-6 h-11 rounded-full bg-[#0C0C0E] text-white text-[13.5px] font-bold cursor-pointer"
              >
                Reset Filters
              </button>
            )}
          </div>
        ) : (
          <div className="space-y-4">
            {visibleJobs.map((role) => {
              const isExpanded = expandedSlug === role.slug;
              const submittedRef = submittedRefs[role.id];
              const deadline = formatDeadline(role.application_deadline);
              const hasDetails =
                Boolean(role.description_markdown) ||
                (role.responsibilities && role.responsibilities.length > 0) ||
                (role.requirements && role.requirements.length > 0) ||
                (role.benefits && role.benefits.length > 0);

              return (
                <article
                  key={role.id}
                  className={`rounded-[26px] border transition-colors bg-white overflow-hidden ${
                    isExpanded ? 'border-[#0C0C0E]' : 'border-[#0C0C0E]/15 hover:border-[#0C0C0E]/40'
                  }`}
                >
                  <div className="p-6 sm:p-7">
                    <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-4">
                      <div className="min-w-0 flex-1">
                        <div className="flex flex-wrap items-center gap-2 text-[12px] font-bold mb-2.5">
                          {role.featured && (
                            <span className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full bg-[#0C0C0E] text-white">
                              <Sparkles className="w-3 h-3 text-[#FF5A36]" />
                              Featured
                            </span>
                          )}
                          <span className="px-3 py-0.5 rounded-full bg-[#FF5A36] text-[#0C0C0E]">
                            {role.team}
                          </span>
                          <span className="inline-flex items-center gap-1 text-[#555555]">
                            <MapPin className="w-3.5 h-3.5" />
                            {role.location}
                          </span>
                          <span className="text-[#555555] capitalize">· {role.work_mode}</span>
                          <span className="text-[#555555]">· {role.employment_type}</span>
                        </div>

                        <h2 className="font-yubo-title text-[26px] sm:text-[31px] leading-tight text-[#0C0C0E]">
                          {role.title}
                        </h2>
                        <p className="mt-2 text-[14.5px] text-[#444444] leading-relaxed">
                          {role.summary}
                        </p>

                        <div className="mt-3 flex flex-wrap items-center gap-4 text-[12.5px] font-semibold text-[#666666]">
                          {role.experience_level && <span>{role.experience_level}</span>}
                          {role.compensation_range && (
                            <span className="text-[#0C0C0E] font-bold">{role.compensation_range}</span>
                          )}
                          {deadline && (
                            <span className="inline-flex items-center gap-1">
                              <Calendar className="w-3.5 h-3.5" />
                              Apply by {deadline}
                            </span>
                          )}
                        </div>
                      </div>

                      <div className="flex items-center gap-2.5 shrink-0">
                        {hasDetails && (
                          <button
                            type="button"
                            onClick={() => {
                              const next = isExpanded ? null : role.slug;
                              setExpandedSlug(next);
                              onSelectRoleSlug?.(next);
                            }}
                            aria-expanded={isExpanded}
                            className="inline-flex items-center gap-1.5 px-4 h-11 rounded-full border border-[#0C0C0E]/20 text-[#0C0C0E] hover:border-[#0C0C0E] text-[13.5px] font-bold transition-colors cursor-pointer"
                          >
                            <span>{isExpanded ? 'Hide' : 'Details'}</span>
                            <ChevronDown className={`w-4 h-4 transition-transform ${isExpanded ? 'rotate-180' : ''}`} />
                          </button>
                        )}
                        {submittedRef ? (
                          <span className="inline-flex items-center gap-1.5 px-5 h-11 rounded-full bg-[#22C55E]/15 text-[#0A5C30] text-[13px] font-bold">
                            <Check className="w-4 h-4" />
                            Applied ({submittedRef})
                          </span>
                        ) : (
                          <button
                            type="button"
                            onClick={() => openApplyModal(role)}
                            className="yubo-btn-violet px-6 h-11 text-[14px] font-bold cursor-pointer inline-flex items-center gap-1.5"
                          >
                            <span>Apply now</span>
                            <ArrowRight className="w-4 h-4" />
                          </button>
                        )}
                      </div>
                    </div>

                    {isExpanded && hasDetails && (
                      <div className="mt-6 pt-6 border-t border-[#EAEAEA] space-y-6">
                        {role.description_markdown && (
                          <p className="text-[15px] leading-[1.72] text-[#2B2B2E] whitespace-pre-wrap">
                            {role.description_markdown}
                          </p>
                        )}

                        <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
                          {role.responsibilities && role.responsibilities.length > 0 && (
                            <div>
                              <h3 className="font-bold text-[14px] uppercase tracking-wider text-[#FF5A36] mb-3">
                                What you&apos;ll do
                              </h3>
                              <ul className="space-y-2 text-[14px] leading-relaxed text-[#333333]">
                                {role.responsibilities.map((item, idx) => (
                                  <li key={idx} className="flex items-start gap-2.5">
                                    <span className="mt-1.5 w-1.5 h-1.5 rounded-full bg-[#0C0C0E] shrink-0" />
                                    <span>{item}</span>
                                  </li>
                                ))}
                              </ul>
                            </div>
                          )}

                          {role.requirements && role.requirements.length > 0 && (
                            <div>
                              <h3 className="font-bold text-[14px] uppercase tracking-wider text-[#0C0C0E] mb-3">
                                What we&apos;re looking for
                              </h3>
                              <ul className="space-y-2 text-[14px] leading-relaxed text-[#333333]">
                                {role.requirements.map((item, idx) => (
                                  <li key={idx} className="flex items-start gap-2.5">
                                    <span className="mt-1.5 w-1.5 h-1.5 rounded-full bg-[#FF5A36] shrink-0" />
                                    <span>{item}</span>
                                  </li>
                                ))}
                              </ul>
                            </div>
                          )}
                        </div>

                        {role.benefits && role.benefits.length > 0 && (
                          <div className="rounded-2xl bg-[#FAFAFA] border border-[#0C0C0E]/8 p-5">
                            <h3 className="font-bold text-[13.5px] uppercase tracking-wider text-[#0C0C0E] mb-3">
                              Benefits &amp; perks
                            </h3>
                            <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                              {role.benefits.map((b, idx) => (
                                <div key={idx} className="flex items-center gap-2 text-[13.5px] text-[#333333]">
                                  <Check className="w-4 h-4 text-[#16A34A] shrink-0" />
                                  <span>{b}</span>
                                </div>
                              ))}
                            </div>
                          </div>
                        )}

                        <div className="flex flex-wrap items-center justify-between gap-3 pt-2">
                          <span className="text-[12.5px] text-[#666666]">
                            Shareable link: <code className="text-[#0C0C0E] font-semibold">kruzsocial.xyz/careers/{role.slug}</code>
                          </span>
                          {!submittedRef && (
                            <button
                              type="button"
                              onClick={() => openApplyModal(role)}
                              className="bg-[#0C0C0E] hover:bg-[#FF5A36] text-white px-7 h-11 rounded-full text-[14px] font-bold transition-colors cursor-pointer"
                            >
                              Apply for {role.title}
                            </button>
                          )}
                        </div>
                      </div>
                    )}
                  </div>
                </article>
              );
            })}
          </div>
        )}
      </section>

      {/* Application Modal */}
      {applyingJob && (
        <div
          className="fixed inset-0 z-[90] bg-black/75 backdrop-blur-sm flex items-start sm:items-center justify-center p-4 overflow-y-auto"
          onClick={closeApplyModal}
          role="dialog"
          aria-modal="true"
          aria-label={`Apply for ${applyingJob.title}`}
        >
          <div
            className="w-full max-w-[660px] rounded-[28px] bg-white text-[#0C0C0E] shadow-2xl border-2 border-[#0C0C0E] overflow-hidden my-6"
            onClick={(e) => e.stopPropagation()}
          >
            <div className="bg-[#0C0C0E] text-white px-6 sm:px-8 py-5 flex items-start justify-between gap-4">
              <div>
                <div className="text-[11.5px] font-bold uppercase tracking-wider text-[#FF5A36]">
                  {applyingJob.team} · {applyingJob.location}
                </div>
                <h2 className="mt-1 font-yubo-title text-[26px] sm:text-[30px] leading-tight">
                  {applyingJob.title}
                </h2>
              </div>
              <button
                type="button"
                onClick={closeApplyModal}
                aria-label="Close application form"
                className="w-9 h-9 rounded-full bg-white/10 hover:bg-white/20 flex items-center justify-center text-white cursor-pointer shrink-0"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {confirmation ? (
              <div className="p-8 sm:p-10 text-center">
                <div className="w-14 h-14 mx-auto rounded-full bg-[#22C55E]/15 flex items-center justify-center text-[#16A34A]">
                  <Check className="w-7 h-7" />
                </div>
                <h3 className="mt-4 font-yubo-title text-[30px] text-[#0C0C0E]">
                  Application submitted!
                </h3>
                <p className="mt-2 text-[15px] text-[#444444] max-w-[440px] mx-auto">
                  Thanks for applying for <strong>{confirmation.roleTitle}</strong>. Our hiring team reviews every submission personally.
                </p>
                <div className="mt-6 inline-block rounded-2xl bg-[#FAFAFA] border border-[#0C0C0E]/15 px-6 py-3.5">
                  <div className="text-[11px] font-bold uppercase tracking-wider text-[#666666]">
                    Reference ID
                  </div>
                  <div className="mt-0.5 font-mono font-bold text-[19px] text-[#FF5A36]">
                    {confirmation.referenceCode}
                  </div>
                </div>
                <div className="mt-8">
                  <button
                    type="button"
                    onClick={closeApplyModal}
                    className="bg-[#0C0C0E] hover:bg-[#FF5A36] text-white px-8 h-12 rounded-full text-[14.5px] font-bold transition-colors cursor-pointer"
                  >
                    Back to Careers
                  </button>
                </div>
              </div>
            ) : (
              <form onSubmit={handleSubmit} className="p-6 sm:p-8 space-y-5 max-h-[78vh] overflow-y-auto" noValidate>
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <div>
                    <label htmlFor="app-name" className="block text-[12.5px] font-bold mb-1.5">
                      Full Name *
                    </label>
                    <input
                      id="app-name"
                      type="text"
                      required
                      value={fullName}
                      onChange={(e) => setFullName(e.target.value)}
                      placeholder="Tobi Adeyemi"
                      className="w-full rounded-xl border border-[#0C0C0E]/20 px-4 py-2.5 text-[14px] outline-none focus:border-[#FF5A36]"
                    />
                  </div>
                  <div>
                    <label htmlFor="app-email" className="block text-[12.5px] font-bold mb-1.5">
                      Email Address *
                    </label>
                    <input
                      id="app-email"
                      type="email"
                      required
                      value={email}
                      onChange={(e) => setEmail(e.target.value)}
                      placeholder="tobi@example.com"
                      className="w-full rounded-xl border border-[#0C0C0E]/20 px-4 py-2.5 text-[14px] outline-none focus:border-[#FF5A36]"
                    />
                  </div>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-2 gap-4">
                  <div>
                    <label htmlFor="app-phone" className="block text-[12.5px] font-bold mb-1.5">
                      Phone Number
                    </label>
                    <div className="flex gap-2">
                      <select
                        aria-label="Country dial code"
                        value={dialCode}
                        onChange={(e) => setDialCode(e.target.value)}
                        className="rounded-xl border border-[#0C0C0E]/20 px-2.5 py-2.5 text-[13.5px] bg-white outline-none focus:border-[#FF5A36]"
                      >
                        {DIAL_CODES.map((c) => (
                          <option key={`${c.code}-${c.dial}`} value={c.dial}>
                            {c.flag} {c.dial}
                          </option>
                        ))}
                      </select>
                      <input
                        id="app-phone"
                        type="tel"
                        value={phone}
                        onChange={(e) => setPhone(e.target.value)}
                        placeholder="801 234 5678"
                        className="flex-1 min-w-0 rounded-xl border border-[#0C0C0E]/20 px-3.5 py-2.5 text-[14px] outline-none focus:border-[#FF5A36]"
                      />
                    </div>
                  </div>
                  <div>
                    <label htmlFor="app-location" className="block text-[12.5px] font-bold mb-1.5">
                      City / Country
                    </label>
                    <input
                      id="app-location"
                      type="text"
                      value={location}
                      onChange={(e) => setLocation(e.target.value)}
                      placeholder="Lagos, Nigeria"
                      className="w-full rounded-xl border border-[#0C0C0E]/20 px-4 py-2.5 text-[14px] outline-none focus:border-[#FF5A36]"
                    />
                  </div>
                </div>

                <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
                  <div>
                    <label htmlFor="app-exp" className="block text-[12.5px] font-bold mb-1.5">
                      Experience
                    </label>
                    <input
                      id="app-exp"
                      type="text"
                      value={yearsExperience}
                      onChange={(e) => setYearsExperience(e.target.value)}
                      placeholder="e.g. 5 years"
                      className="w-full rounded-xl border border-[#0C0C0E]/20 px-3.5 py-2.5 text-[14px] outline-none focus:border-[#FF5A36]"
                    />
                  </div>
                  <div>
                    <label htmlFor="app-avail" className="block text-[12.5px] font-bold mb-1.5">
                      Availability
                    </label>
                    <input
                      id="app-avail"
                      type="text"
                      value={availability}
                      onChange={(e) => setAvailability(e.target.value)}
                      placeholder="Immediate / 2 weeks"
                      className="w-full rounded-xl border border-[#0C0C0E]/20 px-3.5 py-2.5 text-[14px] outline-none focus:border-[#FF5A36]"
                    />
                  </div>
                  <div>
                    <label htmlFor="app-salary" className="block text-[12.5px] font-bold mb-1.5">
                      Comp Expectation
                    </label>
                    <input
                      id="app-salary"
                      type="text"
                      value={salaryExpectation}
                      onChange={(e) => setSalaryExpectation(e.target.value)}
                      placeholder="Optional"
                      className="w-full rounded-xl border border-[#0C0C0E]/20 px-3.5 py-2.5 text-[14px] outline-none focus:border-[#FF5A36]"
                    />
                  </div>
                </div>

                {/* Resume / CV Upload */}
                <div className="rounded-2xl border border-dashed border-[#0C0C0E]/30 bg-[#FAFAFA] p-4 space-y-3">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div>
                      <div className="text-[13px] font-bold text-[#0C0C0E]">Resume / CV (PDF, DOC, or DOCX · max 10 MB)</div>
                      <div className="text-[12px] text-[#666666]">Upload directly or paste a shareable link below.</div>
                    </div>
                    <input
                      ref={fileInputRef}
                      type="file"
                      accept=".pdf,.doc,.docx,application/pdf,application/msword,application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                      onChange={handleFileChange}
                      className="hidden"
                      id="app-resume-file"
                    />
                    <label
                      htmlFor="app-resume-file"
                      className="inline-flex items-center gap-1.5 px-4 h-9 rounded-full bg-[#0C0C0E] text-white text-[12.5px] font-bold cursor-pointer hover:bg-[#FF5A36] transition-colors"
                    >
                      <Upload className="w-3.5 h-3.5" />
                      <span>{resumeFile ? 'Change File' : 'Upload CV'}</span>
                    </label>
                  </div>

                  {resumeFile && (
                    <div className="flex items-center justify-between gap-2 rounded-xl bg-white border border-[#0C0C0E]/15 px-3.5 py-2 text-[13px]">
                      <span className="inline-flex items-center gap-2 truncate">
                        <FileText className="w-4 h-4 text-[#FF5A36] shrink-0" />
                        <span className="truncate font-semibold">{resumeFile.name}</span>
                        <span className="text-[#666666] text-[12px] shrink-0">
                          ({(resumeFile.size / 1024).toFixed(0)} KB)
                        </span>
                      </span>
                      <button
                        type="button"
                        onClick={() => {
                          setResumeFile(null);
                          if (fileInputRef.current) fileInputRef.current.value = '';
                        }}
                        className="text-[#666666] hover:text-[#C62828] cursor-pointer"
                        aria-label="Remove file"
                      >
                        <X className="w-4 h-4" />
                      </button>
                    </div>
                  )}

                  <input
                    type="url"
                    value={resumeUrl}
                    onChange={(e) => setResumeUrl(e.target.value)}
                    placeholder="Or paste Resume / CV link (https://drive.google.com/...)"
                    className="w-full rounded-xl border border-[#0C0C0E]/15 bg-white px-3.5 py-2 text-[13.5px] outline-none focus:border-[#FF5A36]"
                  />
                </div>

                {/* Links */}
                <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
                  <div>
                    <label htmlFor="app-linkedin" className="block text-[12px] font-bold mb-1">LinkedIn</label>
                    <input
                      id="app-linkedin"
                      type="url"
                      value={linkedinUrl}
                      onChange={(e) => setLinkedinUrl(e.target.value)}
                      placeholder="https://linkedin.com/in/..."
                      className="w-full rounded-xl border border-[#0C0C0E]/20 px-3 py-2 text-[13.5px] outline-none focus:border-[#FF5A36]"
                    />
                  </div>
                  <div>
                    <label htmlFor="app-portfolio" className="block text-[12px] font-bold mb-1">Portfolio / Site</label>
                    <input
                      id="app-portfolio"
                      type="url"
                      value={portfolioUrl}
                      onChange={(e) => setPortfolioUrl(e.target.value)}
                      placeholder="https://..."
                      className="w-full rounded-xl border border-[#0C0C0E]/20 px-3 py-2 text-[13.5px] outline-none focus:border-[#FF5A36]"
                    />
                  </div>
                  <div>
                    <label htmlFor="app-github" className="block text-[12px] font-bold mb-1">GitHub</label>
                    <input
                      id="app-github"
                      type="url"
                      value={githubUrl}
                      onChange={(e) => setGithubUrl(e.target.value)}
                      placeholder="https://github.com/..."
                      className="w-full rounded-xl border border-[#0C0C0E]/20 px-3 py-2 text-[13.5px] outline-none focus:border-[#FF5A36]"
                    />
                  </div>
                </div>

                <div>
                  <label htmlFor="app-cover" className="block text-[12.5px] font-bold mb-1.5">
                    Why Kruz? (Optional note or highlights)
                  </label>
                  <textarea
                    id="app-cover"
                    rows={4}
                    value={coverLetter}
                    onChange={(e) => setCoverLetter(e.target.value)}
                    placeholder="Share a quick note about something you shipped, built, or led that fits this role..."
                    className="w-full rounded-xl border border-[#0C0C0E]/20 px-4 py-2.5 text-[14px] outline-none focus:border-[#FF5A36] resize-y"
                  />
                </div>

                {formError && (
                  <p className="rounded-xl bg-[#FEE2E2] border border-[#EF4444]/30 px-4 py-2.5 text-[13px] font-semibold text-[#B91C1C]" role="alert">
                    {formError}
                  </p>
                )}

                <div className="flex flex-wrap items-center justify-between gap-3 pt-2">
                  <span className="text-[12px] text-[#666666]">
                    Your application is stored privately for Kruz hiring review only.
                  </span>
                  <div className="flex items-center gap-2.5">
                    <button
                      type="button"
                      onClick={closeApplyModal}
                      className="px-5 h-11 rounded-full border border-[#0C0C0E]/20 text-[13.5px] font-bold cursor-pointer"
                    >
                      Cancel
                    </button>
                    <button
                      type="submit"
                      disabled={submitting}
                      className="bg-[#0C0C0E] hover:bg-[#FF5A36] text-white px-7 h-11 rounded-full text-[14px] font-bold transition-colors cursor-pointer disabled:opacity-60"
                    >
                      {submitting ? 'Submitting...' : 'Submit Application'}
                    </button>
                  </div>
                </div>
              </form>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
