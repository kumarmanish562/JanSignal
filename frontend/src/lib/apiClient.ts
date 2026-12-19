import { env } from './env';
import { getStoredAccessToken, clearTokens } from '../features/auth/cognitoAuth';
import type { ProblemDetail } from '../types/api';

export class ApiError extends Error {
  readonly status: number;
  readonly problem?: ProblemDetail;

  constructor(message: string, status: number, problem?: ProblemDetail) {
    super(message);
    this.status = status;
    this.problem = problem;
  }
}

export async function apiFetch<T>(
  path: string,
  options: RequestInit & { requireAuth?: boolean } = {},
): Promise<T> {
  const { requireAuth = true, headers, ...rest } = options;
  const mergedHeaders = new Headers(headers);

  if (requireAuth) {
    const token = getStoredAccessToken();
    if (!token) {
      throw new ApiError('Operator authentication required.', 401);
    }
    mergedHeaders.set('Authorization', `Bearer ${token}`);
  }

  const response = await fetch(`${env.apiBaseUrl}${path}`, {
    ...rest,
    headers: mergedHeaders,
  });

  if (response.status === 401 && requireAuth) {
    clearTokens();
  }

  if (!response.ok) {
    let problem: ProblemDetail | undefined;
    try {
      problem = (await response.json()) as ProblemDetail;
    } catch {
      problem = undefined;
    }
    const detail = problem?.detail ?? problem?.title ?? `Request failed (HTTP ${response.status})`;
    throw new ApiError(detail, response.status, problem);
  }

  if (response.status === 204 || response.headers.get('content-length') === '0') {
    return undefined as T;
  }

  const text = await response.text();
  if (!text) {
    return undefined as T;
  }
  return JSON.parse(text) as T;
}

export function newIdempotencyKey(prefix: string): string {
  const rand = crypto.randomUUID().replace(/-/g, '').slice(0, 16);
  return `${prefix}-${rand}`;
}
