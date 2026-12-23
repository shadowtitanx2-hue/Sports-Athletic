import fs from 'node:fs/promises';
import path from 'node:path';
import { loadConfig } from '../config.js';
import { createDbClient } from '../db/pool.js';
import { runMigrations } from '../db/migrate.js';
import {
  migrateFirestoreExportToPostgres,
  verifyMigrationParity,
  type FirestoreExportBundle,
} from './firestoreToPostgresMigrator.js';

function parseArgs(argv: string[]) {
  let filePath = '';
  let verifyOnly = false;
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i]!;
    if (arg === '--file' && argv[i + 1]) {
      filePath = argv[++i]!;
    } else if (arg === '--verify-only') {
      verifyOnly = true;
    } else if (!arg.startsWith('-') && !filePath) {
      filePath = arg;
    }
  }
  return { filePath, verifyOnly };
}

async function main() {
  const { filePath, verifyOnly } = parseArgs(process.argv.slice(2));
  if (!filePath) {
    console.error('Uso: tsx src/migrators/runMigrationCli.ts --file <ruta_export.json> [--verify-only]');
    process.exit(1);
  }

  const resolvedPath = path.resolve(process.cwd(), filePath);
  const raw = await fs.readFile(resolvedPath, 'utf8');
  const bundle = JSON.parse(raw) as FirestoreExportBundle;

  const config = loadConfig();
  const db = createDbClient({
    databaseUrl: config.databaseUrl || undefined,
    ssl: config.pgSsl,
    driver: config.pgTestDriver,
  });

  try {
    await runMigrations(db);
    if (!verifyOnly) {
      const report = await migrateFirestoreExportToPostgres(db, bundle);
      console.log('MIGRATION_REPORT:', JSON.stringify(report, null, 2));
    }
    const parity = await verifyMigrationParity(db, bundle);
    console.log('PARITY_REPORT:', JSON.stringify(parity, null, 2));
    if (!parity.ok) {
      process.exitCode = 2;
    }
  } finally {
    await db.close();
  }
}

main().catch((err) => {
  console.error('MIGRATION_FAILED:', err);
  process.exit(1);
});
