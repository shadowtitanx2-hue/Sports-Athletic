import fs from 'node:fs/promises';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { DbClient, runRawSqlScript } from './pool.js';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

export async function runMigrations(db: DbClient, customMigrationsDir?: string): Promise<string[]> {
  const migrationsDir = customMigrationsDir || path.join(__dirname, 'migrations');
  const entries = await fs.readdir(migrationsDir);
  const sqlFiles = entries.filter((f) => f.endsWith('.sql')).sort();

  await db.query(`
    CREATE TABLE IF NOT EXISTS schema_migrations (
      version INTEGER PRIMARY KEY,
      name TEXT NOT NULL,
      applied_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
    )
  `);

  const appliedRows = await db.query<{ version: number }>('SELECT version FROM schema_migrations');
  const applied = new Set(appliedRows.rows.map((r) => Number(r.version)));

  const executed: string[] = [];
  for (const file of sqlFiles) {
    const match = /^(\d+)_/.exec(file);
    const version = match ? Number(match[1]) : 0;
    if (!version || applied.has(version)) continue;

    const fullPath = path.join(migrationsDir, file);
    const sql = await fs.readFile(fullPath, 'utf8');
    await db.transaction(async (tx) => {
      await runRawSqlScript(tx, sql);
      await tx.query(
        'INSERT INTO schema_migrations (version, name) VALUES ($1, $2)',
        [version, file]
      );
    });
    executed.push(file);
  }
  return executed;
}
