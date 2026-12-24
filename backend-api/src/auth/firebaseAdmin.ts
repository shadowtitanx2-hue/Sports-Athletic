import fs from 'node:fs';
import {
  initializeApp,
  getApps,
  applicationDefault,
  cert,
  type App,
  type ServiceAccount,
} from 'firebase-admin/app';
import { getAuth, Auth } from 'firebase-admin/auth';
import { getAppCheck, AppCheck } from 'firebase-admin/app-check';
import { getMessaging, Messaging } from 'firebase-admin/messaging';
import { EXPECTED_FIREBASE_PROJECT_ID } from '../config.js';

export type FirebaseAdminConfigErrorCode =
  | 'FIREBASE_SERVICE_ACCOUNT_MISSING'
  | 'FIREBASE_CREDENTIALS_CONFLICT'
  | 'FIREBASE_CREDENTIALS_FILE_NOT_FOUND'
  | 'FIREBASE_SERVICE_ACCOUNT_INVALID_BASE64'
  | 'FIREBASE_SERVICE_ACCOUNT_INVALID_JSON'
  | 'FIREBASE_SERVICE_ACCOUNT_INVALID_TYPE'
  | 'FIREBASE_SERVICE_ACCOUNT_MISSING_FIELDS'
  | 'FIREBASE_SERVICE_ACCOUNT_INVALID_CLIENT_EMAIL'
  | 'FIREBASE_SERVICE_ACCOUNT_INVALID_PRIVATE_KEY'
  | 'FIREBASE_PROJECT_ID_MISMATCH';

export class FirebaseAdminConfigError extends Error {
  readonly code: FirebaseAdminConfigErrorCode;

  constructor(code: FirebaseAdminConfigErrorCode, message: string) {
    super(`${code}: ${message}`);
    this.name = 'FirebaseAdminConfigError';
    this.code = code;
  }
}

export function isFirebaseAdminConfigError(err: unknown): err is FirebaseAdminConfigError {
  return err instanceof FirebaseAdminConfigError;
}

export type FirebaseCredentialSource =
  | 'service_account_json'
  | 'service_account_base64'
  | 'google_application_credentials_file'
  | 'application_default';

export interface ParseServiceAccountOptions {
  expectedProjectId?: string;
}

export interface ResolveFirebaseAdminConfigOptions {
  expectedProjectId?: string;
  requireExplicitInProduction?: boolean;
}

export interface ResolvedFirebaseAdminConfig {
  source: FirebaseCredentialSource;
  projectId: string;
  serviceAccount: ServiceAccount | null;
  credentialsFilePath: string | null;
}

export interface VerifiedIdentity {
  uid: string;
  email: string;
  emailVerified: boolean;
  displayName: string;
  tokenIssuedAtSec: number;
  expiresAtSec: number;
}

export interface AuthUserRecord {
  uid: string;
  email: string;
  emailVerified: boolean;
  disabled: boolean;
  displayName: string;
}

export interface VerifiedAppCheck {
  appId: string;
  alreadyConsumed?: boolean;
}

export interface AppCheckVerifier {
  verifyToken(appCheckToken: string): Promise<VerifiedAppCheck>;
}

export interface UserLookupService {
  getUserByUid(uid: string): Promise<AuthUserRecord | null>;
}

export interface TokenVerifier {
  verifyIdToken(idToken: string): Promise<VerifiedIdentity>;
}

export interface PushDispatcher {
  sendToTokens(input: {
    tokens: string[];
    title: string;
    body: string;
    data?: Record<string, string>;
  }): Promise<{ successCount: number; failureCount: number }>;
}

const STANDARD_BASE64_REGEX = /^[A-Za-z0-9+/]+={0,2}$/;
const SERVICE_ACCOUNT_EMAIL_REGEX = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const PEM_PRIVATE_KEY_REGEX =
  /^-----BEGIN (RSA )?PRIVATE KEY-----\n([\s\S]+?)\n-----END (RSA )?PRIVATE KEY-----$/;

function stripUtf8Bom(value: string): string {
  return value.startsWith('\uFEFF') ? value.slice(1) : value;
}

