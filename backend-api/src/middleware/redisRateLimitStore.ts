import net from 'node:net';
import tls from 'node:tls';
import type { RateLimitHitResult, RateLimitStore } from './authMiddleware.js';

const RATE_LIMIT_LUA =
  "local c = redis.call('INCR', KEYS[1]) if c == 1 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) end local ttl = redis.call('PTTL', KEYS[1]) if ttl < 0 then redis.call('PEXPIRE', KEYS[1], ARGV[1]) ttl = tonumber(ARGV[1]) end return {c, ttl}";

interface ParsedRedisUrl {
  host: string;
  port: number;
  username?: string;
  password?: string;
  dbIndex: number;
  useTls: boolean;
}

function parseRedisUrl(rawUrl: string): ParsedRedisUrl {
  const url = new URL(rawUrl);
  if (url.protocol !== 'redis:' && url.protocol !== 'rediss:') {
    throw new Error(`Unsupported Redis protocol: ${url.protocol}`);
  }
  const dbPath = url.pathname.replace('/', '').trim();
  const dbIndex = dbPath ? Number(dbPath) : 0;
  return {
    host: url.hostname || '127.0.0.1',
    port: url.port ? Number(url.port) : 6379,
    username: url.username ? decodeURIComponent(url.username) : undefined,
    password: url.password ? decodeURIComponent(url.password) : undefined,
    dbIndex: Number.isInteger(dbIndex) && dbIndex >= 0 ? dbIndex : 0,
    useTls: url.protocol === 'rediss:',
  };
}

function encodeCommand(args: string[]): string {
  let out = `*${args.length}\r\n`;
  for (const arg of args) {
    const byteLen = Buffer.byteLength(arg, 'utf8');
    out += `$${byteLen}\r\n${arg}\r\n`;
  }
  return out;
}

class RespErrorValue {
  constructor(public readonly message: string) {}
}

type RespValue = string | number | null | RespErrorValue | RespValue[];

function parseResp(buffer: Buffer, offset = 0): { value: RespValue; nextOffset: number } | null {
  if (offset >= buffer.length) return null;
  const lineEnd = buffer.indexOf('\r\n', offset);
  if (lineEnd === -1) return null;

  const prefix = String.fromCharCode(buffer[offset]!);
  const payload = buffer.subarray(offset + 1, lineEnd).toString('utf8');

  if (prefix === '+') {
    return { value: payload, nextOffset: lineEnd + 2 };
  }
  if (prefix === ':') {
    return { value: Number(payload), nextOffset: lineEnd + 2 };
  }
  if (prefix === '-') {
    return { value: new RespErrorValue(payload), nextOffset: lineEnd + 2 };
  }
  if (prefix === '$') {
    const len = Number(payload);
    if (len < 0) return { value: null, nextOffset: lineEnd + 2 };
    const start = lineEnd + 2;
    const end = start + len;
    if (buffer.length < end + 2) return null;
    return { value: buffer.subarray(start, end).toString('utf8'), nextOffset: end + 2 };
  }
  if (prefix === '*') {
    const count = Number(payload);
    if (count < 0) return { value: null, nextOffset: lineEnd + 2 };
    const arr: RespValue[] = [];
    let cursor = lineEnd + 2;
    for (let i = 0; i < count; i++) {
      const parsed = parseResp(buffer, cursor);
      if (!parsed) return null;
      arr.push(parsed.value);
      cursor = parsed.nextOffset;
    }
    return { value: arr, nextOffset: cursor };
  }
  throw new Error(`REDIS_PROTOCOL_ERROR: unexpected prefix ${prefix}`);
}

export interface RedisRateLimitStoreOptions {
  redisUrl: string;
  keyPrefix?: string;
  timeoutMs?: number;
  tlsRejectUnauthorized?: boolean;
  nodeEnv?: string;
}

/**
 * Distributed fixed-window RateLimitStore speaking RESP2 directly over net/tls
 * without extra third-party dependencies. Uses atomic Lua INCR + PEXPIRE + PTTL.
 */
export class RedisRateLimitStore implements RateLimitStore {
  private readonly target: ParsedRedisUrl;
  private readonly keyPrefix: string;
  private readonly timeoutMs: number;
  private readonly tlsRejectUnauthorized: boolean;
  private socket: net.Socket | tls.TLSSocket | null = null;
  private buffer: Buffer = Buffer.alloc(0);
  private pendingQueue: Array<{
    resolve: (v: RespValue) => void;
    reject: (err: Error) => void;
  }> = [];
  private connectPromise: Promise<void> | null = null;
  private closed = false;

  constructor(options: RedisRateLimitStoreOptions) {
    this.target = parseRedisUrl(options.redisUrl);
    this.keyPrefix = options.keyPrefix || 'sal:rl:';
    this.timeoutMs = options.timeoutMs ?? 2500;
    const nodeEnv = options.nodeEnv ?? process.env.NODE_ENV ?? 'development';
    this.tlsRejectUnauthorized = options.tlsRejectUnauthorized ?? true;
    if (nodeEnv === 'production' && this.target.useTls && !this.tlsRejectUnauthorized) {
      throw new Error('REDIS_TLS_REJECT_UNAUTHORIZED cannot be false in production');
    }
  }

  private failAllPending(err: Error): void {
    const queued = this.pendingQueue.splice(0, this.pendingQueue.length);
    for (const item of queued) {
      item.reject(err);
    }
  }

