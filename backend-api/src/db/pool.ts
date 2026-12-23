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
  transaction<R>(fn: (tx: DbClient) => Promise<R>): Promise<R>;
  close(): Promise<void>;
  readonly driverName: 'pg' | 'pglite';
}

class PgPoolAdapter implements DbClient {
  readonly driverName = 'pg' as const;
  private readonly pool: pg.Pool;

  constructor(databaseUrl: string, ssl: boolean) {
    this.pool = new pg.Pool({
      connectionString: databaseUrl,
      ssl: ssl ? { rejectUnauthorized: false } : undefined,
      max: 20,
      idleTimeoutMillis: 30_000,
    });
  }

  async query<T extends QueryResultRow = QueryResultRow>(
    sql: string,
    params: unknown[] = []
  ): Promise<DbQueryResult<T>> {
    const res = await this.pool.query<T>(sql, params);
    return { rows: res.rows, rowCount: res.rowCount ?? res.rows.length };
  }

  async transaction<R>(fn: (tx: DbClient) => Promise<R>): Promise<R> {
    const client = await this.pool.connect();
    try {
      await client.query('BEGIN');
      const txClient: DbClient = {
        driverName: 'pg',
        query: async <T extends QueryResultRow = QueryResultRow>(
          sql: string,
          params: unknown[] = []
        ) => {
          const res = await client.query<T>(sql, params);
          return { rows: res.rows, rowCount: res.rowCount ?? res.rows.length };
        },
        transaction: async <Nested>(nestedFn: (nestedTx: DbClient) => Promise<Nested>) =>
          nestedFn(txClient),
        close: async () => {},
      };
      const result = await fn(txClient);
      await client.query('COMMIT');
      return result;
    } catch (err) {
      await client.query('ROLLBACK');
      throw err;
    } finally {
      client.release();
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

  async execScript(sql: string): Promise<void> {
    await this.withLock(async () => {
      const db = (await this.instancePromise) as { exec: (q: string) => Promise<unknown> };
      await db.exec(sql);
    });
  }

  async query<T extends QueryResultRow = QueryResultRow>(
    sql: string,
    params: unknown[] = []
  ): Promise<DbQueryResult<T>> {
    return this.withLock(() => this.rawQuery<T>(sql, params));
  }

  async transaction<R>(fn: (tx: DbClient) => Promise<R>): Promise<R> {
    return this.withLock(async () => {
      await this.rawQuery('BEGIN');
      const txClient: DbClient = {
        driverName: 'pglite',
        query: <T extends QueryResultRow = QueryResultRow>(sql: string, params: unknown[] = []) =>
          this.rawQuery<T>(sql, params),
        transaction: async <Nested>(nestedFn: (nestedTx: DbClient) => Promise<Nested>) =>
          nestedFn(txClient),
        close: async () => {},
      };
      try {
        const result = await fn(txClient);
        await this.rawQuery('COMMIT');
        return result;
      } catch (err) {
        await this.rawQuery('ROLLBACK');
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
  driver?: 'pg' | 'pglite';
  pgliteDir?: string;
}): DbClient {
  if (options.driver === 'pglite' || !options.databaseUrl) {
    return new PGliteAdapter(options.pgliteDir);
  }
  return new PgPoolAdapter(options.databaseUrl, Boolean(options.ssl));
}

export async function runRawSqlScript(db: DbClient, sql: string): Promise<void> {
  if (db instanceof PGliteAdapter) {
    await db.execScript(sql);
  } else {
    await db.query(sql);
  }
}
