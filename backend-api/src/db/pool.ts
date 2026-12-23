import pg from 'pg';

export interface QueryResultRow {
  [column: string]: unknown;
}

export interface DbQueryResult<T extends QueryResultRow = QueryResultRow> {
  rows: T[];
  rowCount: number;
}

export interface DbClient {
  query<T extends QueryResultRow = QueryResultRow>(
    sql: string,
    params?: unknown[]
  ): Promise<DbQueryResult<T>>;
  exec?(sql: string): Promise<void>;
  transaction<R>(fn: (tx: DbClient) => Promise<R>): Promise<R>;
  close(): Promise<void>;
  readonly driverName: 'pg' | 'pglite';
}

export interface PgSslOptions {
  ssl?: boolean;
  rejectUnauthorized?: boolean;
  ca?: string;
  nodeEnv?: string;
  databaseUrl?: string;
}

const CONFLICTING_SSL_QUERY_PARAMS = [
  'ssl',
  'sslmode',
  'uselibpqcompat',
  'sslcert',
  'sslkey',
  'sslrootcert',
] as const;

interface UrlSslParams {
  sslMode: string;
  sslParam: string;
  sslNegotiation: string;
}

function parseUrlSslParams(databaseUrl?: string): UrlSslParams {
  if (!databaseUrl) return { sslMode: '', sslParam: '', sslNegotiation: '' };
  try {
    const parsed = new URL(databaseUrl);
    return {
      sslMode: (parsed.searchParams.get('sslmode') || '').trim().toLowerCase(),
      sslParam: (parsed.searchParams.get('ssl') || '').trim().toLowerCase(),
      sslNegotiation: (parsed.searchParams.get('sslnegotiation') || '').trim().toLowerCase(),
    };
  } catch {
    return { sslMode: '', sslParam: '', sslNegotiation: '' };
  }
}

function stripConflictingSslParams(databaseUrl: string): string {
  try {
    const parsed = new URL(databaseUrl);
    let changed = false;
    for (const key of CONFLICTING_SSL_QUERY_PARAMS) {
      if (parsed.searchParams.has(key)) {
        parsed.searchParams.delete(key);
        changed = true;
      }
    }
    return changed ? parsed.toString() : databaseUrl;
  } catch {
    return databaseUrl;
  }
}

export function buildPgSslConfig(options: PgSslOptions): pg.PoolConfig['ssl'] {
  const nodeEnv = options.nodeEnv ?? process.env.NODE_ENV ?? 'development';
  const { sslMode, sslParam, sslNegotiation } = parseUrlSslParams(options.databaseUrl);
  if (nodeEnv === 'production' && (sslMode === 'no-verify' || sslParam === 'no-verify')) {
    throw new Error('PG_SSL_REJECT_UNAUTHORIZED cannot be false in production (sslmode=no-verify)');
  }
  const urlRequiresSsl =
    sslMode === 'require' ||
    sslMode === 'verify-ca' ||
    sslMode === 'verify-full' ||
    sslParam === 'true' ||
    sslParam === '1' ||
    sslNegotiation === 'direct';
  if (!options.ssl && !urlRequiresSsl) return undefined;

  const rejectUnauthorized = options.rejectUnauthorized ?? true;
  if (nodeEnv === 'production' && !rejectUnauthorized) {
    throw new Error('PG_SSL_REJECT_UNAUTHORIZED cannot be false in production');
  }
  const sslConfig: Exclude<pg.PoolConfig['ssl'], boolean | undefined> = {
    rejectUnauthorized,
  };
  if (options.ca && options.ca.trim().length > 0) {
    sslConfig.ca = options.ca;
  }
  return sslConfig;
}

export function buildPgPoolConfig(
  databaseUrl: string,
  options: Omit<PgSslOptions, 'databaseUrl'>
): pg.PoolConfig {
  const sslConfig = buildPgSslConfig({ ...options, databaseUrl });
  // pg runs Object.assign({}, config, parse(connectionString)), so leaving
  // sslmode/ssl/sslrootcert/uselibpqcompat in the URL would overwrite sslConfig.
  const connectionString =
    sslConfig !== undefined ? stripConflictingSslParams(databaseUrl) : databaseUrl;
  return {
    connectionString,
    ssl: sslConfig,
    max: 20,
    idleTimeoutMillis: 30_000,
    connectionTimeoutMillis: 15_000,
  };
}