function normalizePrivateKey(raw: string): string {
  return raw
    .replace(/\\+r\\+n/g, '\n')
    .replace(/\\+n/g, '\n')
    .replace(/\r\n/g, '\n')
    .replace(/\r/g, '\n')
    .trim();
}

function validatePrivateKeyPem(privateKey: string, sourceVar: string): void {
  const match = PEM_PRIVATE_KEY_REGEX.exec(privateKey);
  if (!match) {
    throw new FirebaseAdminConfigError(
      'FIREBASE_SERVICE_ACCOUNT_INVALID_PRIVATE_KEY',
      `El campo private_key en ${sourceVar} no tiene formato PEM válido (verifica encabezados BEGIN/END y saltos de línea \\n).`
    );
  }
  const beginType = match[1] || '';
  const body = (match[2] || '').trim();
  const endMarker = `-----END ${beginType}PRIVATE KEY-----`;
  if (!privateKey.endsWith(endMarker) || body.length === 0) {
    throw new FirebaseAdminConfigError(
      'FIREBASE_SERVICE_ACCOUNT_INVALID_PRIVATE_KEY',
      `El campo private_key en ${sourceVar} está incompleto o tiene encabezados PEM incompatibles.`
    );
  }
}

function decodeBase64ServiceAccount(rawBase64: string): string {
  const compact = rawBase64.replace(/\s+/g, '');
  if (!compact || compact.length % 4 !== 0 || !STANDARD_BASE64_REGEX.test(compact)) {
    throw new FirebaseAdminConfigError(
      'FIREBASE_SERVICE_ACCOUNT_INVALID_BASE64',
      'FIREBASE_SERVICE_ACCOUNT_BASE64 no contiene una cadena Base64 válida.'
    );
  }
  const decodedBuffer = Buffer.from(compact, 'base64');
  if (decodedBuffer.length === 0 || decodedBuffer.toString('base64') !== compact) {
    throw new FirebaseAdminConfigError(
      'FIREBASE_SERVICE_ACCOUNT_INVALID_BASE64',
      'FIREBASE_SERVICE_ACCOUNT_BASE64 contiene relleno o caracteres Base64 corruptos.'
    );
  }
  const decoded = stripUtf8Bom(decodedBuffer.toString('utf8')).trim();
  if (!decoded || decoded.includes('\uFFFD')) {
    throw new FirebaseAdminConfigError(
      'FIREBASE_SERVICE_ACCOUNT_INVALID_BASE64',
      'FIREBASE_SERVICE_ACCOUNT_BASE64 no se decodificó a texto UTF-8 válido.'
    );
  }
  return decoded;
}

