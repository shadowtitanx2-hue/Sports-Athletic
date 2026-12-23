import 'node:process';
import { loadConfig } from '../config.js';
import { createDbClient } from './pool.js';
import { runMigrations } from './migrate.js';

async function main() {
  const cfg = loadConfig();
  if (cfg.nodeEnv === 'production' && !cfg.databaseUrl) {
    throw new Error('DATABASE_URL is mandatory in production');
  }
  const db = createDbClient({
    databaseUrl: cfg.databaseUrl,
    ssl: cfg.pgSsl,
    sslRejectUnauthorized: cfg.pgSslRejectUnauthorized,
    sslCa: cfg.pgSslCa,
    nodeEnv: cfg.nodeEnv,
    driver: cfg.pgTestDriver,
  });
  try {
    const executed = await runMigrations(db);
    console.log(`Migrations completed (${db.driverName}):`, executed);
  } finally {
    await db.close();
  }
}

main().catch((err) => {
  console.error('Migration failed:', err);
  process.exit(1);
});
