import type { NextFunction, Request, Response } from 'express';
import crypto from 'node:crypto';
import type { DbClient } from '../db/pool.js';
import type { TokenVerifier, VerifiedIdentity } from '../auth/firebaseAdmin.js';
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
    }
  }
}

export function attachCorrelationId(req: Request, res: Response, next: NextFunction): void {
  const corr = req.header('x-correlation-id')?.trim().slice(0, 64) || `corr_${crypto.randomBytes(6).toString('hex')}`;
  req.correlationId = corr;
  res.setHeader('X-Correlation-Id', corr);
  next();
}

export function extractBearerToken(req: Request): string | null {
  const header = req.header('authorization') || '';
  const match = /^Bearer\s+(.+)$/i.exec(header.trim());
  return match?.[1]?.trim() || null;
}

export function createAuthenticateTokenOnly(verifier: TokenVerifier) {
  return async (req: Request, _res: Response, next: NextFunction): Promise<void> => {
    try {
      const token = extractBearerToken(req);
      if (!token) {
        throw Errors.unauthorized('UNAUTHENTICATED', 'Token Bearer requerido.');
      }
      let identity: VerifiedIdentity;
      try {
        identity = await verifier.verifyIdToken(token);
      } catch (err) {
        const msg = err instanceof Error ? err.message : 'TOKEN_INVALID';
        if (msg.includes('expired')) {
          throw Errors.unauthorized('TOKEN_EXPIRED', 'La sesión ha expirado. Inicia sesión nuevamente.');
        }
        if (msg.includes('revoked')) {
          throw Errors.unauthorized('TOKEN_REVOKED', 'La sesión fue revocada.');
        }
        throw Errors.unauthorized('TOKEN_INVALID', 'Token Firebase inválido.');
      }
      if (!identity.uid) {
        throw Errors.unauthorized('TOKEN_INVALID', 'Token sin identificador de usuario.');
      }
      req.authIdentity = identity;
      next();
    } catch (err) {
      next(err);
    }
  };
}

export function createRequireActiveUser(db: DbClient, verifier: TokenVerifier) {
  const verifyTokenOnly = createAuthenticateTokenOnly(verifier);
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
          }).catch(() => undefined);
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

export function createRateLimiter(windowMs: number, maxRequests: number) {
  const buckets = new Map<string, { count: number; resetAt: number }>();
  return (req: Request, _res: Response, next: NextFunction): void => {
    const now = Date.now();
    const key = req.userCtx?.uid || req.ip || 'anon';
    const entry = buckets.get(key);
    if (!entry || entry.resetAt <= now) {
      buckets.set(key, { count: 1, resetAt: now + windowMs });
      return next();
    }
    entry.count += 1;
    if (entry.count > maxRequests) {
      return next(Errors.tooManyRequests());
    }
    next();
  };
}

export function errorHandler(err: unknown, req: Request, res: Response, _next: NextFunction): void {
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