function parseServiceAccountJsonString(
  rawDecodedJson: string,
  sourceVar: string,
  expectedProjectId: string
): ServiceAccount {
  const cleaned = stripUtf8Bom(rawDecodedJson).trim();
  let parsed: unknown;
  try {
    parsed = JSON.parse(cleaned);
  } catch {
    throw new FirebaseAdminConfigError(
      'FIREBASE_SERVICE_ACCOUNT_INVALID_JSON',
      `El JSON de ${sourceVar} no es válido.`
    );
  }

  if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed)) {
    throw new FirebaseAdminConfigError(
      'FIREBASE_SERVICE_ACCOUNT_INVALID_JSON',
      `Se esperaba un objeto JSON en ${sourceVar}.`
    );
  }

  const record = parsed as Record<string, unknown>;
  if (record.type !== undefined) {
    const accountType = typeof record.type === 'string' ? record.type.trim() : '';
    if (accountType !== 'service_account') {
      throw new FirebaseAdminConfigError(
        'FIREBASE_SERVICE_ACCOUNT_INVALID_TYPE',
        `El campo type en ${sourceVar} debe ser "service_account" (no subas google-services.json ni credenciales OAuth).`
      );
    }
  }

  const projectId =
    typeof record.project_id === 'string'
      ? record.project_id.trim()
      : typeof record.projectId === 'string'
        ? record.projectId.trim()
        : '';
  const clientEmail =
    typeof record.client_email === 'string'
      ? record.client_email.trim()
      : typeof record.clientEmail === 'string'
        ? record.clientEmail.trim()
        : '';
  const privateKeyRaw =
    typeof record.private_key === 'string'
      ? record.private_key
      : typeof record.privateKey === 'string'
        ? record.privateKey
        : '';
  const privateKey = normalizePrivateKey(privateKeyRaw);

  const missingFields: string[] = [];
  if (!projectId) missingFields.push('project_id');
  if (!clientEmail) missingFields.push('client_email');
  if (!privateKey) missingFields.push('private_key');
  if (missingFields.length > 0) {
    throw new FirebaseAdminConfigError(
      'FIREBASE_SERVICE_ACCOUNT_MISSING_FIELDS',
      `Faltan campos obligatorios en ${sourceVar}: ${missingFields.join(', ')}.`
    );
  }

  if (!SERVICE_ACCOUNT_EMAIL_REGEX.test(clientEmail)) {
    throw new FirebaseAdminConfigError(
      'FIREBASE_SERVICE_ACCOUNT_INVALID_CLIENT_EMAIL',
      `El campo client_email en ${sourceVar} no tiene formato de correo válido.`
    );
  }

  validatePrivateKeyPem(privateKey, sourceVar);

  if (expectedProjectId && projectId !== expectedProjectId) {
    throw new FirebaseAdminConfigError(
      'FIREBASE_PROJECT_ID_MISMATCH',
      `El project_id de ${sourceVar} ("${projectId}") no coincide con el proyecto Firebase esperado ("${expectedProjectId}").`
    );
  }

  return { projectId, clientEmail, privateKey };
}

export function parseFirebaseServiceAccountFromEnv(
  env: NodeJS.ProcessEnv = process.env,
  options: ParseServiceAccountOptions = {}
): ServiceAccount | null {
  const rawJson = env.FIREBASE_SERVICE_ACCOUNT_JSON?.trim() || '';
  const rawBase64 = env.FIREBASE_SERVICE_ACCOUNT_BASE64?.trim() || '';
  if (!rawJson && !rawBase64) return null;

  if (rawJson && rawBase64) {
    throw new FirebaseAdminConfigError(
      'FIREBASE_CREDENTIALS_CONFLICT',
      'Define solo una variable: FIREBASE_SERVICE_ACCOUNT_JSON o FIREBASE_SERVICE_ACCOUNT_BASE64, no ambas al mismo tiempo.'
    );
  }

  const expectedProjectId =
    options.expectedProjectId?.trim() || env.FIREBASE_PROJECT_ID?.trim() || '';

  if (rawJson) {
    return parseServiceAccountJsonString(rawJson, 'FIREBASE_SERVICE_ACCOUNT_JSON', expectedProjectId);
  }

  const decoded = decodeBase64ServiceAccount(rawBase64);
  return parseServiceAccountJsonString(decoded, 'FIREBASE_SERVICE_ACCOUNT_BASE64', expectedProjectId);
}

