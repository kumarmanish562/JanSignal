import { env } from '../../lib/env';

const TOKEN_STORAGE_KEY = 'jansignal_auth_tokens';
const PKCE_VERIFIER_KEY = 'jansignal_pkce_verifier';
const PKCE_STATE_KEY = 'jansignal_pkce_state';

export interface StoredTokens {
  accessToken: string;
  expiresAt: number;
}

function base64UrlEncode(bytes: Uint8Array): string {
  let binary = '';
  bytes.forEach((b) => {
    binary += String.fromCharCode(b);
  });
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

async function sha256Base64Url(plain: string): Promise<string> {
  const data = new TextEncoder().encode(plain);
  const digest = await crypto.subtle.digest('SHA-256', data);
  return base64UrlEncode(new Uint8Array(digest));
}

export function getStoredAccessToken(): string | null {
  try {
    const raw = sessionStorage.getItem(TOKEN_STORAGE_KEY);
    if (!raw) return null;
    const parsed = JSON.parse(raw) as StoredTokens;
    if (!parsed.accessToken || Date.now() >= parsed.expiresAt) {
      sessionStorage.removeItem(TOKEN_STORAGE_KEY);
      return null;
    }
    return parsed.accessToken;
  } catch {
    return null;
  }
}

export function clearTokens(): void {
  sessionStorage.removeItem(TOKEN_STORAGE_KEY);
  sessionStorage.removeItem(PKCE_VERIFIER_KEY);
  sessionStorage.removeItem(PKCE_STATE_KEY);
}

export async function startCognitoLogin(): Promise<void> {
  const verifierBytes = new Uint8Array(32);
  crypto.getRandomValues(verifierBytes);
  const codeVerifier = base64UrlEncode(verifierBytes);
  const codeChallenge = await sha256Base64Url(codeVerifier);

  const stateBytes = new Uint8Array(16);
  crypto.getRandomValues(stateBytes);
  const state = base64UrlEncode(stateBytes);

  sessionStorage.setItem(PKCE_VERIFIER_KEY, codeVerifier);
  sessionStorage.setItem(PKCE_STATE_KEY, state);

  const params = new URLSearchParams({
    response_type: 'code',
    client_id: env.cognitoClientId,
    redirect_uri: env.cognitoRedirectUri,
    scope: 'openid email profile',
    code_challenge_method: 'S256',
    code_challenge: codeChallenge,
    state,
  });

  window.location.assign(`${env.cognitoDomain}/oauth2/authorize?${params.toString()}`);
}

export async function exchangeCognitoCallback(code: string, returnedState: string): Promise<StoredTokens> {
  const expectedState = sessionStorage.getItem(PKCE_STATE_KEY);
  const codeVerifier = sessionStorage.getItem(PKCE_VERIFIER_KEY);

  if (!expectedState || expectedState !== returnedState || !codeVerifier) {
    throw new Error('Invalid or expired OAuth PKCE state. Please sign in again.');
  }

  const body = new URLSearchParams({
    grant_type: 'authorization_code',
    client_id: env.cognitoClientId,
    code,
    redirect_uri: env.cognitoRedirectUri,
    code_verifier: codeVerifier,
  });

  const res = await fetch(`${env.cognitoDomain}/oauth2/token`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: body.toString(),
  });

  if (!res.ok) {
    throw new Error(`Cognito token exchange failed (HTTP ${res.status}).`);
  }

  const data = (await res.json()) as { access_token: string; expires_in?: number };
  const expiresInMs = (data.expires_in ?? 1800) * 1000;
  const stored: StoredTokens = {
    accessToken: data.access_token,
    expiresAt: Date.now() + expiresInMs - 10_000,
  };

  sessionStorage.setItem(TOKEN_STORAGE_KEY, JSON.stringify(stored));
  sessionStorage.removeItem(PKCE_VERIFIER_KEY);
  sessionStorage.removeItem(PKCE_STATE_KEY);
  return stored;
}

export function logoutCognito(): void {
  clearTokens();
  const params = new URLSearchParams({
    client_id: env.cognitoClientId,
    logout_uri: env.cognitoLogoutUri,
  });
  window.location.assign(`${env.cognitoDomain}/logout?${params.toString()}`);
}
