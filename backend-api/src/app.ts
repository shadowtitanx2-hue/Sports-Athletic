import express, { type Express } from 'express';
import helmet from 'helmet';
import cors from 'cors';
import type { DbClient } from './db/pool.js';
import type { EnvConfig } from './config.js';
import type { PushDispatcher, TokenVerifier } from './auth/firebaseAdmin.js';
import {
  attachCorrelationId,
  createAuthenticateTokenOnly,
  createRateLimiter,
  createRequireActiveUser,
  errorHandler,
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
  pushDispatcher?: PushDispatcher;
}

export function createApp(deps: AppDependencies): Express {
  const app = express();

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
      allowedHeaders: ['Authorization', 'Content-Type', 'X-Correlation-Id'],
    })
  );
  app.use(express.json({ limit: '512kb' }));
  app.use(attachCorrelationId);
  app.use(createRateLimiter(deps.config.rateLimitWindowMs, deps.config.rateLimitMaxRequests));

  const verifyTokenOnly = createAuthenticateTokenOnly(deps.tokenVerifier);
  const requireActiveUser = createRequireActiveUser(deps.db, deps.tokenVerifier);

  const v1 = express.Router();
  v1.use(createPublicRoutes(deps.db));
  v1.use(createAuthUsersRoutes(deps.db, verifyTokenOnly, requireActiveUser));
  v1.use(createAcademyRoutes(deps.db, requireActiveUser));
  v1.use(createSchedulesAttendanceRoutes(deps.db, deps.config, requireActiveUser));
  v1.use(createFinanceRoutes(deps.db, deps.config, requireActiveUser));
  v1.use(createSportsRoutes(deps.db, requireActiveUser));
  v1.use(createCommunicationInventoryLegalRoutes(deps.db, requireActiveUser, deps.pushDispatcher));
  v1.use(createExtendedRoutes(deps.db, verifyTokenOnly, requireActiveUser));

  app.use('/api/v1', v1);

  app.use((_req, _res, next) => {
    next(Errors.notFound('Endpoint no encontrado.'));
  });
  app.use(errorHandler);

  return app;
}
