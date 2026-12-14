import 'dotenv/config';
import express, { type NextFunction, type Request, type Response } from 'express';
import fs from 'fs';
import http from 'http';
import multer from 'multer';
import path from 'path';
import { fileURLToPath } from 'url';
import {
  type AccentProfileInput,
  transcribeAudioWithGemini,
  TranscriptionServiceError,
} from './server/transcribe.ts';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const PORT = Number(process.env.PORT || 3000);
const MAX_UPLOAD_BYTES = 12 * 1024 * 1024; // 12 MB (supports 5 min mono 16 kHz WAV ~9.6 MB)

const ALLOWED_AUDIO_MIME_TYPES = new Set([
  'audio/wav',
  'audio/x-wav',
  'audio/wave',
  'audio/vnd.wave',
  'audio/mpeg',
  'audio/mp3',
  'audio/mp4',
  'audio/m4a',
  'audio/x-m4a',
  'audio/aac',
  'audio/ogg',
  'audio/webm',
  'audio/flac',
]);

function resolveAudioMimeType(file: Express.Multer.File): string | null {
  const rawMime = (file.mimetype || '').toLowerCase().split(';')[0].trim();
  if (ALLOWED_AUDIO_MIME_TYPES.has(rawMime)) {
    return rawMime === 'audio/x-wav' || rawMime === 'audio/wave' || rawMime === 'audio/vnd.wave'
      ? 'audio/wav'
      : rawMime;
  }

  const ext = path.extname(file.originalname || '').toLowerCase();
  if (ext === '.wav') return 'audio/wav';
  if (ext === '.mp3') return 'audio/mp3';
  if (ext === '.m4a' || ext === '.mp4') return 'audio/mp4';
  if (ext === '.ogg') return 'audio/ogg';
  if (ext === '.webm') return 'audio/webm';
  if (ext === '.flac') return 'audio/flac';
  return null;
}

const upload = multer({
  storage: multer.memoryStorage(),
  limits: {
    fileSize: MAX_UPLOAD_BYTES,
    files: 1,
    fields: 10,
  },
});

async function startServer() {
  const app = express();
  const httpServer = http.createServer(app);
  app.set('trust proxy', 1);

  app.get('/api/health', (_req: Request, res: Response) => {
    res.json({
      ok: true,
      service: 'kiwi-voice-pad',
      configured: Boolean(process.env.GEMINI_API_KEY?.trim()),
    });
  });

  app.post('/api/transcribe', (req: Request, res: Response, next: NextFunction) => {
    upload.single('audio')(req, res, async (uploadErr: unknown) => {
      if (uploadErr) {
        if (uploadErr instanceof multer.MulterError) {
          if (uploadErr.code === 'LIMIT_FILE_SIZE') {
            res.status(413).json({
              error: 'Audio upload exceeds the 12 MB limit (5 minutes maximum).',
              code: 'FILE_TOO_LARGE',
            });
            return;
          }
          res.status(400).json({
            error: `Invalid audio upload (${uploadErr.message}).`,
            code: 'INVALID_UPLOAD',
          });
          return;
        }
        next(uploadErr);
        return;
      }

      const file = req.file;
      if (!file) {
        res.status(400).json({
          error: 'No audio file was provided under field "audio".',
          code: 'MISSING_AUDIO',
        });
        return;
      }

      if (file.buffer.length === 0) {
        res.status(400).json({
          error: 'Uploaded audio file is empty.',
          code: 'EMPTY_AUDIO',
        });
        return;
      }

      const mimeType = resolveAudioMimeType(file);
      if (!mimeType) {
        res.status(400).json({
          error: 'Unsupported audio format. Upload WAV, MP3, M4A, OGG, WEBM, or FLAC.',
          code: 'UNSUPPORTED_MEDIA_TYPE',
        });
        return;
      }

      const rawAccent = typeof req.body?.accentProfile === 'string' ? req.body.accentProfile : '';
      const accentProfile: AccentProfileInput =
        rawAccent === 'SOUTHLAND_OTAGO' ? 'SOUTHLAND_OTAGO' : 'GENERAL_NZ';

      const parsedDuration =
        typeof req.body?.durationSeconds === 'string' || typeof req.body?.durationSeconds === 'number'
          ? Number(req.body.durationSeconds)
          : NaN;
      const clientDurationSeconds =
        Number.isFinite(parsedDuration) && parsedDuration > 0 ? Number(parsedDuration.toFixed(2)) : null;

      try {
        const result = await transcribeAudioWithGemini({
          audioBuffer: file.buffer,
          mimeType,
          accentProfile,
          clientDurationSeconds,
        });

        res.status(200).json(result);
      } catch (err) {
        if (err instanceof TranscriptionServiceError) {
          res.status(err.statusCode).json({
            error: err.message,
            code: err.code,
          });
          return;
        }
        res.status(500).json({
          error: 'Unexpected server error while transcribing audio.',
          code: 'INTERNAL_ERROR',
        });
      }
    });
  });

  // Return JSON 404 for unknown API paths
  app.use('/api', (_req: Request, res: Response) => {
    res.status(404).json({ error: 'API route not found.', code: 'NOT_FOUND' });
  });

  if (process.env.NODE_ENV !== 'production') {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: {
        middlewareMode: true,
        allowedHosts: true,
        ws: { server: httpServer },
      },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    const distDir = path.resolve(__dirname, 'dist');
    app.use(express.static(distDir));
    app.get('*', (_req: Request, res: Response) => {
      const indexFile = path.join(distDir, 'index.html');
      if (fs.existsSync(indexFile)) {
        res.sendFile(indexFile);
      } else {
        res.status(404).send('Not found');
      }
    });
  }

  app.use((err: unknown, _req: Request, res: Response, _next: NextFunction) => {
    console.error('Server error:', err);
    if (!res.headersSent) {
      res.status(500).json({ error: 'Internal server error.', code: 'INTERNAL_ERROR' });
    }
  });

  httpServer.listen(PORT, '0.0.0.0', () => {
    console.log(`Kiwi Voice Pad server listening on http://0.0.0.0:${PORT}`);
  });
}

startServer().catch((err) => {
  console.error('Failed to start server:', err);
  process.exit(1);
});
