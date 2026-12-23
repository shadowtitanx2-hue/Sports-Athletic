import { initializeApp, getApps, applicationDefault, App } from 'firebase-admin/app';
import { getAuth, Auth } from 'firebase-admin/auth';
import { getAppCheck, AppCheck } from 'firebase-admin/app-check';
import { getMessaging, Messaging } from 'firebase-admin/messaging';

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

function resolveFirebaseApp(app?: App): App {
  if (app) return app;
  if (getApps().length > 0) return getApps()[0]!;
  return initializeApp({
    credential: applicationDefault(),
    projectId: process.env.FIREBASE_PROJECT_ID || 'gen-lang-client-0793346512',
  });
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
