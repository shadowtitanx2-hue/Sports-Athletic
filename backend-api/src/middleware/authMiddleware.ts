import type { NextFunction, Request, Response } from 'express';
import crypto from 'node:crypto';
import { ZodError } from 'zod';
import type { DbClient } from '../db/pool.js';
import type { AppCheckMode } from '../config.js';
import {
  isFirebaseAdminConfigError,
  type AppCheckVerifier,
  type TokenVerifier,
  type VerifiedIdentity,
} from '../auth/firebaseAdmin.js';
import type { UserRole, UserStatus } from '../config.js';
import { ApiError, Errors } from '../errors.js';
import { recordAuditLog } from '../audit/auditService.js';

export interface AuthenticatedUserContext {
  identity: VerifiedIdentity;
  uid: string;
  email: string;
  role: UserRole;
  status: UserStatus;
  displayName: string;
  emailVerified: boolean;
}

declare global {
  namespace Express {
    interface Request {
      correlationId?: string;
      authIdentity?: VerifiedIdentity;
      userCtx?: AuthenticatedUserContext;
      appCheckAppId?: string;
    }
  }
}

const CORRELATION_ID_REGEX = /^[A-Za-z0-9_.-]{1,64}$/;

export function attachCorrelationId(req: Request, res: Response, next: NextFunction): void {
  const raw = req.header('x-correlation-id')?.trim() || '';
  const corr = CORRELATION_ID_REGEX.test(raw)
    ? raw
    : `corr_${crypto.randomBytes(8).toString('hex')}`;
  req.correlationId = corr;
  res.setHeader('X-Correlation-Id', corr);
  next();
}

export function extractBearerToken(req: Request): string | null {
  const header = req.header('authorization') || '';
  const match = /^Bearer\s+(.+)$/i.exec(header.trim());
  return match?.[1]?.trim() || null;
}

export interface AuthBackendUnavailableDiagnostic {
  category: 'config' | 'credential' | 'network';
  code: string;
  hint: string;
}

export function classifyAuthBackendUnavailable(err: unknown): AuthBackendUnavailableDiagnostic | null {
  if (isFirebaseAdminConfigError(err)) {
    return {
      category: 'config',
      code: err.code,
      hint: 'verify_firebase_admin_env_vars',
    };
  }
  const code =
    typeof err === 'object' && err !== null && 'code' in err
      ? String((err as { code: unknown }).code).toLowerCase()
      : '';
  const msg = (err instanceof Error ? err.message : '').toLowerCase();

  if (
    msg.includes('firebase_service_account_') ||
    msg.includes('firebase_project_id_mismatch') ||
    msg.includes('firebase_credentials_')
  ) {
    return {
      category: 'config',
      code: code || 'firebase_config_error',
      hint: 'verify_firebase_admin_env_vars',
    };
  }

  if (
    code === 'app/invalid-credential' ||
    code === 'app/no-app' ||
    code === 'auth/insufficient-permission' ||
    code === 'auth/invalid-credential' ||
    msg.includes('could not load the default credentials')
  ) {
    return {
      category: 'credential',
      code: code || 'missing_default_credentials',
      hint: 'missing_or_invalid_firebase_service_account_credentials',
    };
  }

  if (
    code === 'auth/internal-error' ||
    msg.includes('econnrefused') ||
    msg.includes('etimedout') ||
    msg.includes('enotfound') ||
    msg.includes('fetch failed') ||
    msg.includes('network outage')
  ) {
    return {
      category: 'network',
      code: code || 'network_unavailable',
      hint: 'check_outbound_connectivity_to_google_apis',
    };
  }

  return null;
}

