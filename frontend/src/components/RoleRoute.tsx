import { Navigate, Outlet } from 'react-router-dom';
import { useAuth } from '@/hooks/useAuth';
import type { Role } from '@/types/auth';

/**
 * Wraps pages for certain roles and sends everyone else to the shop. This only
 * hides pages. The API checks the role again on every request.
 *
 * @param roles roles that may open the page
 */
export default function RoleRoute({ roles }: { roles: Role[] }) {
  const { user } = useAuth();

  if (!user || !roles.includes(user.role)) {
    return <Navigate to="/catalog" replace />;
  }

  return <Outlet />;
}
