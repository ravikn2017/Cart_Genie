import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from 'react';
import type { LoginRequest, RegisterRequest, User } from '@/types/auth';
import { fetchCurrentUser, loginUser, logoutUser, registerUser } from '@/services/authApi';
import { getErrorMessage } from '@/services/httpClient';
import {
  clearActivity,
  isIdleExpired,
  lastActivityAt,
  markActivity,
  startIdleWatch,
} from '@/services/idleTimeout';
import { clearTokens, hasStoredTokens } from '@/services/tokenStorage';

interface AuthContextValue {
  user: User | null;
  isLoading: boolean;
  isAuthenticated: boolean;
  login: (payload: LoginRequest) => Promise<void>;
  register: (payload: RegisterRequest) => Promise<void>;
  logout: () => Promise<void>;
}

const AuthContext = createContext<AuthContextValue | undefined>(undefined);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null);
  const [isLoading, setIsLoading] = useState(true);

  useEffect(() => {
    let isMounted = true;

    async function loadSession() {
      if (!hasStoredTokens()) {
        clearActivity();
        if (isMounted) {
          setIsLoading(false);
        }
        return;
      }

      if (isIdleExpired()) {
        try {
          await logoutUser();
        } finally {
          clearActivity();
          if (isMounted) {
            setUser(null);
            setIsLoading(false);
          }
        }
        return;
      }

      try {
        const currentUser = await fetchCurrentUser();
        if (isMounted) {
          if (lastActivityAt() === null) {
            markActivity();
          }
          setUser(currentUser);
        }
      } catch {
        clearTokens();
        clearActivity();
        if (isMounted) {
          setUser(null);
        }
      } finally {
        if (isMounted) {
          setIsLoading(false);
        }
      }
    }

    void loadSession();

    return () => {
      isMounted = false;
    };
  }, []);

  useEffect(() => {
    const onExpired = () => {
      clearActivity();
      setUser(null);
    };
    window.addEventListener('cg-auth-expired', onExpired);
    return () => window.removeEventListener('cg-auth-expired', onExpired);
  }, []);

  const login = useCallback(async (payload: LoginRequest) => {
    const authResponse = await loginUser(payload);
    markActivity();
    setUser(authResponse.user);
  }, []);

  const register = useCallback(async (payload: RegisterRequest) => {
    const authResponse = await registerUser(payload);
    markActivity();
    setUser(authResponse.user);
  }, []);

  const logout = useCallback(async () => {
    try {
      await logoutUser();
    } finally {
      clearActivity();
      setUser(null);
    }
  }, []);

  const value = useMemo(
    () => ({
      user,
      isLoading,
      isAuthenticated: user !== null,
      login,
      register,
      logout,
    }),
    [user, isLoading, login, register, logout],
  );

  useEffect(() => {
    if (!user) {
      return;
    }
    return startIdleWatch(() => {
      void logout();
    });
  }, [user, logout]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error('useAuth must be used within an AuthProvider');
  }
  return context;
}

export { getErrorMessage };
