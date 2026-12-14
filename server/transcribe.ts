import { GoogleGenAI, type GenerateContentResponse } from '@google/genai';

export type AccentProfileInput = 'GENERAL_NZ' | 'SOUTHLAND_OTAGO';

export interface LowConfidenceSpan {
  start: number;
  endExclusive: number;
  word: string;
}

export interface TranscribeAudioResult {
  transcript: string;
  duration: number | null;
  confidence: number | null;
  lowConfidenceSpans: LowConfidenceSpan[];
}

export class TranscriptionServiceError extends Error {
  readonly statusCode: number;
  readonly code: string;

  constructor(statusCode: number, code: string, message: string) {
    super(message);
    this.statusCode = statusCode;
    this.code = code;
  }
}

const TRANSCRIPTION_MODEL = 'gemini-3.5-transcribe';
const TRANSCRIPTION_TIMEOUT_MS = 45_000;
const LOW_CONFIDENCE_PROB_THRESHOLD = 0.65;

const BASE_NZ_TRANSCRIPTION_INSTRUCTION = [
  'Transcribe verbatim in New Zealand English.',
  'Preserve Māori words, macrons, and place-name spelling.',
  'Do not translate into American or British English.',
  'Add natural punctuation and paragraph breaks.',
  'Do not invent words or silently correct uncertain content.',
  'Return only the transcript.',
].join('\n');

let cachedClient: GoogleGenAI | null = null;
let cachedApiKey: string | undefined;

function getGeminiClient(): GoogleGenAI {
  const apiKey = process.env.GEMINI_API_KEY?.trim();
  if (!apiKey) {
    throw new TranscriptionServiceError(
      503,
      'MISSING_API_KEY',
      'Server transcription is not configured (missing GEMINI_API_KEY).'
    );
  }

  if (!cachedClient || cachedApiKey !== apiKey) {
    cachedClient = new GoogleGenAI({
      apiKey,
      httpOptions: {
        headers: {
          'User-Agent': 'aistudio-build',
        },
      },
    });
    cachedApiKey = apiKey;
  }

  return cachedClient;
}

export function buildTranscriptionInstruction(accentProfile: AccentProfileInput): string {
  const profileLine =
    accentProfile === 'SOUTHLAND_OTAGO'
      ? 'Speaker accent profile: Southland/Otago. Preserve postvocalic /r/ in NURSE words such as nurse, work, and third rather than deleting it.'
      : 'Speaker accent profile: General New Zealand English.';

  return `${BASE_NZ_TRANSCRIPTION_INSTRUCTION}\n${profileLine}`;
}

export function extractWavDurationSeconds(buffer: Buffer): number | null {
  if (buffer.length < 44) return null;
  const riff = buffer.toString('ascii', 0, 4);
  const wave = buffer.toString('ascii', 8, 12);
  if (riff !== 'RIFF' || wave !== 'WAVE') return null;

  let offset = 12;
  let byteRate = 0;
  let dataSize = 0;

  while (offset + 8 <= buffer.length) {
    const chunkId = buffer.toString('ascii', offset, offset + 4);
    const chunkSize = buffer.readUInt32LE(offset + 4);
    const chunkDataStart = offset + 8;

    if (chunkId === 'fmt ' && chunkSize >= 16 && chunkDataStart + 16 <= buffer.length) {
      byteRate = buffer.readUInt32LE(chunkDataStart + 8);
    } else if (chunkId === 'data') {
      dataSize = Math.min(chunkSize, buffer.length - chunkDataStart);
      break;
    }

    const paddedSize = chunkSize + (chunkSize % 2);
    offset = chunkDataStart + paddedSize;
  }

  if (byteRate <= 0 || dataSize <= 0) return null;
  return Number((dataSize / byteRate).toFixed(2));
}

