/**
 * The shared client for the Java API. It adds the access token to each request,
 * and when the API answers 401 it refreshes the token and retries once.
 */

import axios, { AxiosError, type AxiosInstance, type InternalAxiosRequestConfig } from 'axios';
import type { ApiError, AuthResponse, RefreshTokenRequest } from '@/types/auth';
import {
  clearTokens,
  getAccessToken,
  getRefreshToken,
  saveTokens,
} from '@/services/tokenStorage';

// An empty base URL keeps requests on this site, where Vite proxies /api to the API.
export const apiClient: AxiosInstance = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '',
  headers: {
    'Content-Type': 'application/json',
  },
});

// The refresh in progress, if any. Requests that fail together share it, so the
// refresh token is used only once.
let refreshPromise: Promise<string | null> | null = null;

function attachAccessToken(config: InternalAxiosRequestConfig): InternalAxiosRequestConfig {
  const accessToken = getAccessToken();
  if (accessToken) {
    config.headers.Authorization = `Bearer ${accessToken}`;
  }
  return config;
}

/** Clears the tokens and tells useAuth, which then shows the user as signed out. */
function expireSession(): void {
  clearTokens();
  window.dispatchEvent(new Event('cg-auth-expired'));
}

/** Reads the expiry time from the token in milliseconds, or null if it is unreadable. */
function accessTokenExpiresAt(token: string): number | null {
  try {
    const payload = token.split('.')[1];
    if (!payload) {
      return null;
    }
    // JWTs use URL-safe base64 without padding. atob needs the standard form.
    const normalized = payload.replace(/-/g, '+').replace(/_/g, '/');
    const padded = normalized + '='.repeat((4 - (normalized.length % 4)) % 4);
    const json = JSON.parse(atob(padded)) as { exp?: number };
    return typeof json.exp === 'number' ? json.exp * 1000 : null;
  } catch {
    return null;
  }
}

/** True when the token is missing, unreadable, or within 30 seconds of expiring. */
function accessTokenNeedsRefresh(token: string | null): boolean {
  if (!token) {
    return true;
  }
  const expiresAt = accessTokenExpiresAt(token);
  if (expiresAt === null) {
    return true;
  }
  return expiresAt <= Date.now() + 30_000;
}

/** Exchanges the refresh token for new tokens, or ends the session if that fails. */
async function refreshAccessToken(): Promise<string | null> {
  const refreshToken = getRefreshToken();
  if (!refreshToken) {
    expireSession();
    return null;
  }

  try {
    // Plain axios, so a 401 here does not start another refresh.
    const response = await axios.post<AuthResponse>(
      `${apiClient.defaults.baseURL}/api/v1/auth/refresh`,
      { refreshToken } satisfies RefreshTokenRequest,
      { headers: { 'Content-Type': 'application/json' } },
    );
    saveTokens(response.data.accessToken, response.data.refreshToken);
    return response.data.accessToken;
  } catch {
    expireSession();
    return null;
  }
}

/** Refreshes the token now, joining a refresh that is already running. */
export async function refreshAccessTokenNow(): Promise<string | null> {
  refreshPromise ??= refreshAccessToken().finally(() => {
    refreshPromise = null;
  });
  return refreshPromise;
}

/** Returns a token that is still valid, refreshing it first if needed. */
export async function ensureAccessToken(): Promise<string | null> {
  const current = getAccessToken();
  if (!accessTokenNeedsRefresh(current)) {
    return current;
  }
  return refreshAccessTokenNow();
}

apiClient.interceptors.request.use(attachAccessToken);

apiClient.interceptors.response.use(
  (response) => response,
  async (error: AxiosError) => {
    const originalRequest = error.config as InternalAxiosRequestConfig & { _retry?: boolean };
    const url = originalRequest?.url ?? '';

    // Only a first 401 is retried. On the sign-in routes, a 401 means the details
    // were wrong, so refreshing would not help.
    if (
      error.response?.status !== 401
      || !originalRequest
      || originalRequest._retry
      || url.includes('/api/v1/auth/refresh')
      || url.includes('/api/v1/auth/login')
      || url.includes('/api/v1/auth/register')
    ) {
      return Promise.reject(error);
    }

    originalRequest._retry = true;
    const newAccessToken = await refreshAccessTokenNow();
    if (!newAccessToken) {
      return Promise.reject(error);
    }

    originalRequest.headers.Authorization = `Bearer ${newAccessToken}`;
    return apiClient(originalRequest);
  },
);

/** Turns any error into a message for the user, preferring the API's own text. */
export function getErrorMessage(error: unknown): string {
  if (axios.isAxiosError(error)) {
    const axiosError = error as AxiosError<ApiError>;
    const status = axiosError.response?.status;
    const apiMessage = axiosError.response?.data?.message;

    if (apiMessage) {
      return apiMessage;
    }

    if (status === 502 || status === 503 || status === 504) {
      return 'Service temporarily unavailable. Please try again.';
    }

    if (!axiosError.response) {
      return 'Unable to reach the server. Check that the API is running on port 8095.';
    }

    return 'Something went wrong. Please try again.';
  }

  if (error instanceof Error) {
    return error.message;
  }

  return 'Something went wrong. Please try again.';
}