export function resolveFirebaseAdminConfig(
  env: NodeJS.ProcessEnv = process.env,
  options: ResolveFirebaseAdminConfigOptions = {}
): ResolvedFirebaseAdminConfig {
  const nodeEnv = env.NODE_ENV?.trim() || 'development';
  const isProduction = nodeEnv === 'production';
  const requireExplicitInProduction = options.requireExplicitInProduction ?? true;
  const configuredEnvProjectId = env.FIREBASE_PROJECT_ID?.trim() || '';
  const expectedProjectId =
    options.expectedProjectId?.trim() || configuredEnvProjectId || EXPECTED_FIREBASE_PROJECT_ID;

  if (isProduction && !options.expectedProjectId && configuredEnvProjectId && configuredEnvProjectId !== EXPECTED_FIREBASE_PROJECT_ID) {
    throw new FirebaseAdminConfigError(
      'FIREBASE_PROJECT_ID_MISMATCH',
      `FIREBASE_PROJECT_ID ("${configuredEnvProjectId}") no coincide con el proyecto Firebase esperado ("${EXPECTED_FIREBASE_PROJECT_ID}").`
    );
  }

  const rawJson = env.FIREBASE_SERVICE_ACCOUNT_JSON?.trim() || '';
  const rawBase64 = env.FIREBASE_SERVICE_ACCOUNT_BASE64?.trim() || '';
  const serviceAccount = parseFirebaseServiceAccountFromEnv(env, { expectedProjectId });
  if (serviceAccount) {
    return {
      source: rawJson ? 'service_account_json' : 'service_account_base64',
      projectId: serviceAccount.projectId || expectedProjectId,
      serviceAccount,
      credentialsFilePath: null,
    };
  }

  const credentialsFilePath = env.GOOGLE_APPLICATION_CREDENTIALS?.trim() || '';
  if (credentialsFilePath) {
    let stat: fs.Stats;
    try {
      stat = fs.statSync(credentialsFilePath);
    } catch {
      throw new FirebaseAdminConfigError(
        'FIREBASE_CREDENTIALS_FILE_NOT_FOUND',
        'GOOGLE_APPLICATION_CREDENTIALS apunta a un archivo inexistente o inaccesible.'
      );
    }
    if (!stat.isFile()) {
      throw new FirebaseAdminConfigError(
        'FIREBASE_CREDENTIALS_FILE_NOT_FOUND',
        'GOOGLE_APPLICATION_CREDENTIALS no apunta a un archivo regular.'
      );
    }
    let fileContents: string;
    try {
      fileContents = fs.readFileSync(credentialsFilePath, 'utf8');
    } catch {
      throw new FirebaseAdminConfigError(
        'FIREBASE_CREDENTIALS_FILE_NOT_FOUND',
        'No se pudo leer el archivo indicado en GOOGLE_APPLICATION_CREDENTIALS.'
      );
    }
    const parsedFile = parseServiceAccountJsonString(
      fileContents,
      'GOOGLE_APPLICATION_CREDENTIALS',
      expectedProjectId
    );
    return {
      source: 'google_application_credentials_file',
      projectId: parsedFile.projectId || expectedProjectId,
      serviceAccount: parsedFile,
      credentialsFilePath,
    };
  }

  if (isProduction && requireExplicitInProduction) {
    throw new FirebaseAdminConfigError(
      'FIREBASE_SERVICE_ACCOUNT_MISSING',
      'Faltan credenciales de Firebase Admin en producción. Configura FIREBASE_SERVICE_ACCOUNT_JSON o FIREBASE_SERVICE_ACCOUNT_BASE64 (no se permite fallback implícito a metadata GCP).'
    );
  }

  return {
    source: 'application_default',
    projectId: expectedProjectId,
    serviceAccount: null,
    credentialsFilePath: null,
  };
}

let cachedFirebaseApp: App | null = null;

export function resetFirebaseAdminCacheForTests(): void {
  cachedFirebaseApp = null;
}