export function createAuthenticateTokenOnly(
  verifier: TokenVerifier,
  afterVerifiedHandlers: Array<(req: Request, res: Response, next: NextFunction) => void | Promise<void>> = []
) {
  return async (req: Request, res: Response, next: NextFunction): Promise<void> => {
    try {
      const token = extractBearerToken(req);
      if (!token) {
        throw Errors.unauthorized('UNAUTHENTICATED', 'Token Bearer requerido.');
      }
      let identity: VerifiedIdentity;
      try {
        identity = await verifier.verifyIdToken(token);
      } catch (err) {
        const code =
          typeof err === 'object' && err !== null && 'code' in err
            ? String((err as { code: unknown }).code).toLowerCase()
            : '';
        const msg = (err instanceof Error ? err.message : 'TOKEN_INVALID').toLowerCase();
        if (code.includes('expired') || msg.includes('expired')) {
          throw Errors.unauthorized('TOKEN_EXPIRED', 'La sesión ha expirado. Inicia sesión nuevamente.');
        }
        if (code.includes('revoked') || msg.includes('revoked')) {
          throw Errors.unauthorized('TOKEN_REVOKED', 'La sesión fue revocada.');
        }
        const unavailableDiag = classifyAuthBackendUnavailable(err);
        if (unavailableDiag) {
          if (process.env.NODE_ENV !== 'test') {
            console.error(
              `[AUTH_BACKEND_UNAVAILABLE] corr=${req.correlationId || ''} category=${unavailableDiag.category} code=${unavailableDiag.code} hint=${unavailableDiag.hint}`
            );
          }
          throw new ApiError(
            503,
            'AUTH_SERVICE_UNAVAILABLE',
            'El servicio de verificación de sesión no está disponible temporalmente. Intenta nuevamente en unos segundos.'
          );
        }
        throw Errors.unauthorized('TOKEN_INVALID', 'Token Firebase inválido.');
      }
      if (!identity.uid) {
        throw Errors.unauthorized('TOKEN_INVALID', 'Token sin identificador de usuario.');
      }
      req.authIdentity = identity;

      for (const handler of afterVerifiedHandlers) {
        await new Promise<void>((resolve, reject) => {
          Promise.resolve(
            handler(req, res, (err?: unknown) => {
              if (err) reject(err);
              else resolve();
            })
          ).catch(reject);
        });
      }

      next();
    } catch (err) {
      next(err);
    }
  };
}

export function createRequireActiveUser(
  db: DbClient,
  verifier: TokenVerifier,
  afterVerifiedHandlers: Array<(req: Request, res: Response, next: NextFunction) => void | Promise<void>> = []
) {
  const verifyTokenOnly = createAuthenticateTokenOnly(verifier, afterVerifiedHandlers);
  return async (req: Request, res: Response, next: NextFunction): Promise<void> => {
    await verifyTokenOnly(req, res, async (tokenErr?: unknown) => {
      if (tokenErr) return next(tokenErr);
      try {
        const identity = req.authIdentity!;
        if (!identity.emailVerified) {
          throw Errors.forbidden('EMAIL_UNVERIFIED', 'Debes verificar tu correo electrónico antes de continuar.');
        }
        const { rows } = await db.query<{
          uid: string;
          email: string;
          display_name: string;
          role: UserRole;
          status: UserStatus;
          email_verified: boolean;
        }>(
          'SELECT uid, email, display_name, role, status, email_verified FROM users WHERE uid = $1',
          [identity.uid]
        );
        const user = rows[0];
        if (!user) {
          throw Errors.forbidden('PROFILE_NOT_FOUND', 'Tu perfil institucional aún no está activado.');
        }
        if (user.status !== 'ACTIVE') {
          try {
            await recordAuditLog(db, {
              actorUid: identity.uid,
              actorEmail: identity.email,
              actorRole: user.role,
              action: 'AUTH_BLOCKED_INACTIVE_USER',
              entityType: 'USER',
              entityId: identity.uid,
              newSummary: `Intento de acceso con estado ${user.status}`,
              outcome: 'DENIED',
              ipAddress: req.ip,
              correlationId: req.correlationId,
            });
          } catch (auditErr) {
            console.error(
              `[AUDIT_ERROR] corr=${req.correlationId || ''} action=AUTH_BLOCKED_INACTIVE_USER:`,
              auditErr instanceof Error ? auditErr.message : auditErr
            );
          }
          throw Errors.forbidden('ACCOUNT_SUSPENDED', `Tu cuenta está en estado ${user.status}.`);
        }

        // Keep email_verified synchronized when verified in Firebase Auth
        if (!user.email_verified && identity.emailVerified) {
          await db.query('UPDATE users SET email_verified = TRUE, updated_at = NOW() WHERE uid = $1', [identity.uid]);
        }

        req.userCtx = {
          identity,
          uid: user.uid,
          email: user.email,
          role: user.role,
          status: user.status,
          displayName: user.display_name || identity.displayName,
          emailVerified: true,
        };
        next();
      } catch (err) {
        next(err);
      }
    });
  };
}

export function requireRoles(...allowedRoles: UserRole[]) {
  return (req: Request, _res: Response, next: NextFunction): void => {
    const ctx = req.userCtx;
    if (!ctx) {
      return next(Errors.unauthorized());
    }
    if (!allowedRoles.includes(ctx.role)) {
      return next(Errors.forbidden('ROLE_FORBIDDEN', `Rol ${ctx.role} no autorizado para esta operación.`));
    }
    next();
  };
}

