/** Types for users and sign-in. They mirror the Java API's request and response classes. */

/** What a user may do. Admins can do everything store managers can. */
export type Role = 'CUSTOMER' | 'STORE_MANAGER' | 'ADMIN';

export interface User {
  id: string;
  email: string;
  name: string;
  role: Role;
}

/** Returned by register, login, and token refresh. */
export interface AuthResponse {
  accessToken: string;
  refreshToken: string;
  user: User;
}

export interface LoginRequest {
  email: string;
  password: string;
}

export interface RegisterRequest {
  email: string;
  password: string;
  name: string;
}

export interface RefreshTokenRequest {
  refreshToken: string;
}

/** The body the API sends with every error. */
export interface ApiError {
  timestamp: string;
  status: number;
  error: string;
  message: string;
  path: string;
}

/** True for store managers and admins. */
export function isStaff(role: Role | undefined): boolean {
  return role === 'STORE_MANAGER' || role === 'ADMIN';
}
