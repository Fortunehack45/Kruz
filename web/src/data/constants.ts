import type { AiAgentSwitch, CampusInfo, UserProfile } from '../types';

export const CAMPUS_DIRECTORY: CampusInfo[] = [];

export async function loadCampusDirectory(): Promise<CampusInfo[]> {
  const mod = await import('../data/nigerianUniversities');
  return mod.NIGERIAN_UNIVERSITIES;
}

export const SEVEN_DAY_KZ_REWARDS = [
  { day: 1, reward: 10 },
  { day: 2, reward: 15 },
  { day: 3, reward: 20 },
  { day: 4, reward: 25 },
  { day: 5, reward: 35 },
  { day: 6, reward: 50 },
  { day: 7, reward: 75 },
];

export const DEFAULT_AI_SWITCHES: AiAgentSwitch[] = [
  { key: 'summarize', label: 'Thread Summaries', description: 'Generate concise summaries on long Squad threads.', enabled: false },
  { key: 'translate', label: 'Auto Translate', description: 'Translate Pidgin, Hausa, Igbo, and Yoruba posts inline.', enabled: false },
  { key: 'tone', label: 'Tone Check', description: 'Gentle warning before posting heated replies.', enabled: false },
  { key: 'voice_captions', label: 'Voice Captions', description: 'Transcribe voice notes on-device when enabled.', enabled: false },
];

export const EMPTY_PROFILE: UserProfile = {
  id: '',
  name: '',
  handle: '',
  campus: 'ALL',
  department: '',
  level: '',
  bio: '',
  location: '',
  website: '',
  initials: 'K',
  accentColor: '#2E323B',
  avatarShape: 'circle',
  verified: false,
  kycVerified: false,
  subscriptionTier: 'free',
  followers: 0,
  following: 0,
};
