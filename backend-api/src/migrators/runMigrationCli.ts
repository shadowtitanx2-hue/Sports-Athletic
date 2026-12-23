import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { loadConfig } from '../config.js';
import { createDbClient, type DbClient } from '../db/pool.js';
import { runMigrations } from '../db/migrate.js';
import {
  migrateFirestoreExportToPostgres,
  verifyMigrationParity,
  type FirestoreExportBundle,
  type MigrationReport,
  type ParityReport,
} from './firestoreToPostgresMigrator.js';

export const REQUIRED_PARITY_TABLES = [
  'users',
  'disciplines',
  'training_groups',
  'student_profiles',
  'teacher_profiles',
  'class_sessions',
  'attendance_records',
  'student_fees',
  'announcements',
  'inventory_items',
  'reviews',
] as const;

export async function findMissingTables(
  db: DbClient,
  tables: readonly string[] = REQUIRED_PARITY_TABLES
): Promise<string[]> {
  const { rows } = await db.query<{ table_name: string }>(
    `SELECT table_name
     FROM information_schema.tables
     WHERE table_schema = current_schema() AND table_type = 'BASE TABLE'`
  );
  const existing = new Set(rows.map((r) => String(r.table_name)));
  return tables.filter((table) => !existing.has(table));
}

export interface MigrationCliResult {
  mode: 'verify-only' | 'migrate';
  report?: MigrationReport;
  parity: ParityReport;
}

export async function executeMigrationRun(
  db: DbClient,
  bundle: FirestoreExportBundle,
  verifyOnly: boolean
): Promise<MigrationCliResult> {
  if (verifyOnly) {
    const missingTables = await findMissingTables(db);
    if (missingTables.length > 0) {
      throw new Error(
        `VERIFY_ONLY_MISSING_TABLES: ${missingTables.join(', ')} (no migrations were executed)`
      );
    }
    const parity = await verifyMigrationParity(db, bundle);
    return { mode: 'verify-only', parity };
  }

  await runMigrations(db);
  const report = await migrateFirestoreExportToPostgres(db, bundle);
  const parity = await verifyMigrationParity(db, bundle);
  return { mode: 'migrate', report, parity };
}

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
  if (config.nodeEnv === 'production' && !config.databaseUrl) {
    throw new Error('DATABASE_URL is mandatory in production');
  }
  const db = createDbClient({
    databaseUrl: config.databaseUrl || undefined,
    ssl: config.pgSsl,
    sslRejectUnauthorized: config.pgSslRejectUnauthorized,
    sslCa: config.pgSslCa,
    nodeEnv: config.nodeEnv,
    driver: config.pgTestDriver,
  });

  try {
    const result = await executeMigrationRun(db, bundle, verifyOnly);
    if (result.report) {
      console.log('MIGRATION_REPORT:', JSON.stringify(result.report, null, 2));
    }
    console.log('PARITY_REPORT:', JSON.stringify(result.parity, null, 2));
    if (!result.parity.ok) {
      process.exitCode = 2;
    }
  } finally {
    await db.close();
  }
}

const isMainModule =
  process.argv[1] !== undefined &&
  path.resolve(process.argv[1]) === path.resolve(fileURLToPath(import.meta.url));

if (isMainModule) {
  main().catch((err) => {
    console.error('MIGRATION_FAILED:', err);
    process.exit(1);
  });
}
