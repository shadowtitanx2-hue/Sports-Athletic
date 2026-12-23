import { initializeApp, getApps, applicationDefault, App } from 'firebase-admin/app';
import { getAuth, Auth } from 'firebase-admin/auth';
import { getMessaging, Messaging } from 'firebase-admin/messaging';

export interface VerifiedIdentity {
  uid: string;
  email: string;
  emailVerified: boolean;
  displayName: string;
  tokenIssuedAtSec: number;
  expiresAtSec: number;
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

export class FirebaseAdminTokenVerifier implements TokenVerifier {
  private readonly auth: Auth;

  constructor(app?: App) {
    const firebaseApp =
      app ||
      (getApps().length > 0
        ? getApps()[0]!
        : initializeApp({
            credential: applicationDefault(),
            projectId: process.env.FIREBASE_PROJECT_ID || 'gen-lang-client-0793346512',
          }));
    this.auth = getAuth(firebaseApp);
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
}

export class FirebaseAdminPushDispatcher implements PushDispatcher {
  private readonly messaging: Messaging;

  constructor(app?: App) {
    const firebaseApp =
      app ||
      (getApps().length > 0
        ? getApps()[0]!
        : initializeApp({
            credential: applicationDefault(),
            projectId: process.env.FIREBASE_PROJECT_ID || 'gen-lang-client-0793346512',
          }));
    this.messaging = getMessaging(firebaseApp);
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
