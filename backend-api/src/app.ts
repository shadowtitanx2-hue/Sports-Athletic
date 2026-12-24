import express, { type Express } from 'express';
import helmet from 'helmet';
import cors from 'cors';
import type { DbClient } from './db/pool.js';
import type { EnvConfig } from './config.js';
import type {
  AppCheckVerifier,
  PushDispatcher,
  TokenVerifier,
  UserLookupService,
} from './auth/firebaseAdmin.js';
import {
  attachCorrelationId,
  createAppCheckMiddleware,
  createAuthenticateTokenOnly,
  createRateLimiter,
  createRequireActiveUser,
  errorHandler,
  InMemoryRateLimitStore,
  type RateLimitStore,
} from './middleware/authMiddleware.js';
import { createPublicRoutes } from './routes/publicRoutes.js';
import { createAuthUsersRoutes } from './routes/authUsersRoutes.js';
import { createAcademyRoutes } from './routes/academyRoutes.js';
import { createSchedulesAttendanceRoutes } from './routes/schedulesAttendanceRoutes.js';
import { createFinanceRoutes } from './routes/financeRoutes.js';
import { createSportsRoutes } from './routes/sportsRoutes.js';
import { createCommunicationInventoryLegalRoutes } from './routes/communicationInventoryLegalRoutes.js';
import { createExtendedRoutes } from './routes/extendedRoutes.js';
import { Errors } from './errors.js';

export interface AppDependencies {
  db: DbClient;
  config: EnvConfig;
  tokenVerifier: TokenVerifier;
  userLookup?: UserLookupService;
  appCheckVerifier?: AppCheckVerifier;
  pushDispatcher?: PushDispatcher;
  rateLimitStore?: RateLimitStore;
}

function isUserLookupService(candidate: unknown): candidate is UserLookupService {
  return (
    typeof candidate === 'object' &&
    candidate !== null &&
    'getUserByUid' in candidate &&
    typeof (candidate as UserLookupService).getUserByUid === 'function'
  );
}