const APP_CHECK_UNAVAILABLE_CODES = new Set([
  'app-check/internal-error',
  'app-check/unavailable',
  'app-check/network-error',
  'app-check/timeout',
  'app-check/fetch-error',
  'ECONNREFUSED',
  'ECONNRESET',
  'ETIMEDOUT',
  'ENOTFOUND',
  'EAI_AGAIN',
  'UND_ERR_CONNECT_TIMEOUT',
  'UND_ERR_HEADERS_TIMEOUT',
  'UND_ERR_SOCKET',
  'AbortError',
]);

function isAppCheckUnavailableError(err: unknown): boolean {
  if (!err || typeof err !== 'object') return false;
  const record = err as { code?: unknown; name?: unknown; message?: unknown };
  const code = typeof record.code === 'string' ? record.code : '';
  const name = typeof record.name === 'string' ? record.name : '';
  if (APP_CHECK_UNAVAILABLE_CODES.has(code) || APP_CHECK_UNAVAILABLE_CODES.has(name)) {
    return true;
  }
  const msg = typeof record.message === 'string' ? record.message.toLowerCase() : '';
  return (
    msg.includes('network outage') ||
    msg.includes('fetch failed') ||
    msg.includes('econnrefused') ||
    msg.includes('etimedout') ||
    msg.includes('service unavailable') ||
    msg.includes('internal-error')
  );
}

export function createAppCheckMiddleware(mode: AppCheckMode, verifier?: AppCheckVerifier) {
  return async (req: Request, _res: Response, next: NextFunction): Promise<void> => {
    if (mode === 'off') {
      return next();
    }
    const token = req.header('x-firebase-appcheck')?.trim() || '';
    if (!token) {
      if (mode === 'enforce') {
        return next(
          Errors.unauthorized('APP_CHECK_REQUIRED', 'Token de verificación Firebase App Check requerido.')
        );
      }
      if (process.env.NODE_ENV !== 'test') {
        console.warn(`[APP_CHECK_MONITOR] corr=${req.correlationId || ''} missing X-Firebase-AppCheck on ${req.path}`);
      }
      return next();
    }
    if (!verifier) {
      if (mode === 'enforce') {
        return next(
          new ApiError(503, 'APP_CHECK_UNAVAILABLE', 'Verificación de Firebase App Check no disponible.')
        );
      }
      return next();
    }
    try {
      const verified = await verifier.verifyToken(token);
      if (!verified.appId) {
        throw new Error('APP_CHECK_MISSING_APP_ID');
      }
      req.appCheckAppId = verified.appId;
      return next();
    } catch (err) {
      if (mode === 'enforce') {
        if (isAppCheckUnavailableError(err)) {
          return next(
            new ApiError(
              503,
              'APP_CHECK_UNAVAILABLE',
              'Servicio de verificación Firebase App Check temporalmente no disponible.'
            )
          );
        }
        return next(
          Errors.unauthorized('APP_CHECK_INVALID', 'Token de Firebase App Check inválido o expirado.')
        );
      }
      if (process.env.NODE_ENV !== 'test') {
        console.warn(
          `[APP_CHECK_MONITOR] corr=${req.correlationId || ''} invalid token on ${req.path}:`,
          err instanceof Error ? err.message : err
        );
      }
      return next();
    }
  };
}

export interface RateLimitHitResult {
  count: number;
  resetAt: number;
}

export interface RateLimitStore {
  increment(key: string, windowMs: number, nowMs?: number): Promise<RateLimitHitResult> | RateLimitHitResult;
  close?(): Promise<void>;
}

export class InMemoryRateLimitStore implements RateLimitStore {
  private readonly buckets = new Map<string, RateLimitHitResult>();
  private readonly maxEntries: number;
  private opsSinceSweep = 0;

  constructor(maxEntries = 10_000) {
    this.maxEntries = Math.max(100, maxEntries);
  }

  private sweepExpired(now: number): void {
    for (const [key, entry] of this.buckets) {
      if (entry.resetAt <= now) {
        this.buckets.delete(key);
      }
    }
  }

  increment(key: string, windowMs: number, nowMs = Date.now()): RateLimitHitResult {
    this.opsSinceSweep += 1;
    if (this.opsSinceSweep >= 500) {
      this.opsSinceSweep = 0;
      this.sweepExpired(nowMs);
    }

    const existing = this.buckets.get(key);
    if (!existing || existing.resetAt <= nowMs) {
      if (!existing && this.buckets.size >= this.maxEntries) {
        this.sweepExpired(nowMs);
        while (this.buckets.size >= this.maxEntries) {
          const oldestKey = this.buckets.keys().next().value;
          if (oldestKey === undefined) break;
          this.buckets.delete(oldestKey);
        }
      }
      const fresh: RateLimitHitResult = { count: 1, resetAt: nowMs + windowMs };
      this.buckets.set(key, fresh);
      return fresh;
    }

    existing.count += 1;
    return existing;
  }
}

