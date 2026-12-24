import { loadConfig } from './config.js';
import { createDbClient } from './db/pool.js';
import { runMigrations } from './db/migrate.js';
import {
  FirebaseAdminAppCheckVerifier,
  FirebaseAdminPushDispatcher,
  FirebaseAdminTokenVerifier,
  getOrInitFirebaseApp,
  isFirebaseAdminConfigError,
  resolveFirebaseAdminConfig,
} from './auth/firebaseAdmin.js';
import { InMemoryRateLimitStore, type RateLimitStore } from './middleware/authMiddleware.js';
import { RedisRateLimitStore } from './middleware/redisRateLimitStore.js';
import { createApp } from './app.js';

async function main() {
  const config = loadConfig();
  if (config.nodeEnv === 'production' && !config.databaseUrl) {
    throw new Error('DATABASE_URL is mandatory in production');
  }

  let firebaseConfig;
  let firebaseApp;
  try {
    firebaseConfig = resolveFirebaseAdminConfig(process.env, {
      expectedProjectId: config.firebaseProjectId,
    });
    firebaseApp = getOrInitFirebaseApp(process.env, {
      expectedProjectId: config.firebaseProjectId,
    });
  } catch (err) {
    if (isFirebaseAdminConfigError(err)) {
      console.error(`[sports-athletic-api] [FIREBASE_ADMIN_CONFIG_ERROR] code=${err.code} ${err.message}`);
    }
    throw err;
  }
  console.log(
    `[sports-athletic-api] firebase admin ready project=${firebaseConfig.projectId} source=${firebaseConfig.source}`
  );

  const db = createDbClient({
    databaseUrl: config.databaseUrl,
    ssl: config.pgSsl,
    sslRejectUnauthorized: config.pgSslRejectUnauthorized,
    sslCa: config.pgSslCa,
    nodeEnv: config.nodeEnv,
    driver: config.pgTestDriver,
  });

  if (process.env.AUTO_MIGRATE === 'true') {
    await runMigrations(db);
  } else {
    console.log('[sports-athletic-api] AUTO_MIGRATE is not true; skipping automatic migrations on startup.');
  }

  const rateLimitStore: RateLimitStore =
    config.rateLimitStore === 'redis'
      ? new RedisRateLimitStore({
          redisUrl: config.redisUrl,
          keyPrefix: config.redisKeyPrefix,
          timeoutMs: config.redisTimeoutMs,
          tlsRejectUnauthorized: config.redisTlsRejectUnauthorized,
          nodeEnv: config.nodeEnv,
        })
      : new InMemoryRateLimitStore();

  const tokenVerifier = new FirebaseAdminTokenVerifier(firebaseApp);
  const appCheckVerifier =
    config.appCheckMode !== 'off' ? new FirebaseAdminAppCheckVerifier(firebaseApp) : undefined;

  const app = createApp({
    db,
    config,
    tokenVerifier,
    userLookup: tokenVerifier,
    appCheckVerifier,
    pushDispatcher: new FirebaseAdminPushDispatcher(firebaseApp),
    rateLimitStore,
  });

  const server = app.listen(config.port, config.host, () => {
    console.log(
      `[sports-athletic-api] listening on http://${config.host}:${config.port} env=${config.nodeEnv} db=${db.driverName} rl=${config.rateLimitStore} appCheck=${config.appCheckMode} izipayLive=${config.izipayLiveEnabled}`
    );
  });
  // Render / reverse-proxy recommendation: avoid premature 502 resets from Node's 5s default keepAliveTimeout
  server.keepAliveTimeout = 120_000;
  server.headersTimeout = 125_000;
  server.on('error', (err: NodeJS.ErrnoException) => {
    console.error(
      `[sports-athletic-api] listen error host=${config.host} port=${config.port} code=${err.code || 'UNKNOWN'}:`,
      err.message
    );
    process.exit(1);
  });

  let shuttingDown = false;
  const shutdown = async (signal: string) => {
    if (shuttingDown) return;
    shuttingDown = true;
    console.log(`[sports-athletic-api] received ${signal}, shutting down gracefully...`);
    const forceTimer = setTimeout(() => {
      console.error('[sports-athletic-api] forced shutdown after grace period');
      process.exit(1);
    }, 10_000);
    forceTimer.unref();

    try {
      await new Promise<void>((resolve) => {
        server.close(() => resolve());
      });
      if (typeof rateLimitStore.close === 'function') {
        await rateLimitStore.close().catch(() => undefined);
      }
      await db.close();
      clearTimeout(forceTimer);
      process.exit(0);
    } catch (err) {
      clearTimeout(forceTimer);
      console.error('[sports-athletic-api] shutdown error:', err instanceof Error ? err.message : err);
      process.exit(1);
    }
  };
  process.on('SIGINT', () => {
    void shutdown('SIGINT');
  });
  process.on('SIGTERM', () => {
    void shutdown('SIGTERM');
  });
}

main().catch((err) => {
  console.error('Fatal server startup failure:', err);
  process.exit(1);
});
