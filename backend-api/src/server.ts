import { loadConfig } from './config.js';
import { createDbClient } from './db/pool.js';
import { runMigrations } from './db/migrate.js';
import { FirebaseAdminPushDispatcher, FirebaseAdminTokenVerifier } from './auth/firebaseAdmin.js';
import { createApp } from './app.js';

async function main() {
  const config = loadConfig();
  if (config.nodeEnv === 'production' && !config.databaseUrl) {
    throw new Error('DATABASE_URL is mandatory in production');
  }

  const db = createDbClient({
    databaseUrl: config.databaseUrl,
    ssl: config.pgSsl,
    driver: config.pgTestDriver,
  });

  await runMigrations(db);

  const app = createApp({
    db,
    config,
    tokenVerifier: new FirebaseAdminTokenVerifier(),
    pushDispatcher: new FirebaseAdminPushDispatcher(),
  });

  const server = app.listen(config.port, () => {
    console.log(
      `[sports-athletic-api] listening on :${config.port} env=${config.nodeEnv} db=${db.driverName} izipayLive=${config.izipayLiveEnabled}`
    );
  });

  const shutdown = async () => {
    server.close();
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
