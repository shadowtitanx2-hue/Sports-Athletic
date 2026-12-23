import { loadConfig } from './config.js';
import { createDbClient } from './db/pool.js';
import { runMigrations } from './db/migrate.js';
import {
  FirebaseAdminAppCheckVerifier,
  FirebaseAdminPushDispatcher,
  FirebaseAdminTokenVerifier,
} from './auth/firebaseAdmin.js';
import { InMemoryRateLimitStore, type RateLimitStore } from './middleware/authMiddleware.js';
import { RedisRateLimitStore } from './middleware/redisRateLimitStore.js';
import { createApp } from './app.js';

async function main() {
  const config = loadConfig();
  if (config.nodeEnv === 'production' && !config.databaseUrl) {
    throw new Error('DATABASE_URL is mandatory in production');
  }

  const db = createDbClient({
    databaseUrl: config.databaseUrl,
    ssl: config.pgSsl,
    sslRejectUnauthorized: config.pgSslRejectUnauthorized,
    sslCa: config.pgSslCa,
    nodeEnv: config.nodeEnv,
    driver: config.pgTestDriver,
  });

  await runMigrations(db);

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

  const tokenVerifier = new FirebaseAdminTokenVerifier();
  const appCheckVerifier =
    config.appCheckMode !== 'off' ? new FirebaseAdminAppCheckVerifier() : undefined;

  const app = createApp({
    db,
    config,
    tokenVerifier,
    userLookup: tokenVerifier,
    appCheckVerifier,
    pushDispatcher: new FirebaseAdminPushDispatcher(),
    rateLimitStore,
  });

  const server = app.listen(config.port, () => {
    console.log(
      `[sports-athletic-api] listening on :${config.port} env=${config.nodeEnv} db=${db.driverName} rl=${config.rateLimitStore} appCheck=${config.appCheckMode} izipayLive=${config.izipayLiveEnabled}`
    );
  });

  const shutdown = async () => {
    server.close();
    if (typeof rateLimitStore.close === 'function') {
      await rateLimitStore.close().catch(() => undefined);
    }
    await db.close();
    process.exit(0);
  };
  process.on('SIGINT', shutdown);
  process.on('SIGTERM', shutdown);
}

main().catch((err) => {
  console.error('Fatal server startup failure:', err);
  process.exit(1);
});
