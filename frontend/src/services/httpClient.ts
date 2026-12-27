import axios, { AxiosError, type AxiosInstance, type InternalAxiosRequestConfig } from 'axios';
import type { ApiError, AuthResponse, RefreshTokenRequest } from '@/types/auth';
import {
  clearTokens,
  getAccessToken,
  getRefreshToken,
  saveTokens,
} from '@/services/tokenStorage';

export const apiClient: AxiosInstance = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '',
  headers: {
    'Content-Type': 'application/json',
  },
});

let refreshPromise: Promise<string | null> | null = null;

function attachAccessToken(config: InternalAxiosRequestConfig): InternalAxiosRequestConfig {
  const accessToken = getAccessToken();
  if (accessToken) {
    config.headers.Authorization = `Bearer ${accessToken}`;
  }
  return config;
}

function expireSession(): void {
  clearTokens();
  window.dispatchEvent(new Event('cg-auth-expired'));
}

function accessTokenExpiresAt(token: string): number | null {
  try {
    const payload = token.split('.')[1];
    if (!payload) {
      return null;
    }
    const normalized = payload.replace(/-/g, '+').replace(/_/g, '/');
    const padded = normalized + '='.repeat((4 - (normalized.length % 4)) % 4);
    const json = JSON.parse(atob(padded)) as { exp?: number };
    return typeof json.exp === 'number' ? json.exp * 1000 : null;
  } catch {
    return null;
  }
}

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

async function refreshAccessToken(): Promise<string | null> {
  const refreshToken = getRefreshToken();
  if (!refreshToken) {
    expireSession();
    return null;
  }

  try {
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

export async function refreshAccessTokenNow(): Promise<string | null> {
  refreshPromise ??= refreshAccessToken().finally(() => {
    refreshPromise = null;
  });
  return refreshPromise;
}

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
