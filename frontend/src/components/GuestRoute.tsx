import { Navigate, Outlet } from 'react-router-dom';
import { useAuth } from '@/hooks/useAuth';
import styles from './sessionGate.module.css';

export default function GuestRoute() {
  const { isLoading, isAuthenticated } = useAuth();

  if (isLoading) {
    return (
      <main className={styles.gate}>
        <p>Checking your session…</p>
      </main>
    );
  }

  if (isAuthenticated) {
    return <Navigate to="/catalog" replace />;
  }

  return <Outlet />;
}
