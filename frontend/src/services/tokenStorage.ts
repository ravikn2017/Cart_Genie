/**
 * Keeps the sign-in tokens in sessionStorage, so each tab has its own session and
 * closing the tab ends it.
 */

const ACCESS_TOKEN_KEY = 'cg_access_token';
const REFRESH_TOKEN_KEY = 'cg_refresh_token';

/** Removes any copies from localStorage, which all tabs share and which outlives them. */
function clearSharedCopies(): void {
  localStorage.removeItem(ACCESS_TOKEN_KEY);
  localStorage.removeItem(REFRESH_TOKEN_KEY);
}

export function getAccessToken(): string | null {
  clearSharedCopies();
  return sessionStorage.getItem(ACCESS_TOKEN_KEY);
}

export function getRefreshToken(): string | null {
  clearSharedCopies();
  return sessionStorage.getItem(REFRESH_TOKEN_KEY);
}

export function saveTokens(accessToken: string, refreshToken: string): void {
  clearSharedCopies();
  sessionStorage.setItem(ACCESS_TOKEN_KEY, accessToken);
  sessionStorage.setItem(REFRESH_TOKEN_KEY, refreshToken);
}

export function clearTokens(): void {
  clearSharedCopies();
  sessionStorage.removeItem(ACCESS_TOKEN_KEY);
  sessionStorage.removeItem(REFRESH_TOKEN_KEY);
}

/** True when both tokens are saved. They may still have expired. */
export function hasStoredTokens(): boolean {
  return Boolean(getAccessToken() && getRefreshToken());
}