function extractConfidenceAndSpans(
  response: GenerateContentResponse,
  transcript: string
): { confidence: number | null; lowConfidenceSpans: LowConfidenceSpan[] } {
  const candidate = response.candidates?.[0];
  const avgLogprobs = candidate?.avgLogprobs;

  const confidence =
    typeof avgLogprobs === 'number' && Number.isFinite(avgLogprobs)
      ? Number(Math.min(1, Math.max(0, Math.exp(avgLogprobs))).toFixed(3))
      : null;

  const chosen = candidate?.logprobsResult?.chosenCandidates;
  if (!Array.isArray(chosen) || chosen.length === 0 || transcript.length === 0) {
    return { confidence, lowConfidenceSpans: [] };
  }

  const lowConfidenceSpans: LowConfidenceSpan[] = [];
  let cursor = 0;

  for (const item of chosen) {
    const token = typeof item.token === 'string' ? item.token : '';
    const logProb = typeof item.logProbability === 'number' ? item.logProbability : null;
    if (!token) continue;

    const cleanToken = token.trim();
    const matchIndex = cleanToken ? transcript.indexOf(cleanToken, cursor) : -1;
    if (matchIndex === -1) continue;

    const endIndex = matchIndex + cleanToken.length;
    cursor = endIndex;

    if (logProb !== null && Number.isFinite(logProb)) {
      const prob = Math.exp(logProb);
      if (prob < LOW_CONFIDENCE_PROB_THRESHOLD && /[A-Za-zÀ-ÖØ-öø-ÿĀāĒēĪīŌōŪū]/.test(cleanToken)) {
        // Expand to surrounding word boundaries so partial subword tokens highlight the full word
        let wordStart = matchIndex;
        let wordEnd = endIndex;
        while (wordStart > 0 && !/\s|[.,!?;:"'()\[\]]/.test(transcript[wordStart - 1])) {
          wordStart--;
        }
        while (wordEnd < transcript.length && !/\s|[.,!?;:"'()\[\]]/.test(transcript[wordEnd])) {
          wordEnd++;
        }

        const word = transcript.slice(wordStart, wordEnd);
        const alreadyCovered = lowConfidenceSpans.some(
          (s) => s.start === wordStart && s.endExclusive === wordEnd
        );
        if (!alreadyCovered && word.length > 0) {
          lowConfidenceSpans.push({
            start: wordStart,
            endExclusive: wordEnd,
            word,
          });
        }
      }
    }
  }

  return { confidence, lowConfidenceSpans };
}

function mapGeminiError(error: unknown): TranscriptionServiceError {
  if (error instanceof TranscriptionServiceError) {
    return error;
  }

  const errObj = error as { status?: number; code?: string | number; message?: string } | null;
  const rawMessage = errObj?.message ?? String(error ?? 'Unknown error');
  const status = typeof errObj?.status === 'number' ? errObj.status : undefined;

  if (
    status === 401 ||
    status === 403 ||
    rawMessage.includes('PERMISSION_DENIED') ||
    rawMessage.includes('API_KEY_INVALID')
  ) {
    return new TranscriptionServiceError(
      502,
      'UPSTREAM_AUTH_ERROR',
      'Server Gemini API authentication failed. Verify GEMINI_API_KEY in Settings > Secrets.'
    );
  }

  if (status === 429 || rawMessage.includes('RESOURCE_EXHAUSTED')) {
    return new TranscriptionServiceError(
      429,
      'RATE_LIMITED',
      'Transcription rate limit reached. Please retry in a moment.'
    );
  }

  if (status === 400 || status === 404) {
    return new TranscriptionServiceError(
      502,
      'UPSTREAM_REQUEST_ERROR',
      'The audio could not be processed by the transcription model.'
    );
  }

  return new TranscriptionServiceError(
    502,
    'TRANSCRIPTION_FAILED',
    'Transcription request failed. Check server connection and retry.'
  );
}

export async function transcribeAudioWithGemini(params: {
  audioBuffer: Buffer;
  mimeType: string;
  accentProfile: AccentProfileInput;
  clientDurationSeconds: number | null;
}): Promise<TranscribeAudioResult> {
  if (params.audioBuffer.length === 0) {
    throw new TranscriptionServiceError(400, 'EMPTY_AUDIO', 'Uploaded audio file is empty.');
  }

  const ai = getGeminiClient();
  const instruction = buildTranscriptionInstruction(params.accentProfile);
  const base64Audio = params.audioBuffer.toString('base64');

  const geminiCall = ai.models.generateContent({
    model: TRANSCRIPTION_MODEL,
    contents: {
      parts: [
        {
          inlineData: {
            mimeType: params.mimeType,
            data: base64Audio,
          },
        },
        {
          text: instruction,
        },
      ],
    },
  });

  let timeoutHandle: ReturnType<typeof setTimeout> | undefined;
  const timeoutPromise = new Promise<never>((_, reject) => {
    timeoutHandle = setTimeout(() => {
      reject(
        new TranscriptionServiceError(
          504,
          'TRANSCRIPTION_TIMEOUT',
          'Transcription timed out. Your recording is safe — please retry.'
        )
      );
    }, TRANSCRIPTION_TIMEOUT_MS);
  });

  let response: GenerateContentResponse;
  try {
    response = await Promise.race([geminiCall, timeoutPromise]);
  } catch (err) {
    throw mapGeminiError(err);
  } finally {
    if (timeoutHandle !== undefined) {
      clearTimeout(timeoutHandle);
    }
  }

  const transcript = (response.text ?? '').trim();
  const duration = extractWavDurationSeconds(params.audioBuffer) ?? params.clientDurationSeconds;
  const { confidence, lowConfidenceSpans } = extractConfidenceAndSpans(response, transcript);

  return {
    transcript,
    duration,
    confidence,
    lowConfidenceSpans,
  };
}
