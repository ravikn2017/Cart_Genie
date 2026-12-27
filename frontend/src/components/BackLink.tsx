import ArrowBackIcon from '@mui/icons-material/ArrowBack';
import { Link, useLocation } from 'react-router-dom';
import styles from './backLink.module.css';

function backTarget(pathname: string): string | null {
  if (pathname === '/') {
    return null;
  }
  if (pathname === '/login' || pathname === '/register' || pathname === '/catalog') {
    return '/';
  }
  if (pathname.startsWith('/catalog/')) {
    return '/catalog';
  }
  if (pathname === '/checkout') {
    return '/cart';
  }
  if (pathname.startsWith('/orders/')) {
    return '/orders';
  }
  if (
    pathname === '/cart'
    || pathname === '/orders'
    || pathname === '/inventory'
    || pathname === '/refunds'
    || pathname === '/admin'
  ) {
    return '/catalog';
  }
  return '/';
}

export default function BackLink() {
  const { pathname } = useLocation();
  const to = backTarget(pathname);
  if (!to) {
    return null;
  }

  return (
    <Link to={to} className={styles.back}>
      <ArrowBackIcon fontSize="small" />
      Back
    </Link>
  );
}
