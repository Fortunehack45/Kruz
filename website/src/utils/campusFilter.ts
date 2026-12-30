export interface WebsiteCampusInfo {
  code: string;
  fullName: string;
  city: string;
  studentsCount: string;
  category: 'All' | 'Federal' | 'State' | 'Private' | 'Other';
  institutionType: 'All' | 'University' | 'Polytechnic' | 'College' | 'Other';
  logoUrl: string;
}

export const OTHER_CAMPUS_OPTION: WebsiteCampusInfo = {
  code: 'OTHER',
  fullName: 'Other / Outside Nigeria',
  city: 'International or unlisted',
  studentsCount: '',
  category: 'Other',
  institutionType: 'Other',
  logoUrl: '',
};

export const INSTITUTION_TYPES = ['All', 'University', 'Polytechnic', 'College'] as const;
export const CAMPUS_CATEGORIES = ['All', 'Federal', 'State', 'Private'] as const;

export type InstitutionTypeFilter = (typeof INSTITUTION_TYPES)[number];
export type CampusCategoryFilter = (typeof CAMPUS_CATEGORIES)[number];

const MONO_COLORS = [
  '#FF4F04',
  '#0F766E',
  '#0369A1',
  '#B45309',
  '#4338CA',
  '#1D4ED8',
  '#7C3AED',
  '#15803D',
  '#C2410C',
  '#BE123C',
  '#334155',
];

export function campusMonoColor(code: string): string {
  let h = 0;
  for (let i = 0; i < code.length; i += 1) {
    h = (h * 31 + code.charCodeAt(i)) | 0;
  }
  return MONO_COLORS[Math.abs(h) % MONO_COLORS.length];
}

export function campusMonogram(code: string, name: string): string {
  const clean = code.trim().toUpperCase().replace(/[^A-Z0-9]/g, '');
  if (clean.length >= 2) return clean.slice(0, 2);
  const words = name.trim().split(/\s+/).filter(Boolean);
  return words.length >= 2 ? (words[0][0] + words[1][0]).toUpperCase() : (clean || 'NG').slice(0, 2);
}

export function countNigerianCampuses(campuses: WebsiteCampusInfo[]): {
  All: number;
  University: number;
  Polytechnic: number;
  College: number;
} {
  let all = 0;
  let university = 0;
  let polytechnic = 0;
  let college = 0;

  for (const c of campuses) {
    const upper = c.code.toUpperCase();
    if (upper === 'ALL' || upper === 'OTHER') continue;
    all += 1;
    const type = c.institutionType || 'University';
    if (type === 'University') university += 1;
    else if (type === 'Polytechnic') polytechnic += 1;
    else if (type === 'College') college += 1;
  }

  return { All: all, University: university, Polytechnic: polytechnic, College: college };
}

export function filterNigerianCampuses(
  campuses: WebsiteCampusInfo[],
  opts: {
    query: string;
    instType: InstitutionTypeFilter;
    category: CampusCategoryFilter;
  },
): WebsiteCampusInfo[] {
  const q = opts.query.trim().toLowerCase();
  const { instType, category } = opts;

  const matches = campuses.filter((c) => {
    const upper = c.code.toUpperCase();
    if (upper === 'ALL') {
      return instType === 'All' && category === 'All' && !q;
    }
    if (upper === 'OTHER') {
      return false;
    }
    const tOk = instType === 'All' || (c.institutionType || 'University') === instType;
    const catOk = category === 'All' || c.category === category;
    const qOk =
      !q ||
      c.code.toLowerCase().includes(q) ||
      c.fullName.toLowerCase().includes(q) ||
      c.city.toLowerCase().includes(q) ||
      (c.category || '').toLowerCase().includes(q) ||
      (c.institutionType || '').toLowerCase().includes(q);
    return tOk && catOk && qOk;
  });

  const nonAllMatches = matches.filter((c) => c.code.toUpperCase() !== 'ALL');
  const shouldIncludeOther =
    instType === 'All' &&
    category === 'All' &&
    (!q || 'other'.includes(q) || 'outside nigeria'.includes(q) || nonAllMatches.length === 0);

  if (shouldIncludeOther) {
    return [...matches, OTHER_CAMPUS_OPTION];
  }

  return matches;
}

export function findCampusByCode(
  campuses: WebsiteCampusInfo[],
  code: string,
): WebsiteCampusInfo | undefined {
  const target = code.trim().toUpperCase();
  if (!target) return undefined;
  if (target === 'OTHER') return OTHER_CAMPUS_OPTION;
  return campuses.find((c) => c.code.toUpperCase() === target);
}
