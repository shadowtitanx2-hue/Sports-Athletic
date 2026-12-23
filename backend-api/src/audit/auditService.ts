import crypto from 'node:crypto';
import type { DbClient } from '../db/pool.js';

export interface AuditEntryInput {
  actorUid: string;
  actorEmail?: string;
  actorRole?: string;
  action: string;
  entityType: string;
  entityId: string;
  previousSummary?: string;
  newSummary: string;
  outcome?: 'SUCCESS' | 'DENIED' | 'ERROR';
  ipAddress?: string;
  correlationId?: string;
}

const SENSITIVE_KV_REGEX =
  /\b(password|passwd|pwd|secret|token|idToken|id_token|accessCode|access_code|apiKey|api_key|hmac|krHash|kr_hash|authorization|privateKey|private_key|refreshToken|refresh_token)\s*([:=])\s*(?:"[^"]*"|'[^']*'|[^\s,;]+)/gi;

export function sanitizeAuditText(raw: string, maxLen = 480): string {
  return raw
    .replace(/[\r\n\t]+/g, ' ')
    .replace(/Bearer\s+[A-Za-z0-9._-]+/gi, 'Bearer [REDACTED]')
    .replace(/\beyJ[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]{8,}\.[A-Za-z0-9_-]*/g, '[REDACTED_JWT]')
    .replace(/\bSAL-[A-Z0-9]{3,}-[A-Z0-9]{3,}\b/gi, '[REDACTED_CODE]')
    .replace(/\bSALSA-[A-Z0-9-]{8,}\b/gi, '[REDACTED_CODE]')
    .replace(SENSITIVE_KV_REGEX, '$1$2[REDACTED]')
    .replace(/\s+/g, ' ')
    .trim()
    .slice(0, maxLen);
}

export async function recordAuditLog(db: DbClient, input: AuditEntryInput): Promise<string> {
  const id = `aud_${crypto.randomBytes(12).toString('hex')}`;
  await db.query(
    `INSERT INTO audit_logs (
       id, actor_uid, actor_email, actor_role, action, entity_type, entity_id,
       previous_summary, new_summary, outcome, ip_address, correlation_id
     ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12)`,
    [
      id,
      input.actorUid.slice(0, 128),
      (input.actorEmail || '').trim().toLowerCase().slice(0, 160),
      (input.actorRole || '').trim().slice(0, 32),
      input.action.trim().slice(0, 120),
      input.entityType.trim().slice(0, 80),
      input.entityId.trim().slice(0, 128),
      sanitizeAuditText(input.previousSummary || '', 480),
      sanitizeAuditText(input.newSummary, 480),
      input.outcome || 'SUCCESS',
      (input.ipAddress || '').slice(0, 64),
      (input.correlationId || '').slice(0, 64),
    ]
  );
  return id;
}