export function createRateLimiter(
  windowMs: number,
  maxRequests: number,
  options?: {
    store?: RateLimitStore;
    keyPrefix?: string;
    keyMode?: 'ip' | 'identity' | 'ip_or_identity';
  }
) {
  const store = options?.store ?? new InMemoryRateLimitStore();
  const prefix = options?.keyPrefix ? `${options.keyPrefix}:` : '';
  const keyMode = options?.keyMode ?? 'ip_or_identity';

  return async (req: Request, res: Response, next: NextFunction): Promise<void> => {
    try {
      const verifiedUid = req.userCtx?.uid ?? req.authIdentity?.uid;
      let rawKey: string;
      if (keyMode === 'identity') {
        if (!verifiedUid) {
          return next();
        }
        rawKey = `u:${verifiedUid}`;
      } else if (keyMode === 'ip') {
        rawKey = `ip:${req.ip || req.socket.remoteAddress || 'anon'}`;
      } else {
        rawKey = verifiedUid ? `u:${verifiedUid}` : `ip:${req.ip || req.socket.remoteAddress || 'anon'}`;
      }

      const now = Date.now();
      const hit = await store.increment(`${prefix}${rawKey}`, windowMs, now);
      const remaining = Math.max(0, maxRequests - hit.count);
      const resetSec = Math.max(1, Math.ceil((hit.resetAt - now) / 1000));

      res.setHeader('X-RateLimit-Limit', String(maxRequests));
      res.setHeader('X-RateLimit-Remaining', String(remaining));
      res.setHeader('X-RateLimit-Reset', String(Math.ceil(hit.resetAt / 1000)));

      if (hit.count > maxRequests) {
        res.setHeader('Retry-After', String(resetSec));
        return next(Errors.tooManyRequests());
      }
      next();
    } catch (err) {
      if (err instanceof ApiError) {
        return next(err);
      }
      if (process.env.NODE_ENV !== 'test') {
        const safeErrName = err instanceof Error ? err.name : 'UnknownError';
        console.error(`[RATE_LIMIT_ERROR] corr=${req.correlationId || ''} type=${safeErrName}`);
      }
      return next(
        new ApiError(
          503,
          'RATE_LIMIT_UNAVAILABLE',
          'Servicio de control de tráfico temporalmente no disponible.'
        )
      );
    }
  };
}

export function errorHandler(err: unknown, req: Request, res: Response, _next: NextFunction): void {
  if (err instanceof ZodError) {
    res.status(400).json({
      error: {
        code: 'VALIDATION_ERROR',
        message: 'Los datos enviados no son válidos.',
        correlationId: req.correlationId || '',
        details: err.flatten(),
      },
    });
    return;
  }
  if (err instanceof ApiError) {
    res.status(err.statusCode).json({
      error: {
        code: err.code,
        message: err.message,
        correlationId: req.correlationId || '',
        details: err.details ?? undefined,
      },
    });
    return;
  }
  const pgCode = typeof err === 'object' && err !== null && 'code' in err ? String((err as { code: unknown }).code) : '';
  if (pgCode === '23505') {
    res.status(409).json({
      error: {
        code: 'DUPLICATE_RECORD',
        message: 'Ya existe un registro equivalente.',
        correlationId: req.correlationId || '',
      },
    });
    return;
  }
  if (pgCode === '23503' || pgCode === '23514' || pgCode === '22P02') {
    res.status(400).json({
      error: {
        code: 'INTEGRITY_VIOLATION',
        message: 'Los datos enviados incumplen las reglas de integridad referencial.',
        correlationId: req.correlationId || '',
      },
    });
    return;
  }
  const safeMsg = err instanceof Error ? err.message : 'Error interno del servidor.';
  if (safeMsg === 'CORS_ORIGIN_NOT_ALLOWED') {
    res.status(403).json({
      error: {
        code: 'CORS_ORIGIN_NOT_ALLOWED',
        message: 'Origen no autorizado por la política CORS.',
        correlationId: req.correlationId || '',
      },
    });
    return;
  }
  if (process.env.NODE_ENV !== 'test') {
    console.error(`[API_ERROR] corr=${req.correlationId || ''}:`, safeMsg);
  }
  res.status(500).json({
    error: {
      code: 'INTERNAL_ERROR',
      message: 'Ocurrió un error interno inesperado.',
      correlationId: req.correlationId || '',
    },
  });
}