export function createApp(deps: AppDependencies): Express {
  const app = express();
  app.disable('x-powered-by');
  app.set('trust proxy', deps.config.trustProxy);

  const rateLimitStore = deps.rateLimitStore ?? new InMemoryRateLimitStore();
  if (!deps.rateLimitStore && deps.config.nodeEnv === 'production') {
    console.warn(
      '[RATE_LIMIT_WARN] Usando InMemoryRateLimitStore en producción (solo apto para una única instancia); usa RATE_LIMIT_STORE=redis para múltiples instancias.'
    );
  }

  const userLookup: UserLookupService | undefined =
    deps.userLookup ?? (isUserLookupService(deps.tokenVerifier) ? deps.tokenVerifier : undefined);

  app.use(helmet());
  app.use(
    cors({
      origin(origin, callback) {
        // Mobile native clients (OkHttp/Retrofit) omit Origin header
        if (!origin || deps.config.allowedOrigins.includes(origin)) {
          return callback(null, true);
        }
        return callback(new Error('CORS_ORIGIN_NOT_ALLOWED'));
      },
      credentials: false,
      methods: ['GET', 'POST', 'PUT', 'PATCH', 'DELETE', 'OPTIONS'],
      allowedHeaders: ['Authorization', 'Content-Type', 'X-Correlation-Id', 'X-Firebase-AppCheck'],
    })
  );
  app.use(express.json({ limit: '512kb' }));
  app.use(attachCorrelationId);
  app.use(
    createRateLimiter(deps.config.rateLimitWindowMs, deps.config.rateLimitMaxRequests, {
      store: rateLimitStore,
      keyPrefix: 'global',
      keyMode: 'ip',
    })
  );

  const isStrictAuthOrUserMgmtRoute = (req: express.Request): boolean => {
    const p = req.path;
    if (p === '/auth/session/ensure' && req.method === 'POST') return true;
    if (p === '/auth/first-access-setup' && req.method === 'POST') return true;
    if (p === '/auth/recovery-code/verify' && req.method === 'POST') return true;
    if (p === '/auth/super-admin-recovery/verify' && req.method === 'POST') return true;
    if (p === '/auth/invites' && req.method === 'POST') return true;
    if (/^\/auth\/invites\/(validate|claim)$/.test(p) && req.method === 'POST') return true;
    if (/^\/auth\/invites\/[^/]+\/(regenerate|revoke)$/.test(p) && req.method === 'POST') return true;
    if (p === '/auth/admin-access-codes' && req.method === 'POST') return true;
    if (p === '/auth/admin-access-codes/verify' && req.method === 'POST') return true;
    if (/^\/users\/[^/]+\/reset-access$/.test(p) && req.method === 'POST') return true;
    if (/^\/users\/[^/]+\/role$/.test(p) && req.method === 'PATCH') return true;
    if (p === '/users' && req.method === 'POST') return true;
    return false;
  };

  const strictAuthIpLimiter = createRateLimiter(
    deps.config.rateLimitWindowMs,
    deps.config.authRateLimitMaxRequests,
    {
      store: rateLimitStore,
      keyPrefix: 'auth',
      keyMode: 'ip',
    }
  );
  const globalIdentityLimiter = createRateLimiter(
    deps.config.rateLimitWindowMs,
    deps.config.rateLimitMaxRequests,
    {
      store: rateLimitStore,
      keyPrefix: 'global',
      keyMode: 'identity',
    }
  );
  const strictAuthIdentityLimiter = createRateLimiter(
    deps.config.rateLimitWindowMs,
    deps.config.authRateLimitMaxRequests,
    {
      store: rateLimitStore,
      keyPrefix: 'auth',
      keyMode: 'identity',
    }
  );

  const appCheckMiddleware = createAppCheckMiddleware(deps.config.appCheckMode, deps.appCheckVerifier);

  const afterVerifiedLimiters = [
    globalIdentityLimiter,
    (req: express.Request, res: express.Response, next: express.NextFunction) => {
      if (!isStrictAuthOrUserMgmtRoute(req)) {
        return next();
      }
      return strictAuthIdentityLimiter(req, res, next);
    },
  ];

  const verifyTokenOnly = createAuthenticateTokenOnly(deps.tokenVerifier, afterVerifiedLimiters);
  const requireActiveUser = createRequireActiveUser(deps.db, deps.tokenVerifier, afterVerifiedLimiters);

  const v1 = express.Router();
  v1.use(createPublicRoutes(deps.db));
  v1.use((req, res, next) => {
    if (req.path.startsWith('/public/') || req.path === '/health') {
      return next();
    }
    return appCheckMiddleware(req, res, next);
  });
  v1.use((req, res, next) => {
    if (!isStrictAuthOrUserMgmtRoute(req)) {
      return next();
    }
    return strictAuthIpLimiter(req, res, next);
  });
  v1.use(
    createAuthUsersRoutes(deps.db, verifyTokenOnly, requireActiveUser, userLookup, {
      superAdminRecoveryEnabled: deps.config.superAdminRecoveryEnabled,
    })
  );
  v1.use(createAcademyRoutes(deps.db, requireActiveUser));
  v1.use(createSchedulesAttendanceRoutes(deps.db, deps.config, requireActiveUser));
  v1.use(createFinanceRoutes(deps.db, deps.config, requireActiveUser));
  v1.use(createSportsRoutes(deps.db, requireActiveUser));
  v1.use(createCommunicationInventoryLegalRoutes(deps.db, requireActiveUser, deps.pushDispatcher));
  v1.use(createExtendedRoutes(deps.db, verifyTokenOnly, requireActiveUser));

  app.get('/health', async (_req, res, next) => {
    try {
      await deps.db.query('SELECT 1 AS ok');
      res.json({ status: 'ok', database: deps.db.driverName, apiVersion: 'v1' });
    } catch (err) {
      next(err);
    }
  });

  app.use('/api/v1', v1);

  app.use((_req, _res, next) => {
    next(Errors.notFound('Endpoint no encontrado.'));
  });
  app.use(errorHandler);

  return app;
}
