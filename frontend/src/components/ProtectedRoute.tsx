import { Navigate, Outlet, useLocation } from 'react-router-dom';
import { useAuth } from '@/hooks/useAuth';
import styles from './sessionGate.module.css';

/**
 * Wraps pages that need a signed-in user. Guests go to sign in, and the page they
 * wanted is remembered so they return to it.
 */
export default function ProtectedRoute() {
  const { isLoading, isAuthenticated } = useAuth();
  const location = useLocation();

  // Wait for the session check, or a page reload would send users to sign in.
  if (isLoading) {
    return (
      <main className={styles.gate}>
        <p>Checking your session…</p>
      </main>
    );
  }

  if (!isAuthenticated) {
    return <Navigate to="/login" replace state={{ from: location.pathname }} />;
  }

  return <Outlet />;
}
