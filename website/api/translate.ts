import {
  parseGoogleTranslatePayload,
  translateTextsWithCache,
  validateTranslateRequest,
  type AllowedTargetLang,
} from '../src/utils/translateServerLogic.ts';

interface ServerlessRequest {
  method?: string;
  body?: unknown;
}

interface ServerlessResponse {
  status(code: number): { json(payload: unknown): void };
}

const translationCache = new Map<string, string>();

async function fetchGoogleTranslation(
  text: string,
  targetLanguage: AllowedTargetLang
): Promise<string> {
  const url = new URL('https://translate.googleapis.com/translate_a/single');
  url.searchParams.set('client', 'gtx');
  url.searchParams.set('sl', 'en');
  url.searchParams.set('tl', targetLanguage);
  url.searchParams.set('dt', 't');
  url.searchParams.set('q', text);

  const response = await fetch(url.toString(), {
    method: 'GET',
    headers: {
      'User-Agent': 'KruzWebTranslator/1.0',
      Accept: 'application/json',
    },
    signal: AbortSignal.timeout(8000),
  });

  if (!response.ok) {
    throw new Error(`Upstream translation failed with status ${response.status}`);
  }

  const data: unknown = await response.json();
  return parseGoogleTranslatePayload(data);
}

export default async function handler(
  req: ServerlessRequest,
  res: ServerlessResponse
): Promise<void> {
  if (req.method !== 'POST') {
    res.status(405).json({ error: 'Method not allowed.' });
    return;
  }

  const validated = validateTranslateRequest(req.body);
  if (!validated.ok) {
    res.status(400).json({ error: validated.error });
    return;
  }

  if (validated.texts.length === 0) {
    res.status(200).json({ translations: {} });
    return;
  }

  try {
    const translations = await translateTextsWithCache(
      validated.texts,
      validated.targetLanguage,
      fetchGoogleTranslation,
      translationCache
    );
    res.status(200).json({ translations });
  } catch {
    res.status(502).json({ error: 'Translation service temporarily unavailable.' });
  }
}