  private resetSocket(err?: Error): void {
    if (this.socket) {
      this.socket.removeAllListeners();
      this.socket.destroy();
      this.socket = null;
    }
    this.buffer = Buffer.alloc(0);
    this.connectPromise = null;
    if (err) {
      this.failAllPending(err);
    }
  }

  private async ensureConnected(): Promise<void> {
    if (this.closed) throw new Error('REDIS_STORE_CLOSED');
    if (this.socket && !this.socket.destroyed) return;
    if (this.connectPromise) return this.connectPromise;

    this.connectPromise = new Promise<void>((resolve, reject) => {
      const sock = this.target.useTls
        ? tls.connect({
            host: this.target.host,
            port: this.target.port,
            servername: this.target.host,
            rejectUnauthorized: this.tlsRejectUnauthorized,
          })
        : net.createConnection({ host: this.target.host, port: this.target.port });

      let settled = false;
      const onConnectError = (err: Error) => {
        if (!settled) {
          settled = true;
          this.resetSocket(err);
          reject(err);
        }
      };

      sock.setTimeout(this.timeoutMs);
      sock.once('error', onConnectError);
      sock.once('timeout', () => onConnectError(new Error('REDIS_CONNECT_TIMEOUT')));

      sock.once(this.target.useTls ? 'secureConnect' : 'connect', async () => {
        this.socket = sock;
        sock.removeListener('error', onConnectError);
        sock.on('data', (chunk: Buffer) => {
          this.buffer = Buffer.concat([this.buffer, chunk]);
          try {
            while (this.pendingQueue.length > 0) {
              const parsed = parseResp(this.buffer, 0);
              if (!parsed) break;
              this.buffer = this.buffer.subarray(parsed.nextOffset);
              const waiter = this.pendingQueue.shift()!;
              if (parsed.value instanceof RespErrorValue) {
                waiter.reject(new Error(`REDIS_ERROR: ${parsed.value.message}`));
              } else {
                waiter.resolve(parsed.value);
              }
            }
          } catch (err) {
            this.resetSocket(err instanceof Error ? err : new Error(String(err)));
          }
        });
        sock.on('error', (err) => this.resetSocket(err));
        sock.on('close', () => this.resetSocket(new Error('REDIS_CONNECTION_CLOSED')));
        sock.on('timeout', () => {
          if (this.pendingQueue.length > 0) {
            this.resetSocket(new Error('REDIS_COMMAND_TIMEOUT'));
          }
        });

        try {
          if (this.target.password) {
            const authArgs = this.target.username
              ? ['AUTH', this.target.username, this.target.password]
              : ['AUTH', this.target.password];
            await this.sendCommand(authArgs);
          }
          if (this.target.dbIndex > 0) {
            await this.sendCommand(['SELECT', String(this.target.dbIndex)]);
          }
          settled = true;
          resolve();
        } catch (err) {
          settled = true;
          this.resetSocket(err instanceof Error ? err : new Error(String(err)));
          reject(err);
        }
      });
    });

    return this.connectPromise;
  }

  private sendCommand(args: string[]): Promise<RespValue> {
    if (!this.socket || this.socket.destroyed) {
      return Promise.reject(new Error('REDIS_NOT_CONNECTED'));
    }
    return new Promise<RespValue>((resolve, reject) => {
      const timer = setTimeout(() => {
        const idx = this.pendingQueue.findIndex((p) => p.resolve === wrappedResolve);
        if (idx !== -1) this.pendingQueue.splice(idx, 1);
        const timeoutErr = new Error('REDIS_COMMAND_TIMEOUT');
        // Destroy & rebuild the socket so any delayed reply cannot desync subsequent commands.
        this.resetSocket(timeoutErr);
        reject(timeoutErr);
      }, this.timeoutMs);

      const wrappedResolve = (value: RespValue) => {
        clearTimeout(timer);
        resolve(value);
      };
      const wrappedReject = (err: Error) => {
        clearTimeout(timer);
        reject(err);
      };

      this.pendingQueue.push({ resolve: wrappedResolve, reject: wrappedReject });
      this.socket!.write(encodeCommand(args), 'utf8', (err) => {
        if (err) {
          const idx = this.pendingQueue.findIndex((p) => p.resolve === wrappedResolve);
          if (idx !== -1) this.pendingQueue.splice(idx, 1);
          wrappedReject(err);
        }
      });
    });
  }

  async increment(key: string, windowMs: number, nowMs = Date.now()): Promise<RateLimitHitResult> {
    await this.ensureConnected();
    const namespacedKey = `${this.keyPrefix}${key}`;
    const result = await this.sendCommand([
      'EVAL',
      RATE_LIMIT_LUA,
      '1',
      namespacedKey,
      String(Math.max(1000, Math.floor(windowMs))),
    ]);
    if (!Array.isArray(result) || result.length < 2) {
      throw new Error('REDIS_UNEXPECTED_RATE_LIMIT_RESPONSE');
    }
    const count = Number(result[0]);
    const ttlMs = Number(result[1]);
    return {
      count: Number.isFinite(count) && count > 0 ? count : 1,
      resetAt: nowMs + (Number.isFinite(ttlMs) && ttlMs > 0 ? ttlMs : windowMs),
    };
  }

  async close(): Promise<void> {
    this.closed = true;
    this.resetSocket(new Error('REDIS_STORE_CLOSED'));
  }
}