export function getOrInitFirebaseApp(
  env: NodeJS.ProcessEnv = process.env,
  options: ResolveFirebaseAdminConfigOptions = {}
): App {
  const existingApps = getApps();
  const expectedProjectId =
    options.expectedProjectId?.trim() ||
    env.FIREBASE_PROJECT_ID?.trim() ||
    EXPECTED_FIREBASE_PROJECT_ID;

  if (cachedFirebaseApp && existingApps.includes(cachedFirebaseApp)) {
    const existingProjectId = cachedFirebaseApp.options.projectId?.trim() || '';
    if (!existingProjectId || existingProjectId !== expectedProjectId) {
      throw new FirebaseAdminConfigError(
        'FIREBASE_PROJECT_ID_MISMATCH',
        `La instancia existente de Firebase Admin usa "${existingProjectId || 'sin projectId'}" y no coincide con "${expectedProjectId}".`
      );
    }
    return cachedFirebaseApp;
  }

  if (existingApps.length > 0) {
    const existing = existingApps[0]!;
    const existingProjectId = existing.options.projectId?.trim() || '';
    if (!existingProjectId || existingProjectId !== expectedProjectId) {
      throw new FirebaseAdminConfigError(
        'FIREBASE_PROJECT_ID_MISMATCH',
        `La instancia existente de Firebase Admin usa "${existingProjectId || 'sin projectId'}" y no coincide con "${expectedProjectId}".`
      );
    }
    cachedFirebaseApp = existing;
    return existing;
  }

  const resolved = resolveFirebaseAdminConfig(env, options);
  if (resolved.serviceAccount) {
    let credential;
    try {
      credential = cert(resolved.serviceAccount);
    } catch {
      throw new FirebaseAdminConfigError(
        'FIREBASE_SERVICE_ACCOUNT_INVALID_PRIVATE_KEY',
        'No se pudo construir la credencial de Firebase Admin; verifica private_key, client_email y project_id.'
      );
    }
    cachedFirebaseApp = initializeApp({
      credential,
      projectId: resolved.projectId,
    });
    return cachedFirebaseApp;
  }

  cachedFirebaseApp = initializeApp({
    credential: applicationDefault(),
    projectId: resolved.projectId,
  });
  return cachedFirebaseApp;
}

function resolveFirebaseApp(app?: App): App {
  if (app) return app;
  return getOrInitFirebaseApp(process.env);
}

export class FirebaseAdminTokenVerifier implements TokenVerifier, UserLookupService {
  private readonly auth: Auth;

  constructor(app?: App) {
    this.auth = getAuth(resolveFirebaseApp(app));
  }

  async verifyIdToken(idToken: string): Promise<VerifiedIdentity> {
    const decoded = await this.auth.verifyIdToken(idToken, true);
    if (!decoded.uid) {
      throw new Error('TOKEN_MISSING_UID');
    }
    return {
      uid: decoded.uid,
      email: (decoded.email || '').trim().toLowerCase(),
      emailVerified: Boolean(decoded.email_verified),
      displayName: typeof decoded.name === 'string' ? decoded.name : '',
      tokenIssuedAtSec: Number(decoded.iat || 0),
      expiresAtSec: Number(decoded.exp || 0),
    };
  }

  async getUserByUid(uid: string): Promise<AuthUserRecord | null> {
    try {
      const record = await this.auth.getUser(uid);
      return {
        uid: record.uid,
        email: (record.email || '').trim().toLowerCase(),
        emailVerified: Boolean(record.emailVerified),
        disabled: Boolean(record.disabled),
        displayName: record.displayName || '',
      };
    } catch (err) {
      const code =
        typeof err === 'object' && err !== null && 'code' in err
          ? String((err as { code: unknown }).code)
          : '';
      if (code === 'auth/user-not-found') {
        return null;
      }
      throw err;
    }
  }
}

export class FirebaseAdminAppCheckVerifier implements AppCheckVerifier {
  private readonly appCheck: AppCheck;

  constructor(app?: App) {
    this.appCheck = getAppCheck(resolveFirebaseApp(app));
  }

  async verifyToken(appCheckToken: string): Promise<VerifiedAppCheck> {
    const result = await this.appCheck.verifyToken(appCheckToken, { consume: false });
    if (!result.appId) {
      throw new Error('APP_CHECK_MISSING_APP_ID');
    }
    return {
      appId: result.appId,
      alreadyConsumed: result.alreadyConsumed,
    };
  }
}

export class FirebaseAdminPushDispatcher implements PushDispatcher {
  private readonly messaging: Messaging;

  constructor(app?: App) {
    this.messaging = getMessaging(resolveFirebaseApp(app));
  }

  async sendToTokens(input: {
    tokens: string[];
    title: string;
    body: string;
    data?: Record<string, string>;
  }): Promise<{ successCount: number; failureCount: number }> {
    if (input.tokens.length === 0) return { successCount: 0, failureCount: 0 };
    const resp = await this.messaging.sendEachForMulticast({
      tokens: input.tokens,
      notification: { title: input.title, body: input.body },
      data: input.data,
    });
    return { successCount: resp.successCount, failureCount: resp.failureCount };
  }
}