class PgPoolAdapter implements DbClient {
  readonly driverName = 'pg' as const;
  private readonly pool: pg.Pool;

  constructor(poolConfig: pg.PoolConfig) {
    this.pool = new pg.Pool(poolConfig);
  }

  async query<T extends QueryResultRow = QueryResultRow>(
    sql: string,
    params: unknown[] = []
  ): Promise<DbQueryResult<T>> {
    const res = await this.pool.query<T>(sql, params);
    return { rows: res.rows, rowCount: res.rowCount ?? res.rows.length };
  }

  async exec(sql: string): Promise<void> {
    await this.pool.query(sql);
  }

  async transaction<R>(fn: (tx: DbClient) => Promise<R>): Promise<R> {
    const client = await this.pool.connect();
    let destroyClient = false;
    let savepointSeq = 0;

    const makeTxClient = (depth: number): DbClient => {
      const txClient: DbClient = {
        driverName: 'pg',
        query: async <T extends QueryResultRow = QueryResultRow>(
          sql: string,
          params: unknown[] = []
        ) => {
          const res = await client.query<T>(sql, params);
          return { rows: res.rows, rowCount: res.rowCount ?? res.rows.length };
        },
        exec: async (sql: string) => {
          await client.query(sql);
        },
        transaction: async <Nested>(nestedFn: (nestedTx: DbClient) => Promise<Nested>) => {
          savepointSeq += 1;
          const spName = `sp_${depth}_${savepointSeq}`;
          await client.query(`SAVEPOINT ${spName}`);
          try {
            const nestedResult = await nestedFn(makeTxClient(depth + 1));
            await client.query(`RELEASE SAVEPOINT ${spName}`);
            return nestedResult;
          } catch (nestedErr) {
            try {
              await client.query(`ROLLBACK TO SAVEPOINT ${spName}`);
              await client.query(`RELEASE SAVEPOINT ${spName}`);
            } catch (rbErr) {
              destroyClient = true;
              console.error('[DB_SAVEPOINT_ROLLBACK_ERROR]', rbErr instanceof Error ? rbErr.message : rbErr);
            }
            throw nestedErr;
          }
        },
        close: async () => {},
      };
      return txClient;
    };

    try {
      await client.query('BEGIN');
      const result = await fn(makeTxClient(0));
      try {
        await client.query('COMMIT');
      } catch (commitErr) {
        try {
          await client.query('ROLLBACK');
        } catch (rbErr) {
          destroyClient = true;
          console.error('[DB_ROLLBACK_AFTER_COMMIT_ERROR]', rbErr instanceof Error ? rbErr.message : rbErr);
        }
        throw commitErr;
      }
      return result;
    } catch (err) {
      if (!destroyClient) {
        try {
          await client.query('ROLLBACK');
        } catch (rbErr) {
          destroyClient = true;
          console.error('[DB_ROLLBACK_ERROR]', rbErr instanceof Error ? rbErr.message : rbErr);
        }
      }
      throw err;
    } finally {
      client.release(destroyClient ? true : undefined);
    }
  }

  async close(): Promise<void> {
    await this.pool.end();
  }
}

class PGliteAdapter implements DbClient {
  readonly driverName = 'pglite' as const;
  private readonly instancePromise: Promise<unknown>;
  private mutex: Promise<void> = Promise.resolve();

  constructor(dataDir?: string) {
    this.instancePromise = (async () => {
      const mod = await import('@electric-sql/pglite');
      return dataDir ? new mod.PGlite(dataDir) : new mod.PGlite();
    })();
  }

  private async withLock<R>(fn: () => Promise<R>): Promise<R> {
    const previous = this.mutex;
    let release!: () => void;
    this.mutex = new Promise<void>((resolve) => {
      release = resolve;
    });
    await previous;
    try {
      return await fn();
    } finally {
      release();
    }
  }

  private async rawQuery<T extends QueryResultRow = QueryResultRow>(
    sql: string,
    params: unknown[] = []
  ): Promise<DbQueryResult<T>> {
    const db = (await this.instancePromise) as {
      query: (q: string, p?: unknown[]) => Promise<{ rows: T[]; affectedRows?: number }>;
      exec: (q: string) => Promise<unknown>;
    };
    const res = await db.query(sql, params);
    return {
      rows: res.rows ?? [],
      rowCount: res.affectedRows ?? res.rows?.length ?? 0,
    };
  }

