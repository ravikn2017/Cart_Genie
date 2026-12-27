import { apiClient } from '@/services/httpClient';
import type { AuthResponse, LoginRequest, RefreshTokenRequest, RegisterRequest, User } from '@/types/auth';
import { clearTokens, getRefreshToken, saveTokens } from '@/services/tokenStorage';

export async function registerUser(payload: RegisterRequest): Promise<AuthResponse> {
  const response = await apiClient.post<AuthResponse>('/api/v1/auth/register', payload);
  saveTokens(response.data.accessToken, response.data.refreshToken);
  return response.data;
}

export async function loginUser(payload: LoginRequest): Promise<AuthResponse> {
  const response = await apiClient.post<AuthResponse>('/api/v1/auth/login', payload);
  saveTokens(response.data.accessToken, response.data.refreshToken);
  return response.data;
}

export async function logoutUser(): Promise<void> {
  const refreshToken = getRefreshToken();
  try {
    if (refreshToken) {
      await apiClient.post('/api/v1/auth/logout', { refreshToken } satisfies RefreshTokenRequest);
    }
  } finally {
    clearTokens();
  }
}

export async function fetchCurrentUser(): Promise<User> {
  const response = await apiClient.get<User>('/api/v1/auth/me');
  return response.data;
}