  private async rawExec(sql: string): Promise<void> {
    const db = (await this.instancePromise) as { exec: (q: string) => Promise<unknown> };
    await db.exec(sql);
  }

  async execScript(sql: string): Promise<void> {
    await this.withLock(() => this.rawExec(sql));
  }

  async exec(sql: string): Promise<void> {
    await this.execScript(sql);
  }

  async query<T extends QueryResultRow = QueryResultRow>(
    sql: string,
    params: unknown[] = []
  ): Promise<DbQueryResult<T>> {
    return this.withLock(() => this.rawQuery<T>(sql, params));
  }

  async transaction<R>(fn: (tx: DbClient) => Promise<R>): Promise<R> {
    return this.withLock(async () => {
      let savepointSeq = 0;

      const makeTxClient = (depth: number): DbClient => {
        const txClient: DbClient = {
          driverName: 'pglite',
          query: <T extends QueryResultRow = QueryResultRow>(sql: string, params: unknown[] = []) =>
            this.rawQuery<T>(sql, params),
          // Runs directly while outer mutex is already held (avoids deadlock)
          exec: (sql: string) => this.rawExec(sql),
          transaction: async <Nested>(nestedFn: (nestedTx: DbClient) => Promise<Nested>) => {
            savepointSeq += 1;
            const spName = `sp_${depth}_${savepointSeq}`;
            await this.rawQuery(`SAVEPOINT ${spName}`);
            try {
              const nestedResult = await nestedFn(makeTxClient(depth + 1));
              await this.rawQuery(`RELEASE SAVEPOINT ${spName}`);
              return nestedResult;
            } catch (nestedErr) {
              try {
                await this.rawQuery(`ROLLBACK TO SAVEPOINT ${spName}`);
                await this.rawQuery(`RELEASE SAVEPOINT ${spName}`);
              } catch (rbErr) {
                console.error('[PGLITE_SAVEPOINT_ROLLBACK_ERROR]', rbErr instanceof Error ? rbErr.message : rbErr);
              }
              throw nestedErr;
            }
          },
          close: async () => {},
        };
        return txClient;
      };

      await this.rawQuery('BEGIN');
      try {
        const result = await fn(makeTxClient(0));
        try {
          await this.rawQuery('COMMIT');
        } catch (commitErr) {
          try {
            await this.rawQuery('ROLLBACK');
          } catch (rbErr) {
            console.error('[PGLITE_ROLLBACK_AFTER_COMMIT_ERROR]', rbErr instanceof Error ? rbErr.message : rbErr);
          }
          throw commitErr;
        }
        return result;
      } catch (err) {
        try {
          await this.rawQuery('ROLLBACK');
        } catch (rbErr) {
          console.error('[PGLITE_ROLLBACK_ERROR]', rbErr instanceof Error ? rbErr.message : rbErr);
        }
        throw err;
      }
    });
  }

  async close(): Promise<void> {
    const db = (await this.instancePromise) as { close: () => Promise<void> };
    await db.close();
  }
}

export function createDbClient(options: {
  databaseUrl?: string;
  ssl?: boolean;
  sslRejectUnauthorized?: boolean;
  sslCa?: string;
  nodeEnv?: string;
  driver?: 'pg' | 'pglite';
  pgliteDir?: string;
}): DbClient {
  if (options.driver === 'pglite' || !options.databaseUrl) {
    return new PGliteAdapter(options.pgliteDir);
  }
  const poolConfig = buildPgPoolConfig(options.databaseUrl, {
    ssl: options.ssl,
    rejectUnauthorized: options.sslRejectUnauthorized,
    ca: options.sslCa,
    nodeEnv: options.nodeEnv,
  });
  return new PgPoolAdapter(poolConfig);
}

export async function runRawSqlScript(db: DbClient, sql: string): Promise<void> {
  if (typeof db.exec === 'function') {
    await db.exec(sql);
  } else if (db instanceof PGliteAdapter) {
    await db.execScript(sql);
  } else {
    await db.query(sql);
  }
}
