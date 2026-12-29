import { useEffect, useState } from 'react';
import MenuIcon from '@mui/icons-material/Menu';
import CloseIcon from '@mui/icons-material/Close';
import DarkModeOutlinedIcon from '@mui/icons-material/DarkModeOutlined';
import LightModeOutlinedIcon from '@mui/icons-material/LightModeOutlined';
import { Badge, Drawer, IconButton } from '@mui/material';
import { NavLink, Outlet } from 'react-router-dom';
import BackLink from '@/components/BackLink';
import { useAuth } from '@/hooks/useAuth';
import { useCart } from '@/hooks/useCart';
import { useThemeMode } from '@/hooks/useThemeMode';
import ProfileMenu from '@/components/ProfileMenu';
import { fetchMyAccount } from '@/services/accountApi';
import { isStaff } from '@/types/auth';
import { formatCents, roleLabel } from '@/utils/money';
import styles from './shopLayout.module.css';

/**
 * The frame around every shop page: header, navigation, phone menu, and footer.
 * The current page appears where Outlet is.
 */
export default function ShopLayout() {
  const { user, isAuthenticated } = useAuth();
  const { count } = useCart();
  const { mode, toggleMode } = useThemeMode();
  const [menuOpen, setMenuOpen] = useState(false);
  const [balance, setBalance] = useState<number | null>(null);

  // Load the wallet balance for the header, and reload it whenever money moves.
  useEffect(() => {
    if (!isAuthenticated) {
      setBalance(null);
      return;
    }

    let mounted = true;
    const load = () => {
      fetchMyAccount()
        .then((account) => {
          if (mounted) {
            setBalance(account.balanceCents);
          }
        })
        .catch(() => {
          if (mounted) {
            setBalance(null);
          }
        });
    };

    load();
    window.addEventListener('cg-money-moved', load);
    return () => {
      mounted = false;
      window.removeEventListener('cg-money-moved', load);
    };
  }, [isAuthenticated]);

  // The menu links depend on the role.
  const links = [
    { to: '/catalog', label: 'Shop', end: false },
    ...(isAuthenticated
      ? [
          { to: '/cart', label: 'Cart', end: false },
          { to: '/orders', label: 'Orders', end: false },
          { to: '/wallet', label: 'Wallet', end: true },
        ]
      : []),
    ...(user?.role === 'CUSTOMER'
      ? [{ to: '/assistant', label: 'Assistant', end: true }]
      : []),
    ...(user && isStaff(user.role)
      ? [
          { to: '/inventory', label: 'Inventory', end: true },
          { to: '/refunds', label: 'Refunds', end: true },
        ]
      : []),
    ...(user?.role === 'ADMIN' ? [{ to: '/admin', label: 'Admin', end: true }] : []),
  ];

  // The same links are used in the header and in the phone menu.
  const nav = (
    <nav className={styles.nav}>
      {links.map((link) => (
        <NavLink
          key={link.to}
          to={link.to}
          end={link.end}
          className={({ isActive }) => `${styles.link} ${isActive ? styles.active : ''}`}
          onClick={() => setMenuOpen(false)}
        >
          {link.label}
          {link.to === '/cart' && count > 0 ? <span className={styles.count}>{count}</span> : null}
        </NavLink>
      ))}
    </nav>
  );

  return (
    <div className={styles.shell}>
      <header className={styles.header}>
        <NavLink to="/" className={styles.brand} onClick={() => setMenuOpen(false)}>
          CartGenie
        </NavLink>
        <div className={styles.desktopNav}>{nav}</div>
        <div className={styles.actions}>
          {balance !== null ? (
            <NavLink to="/wallet" className={styles.balance}>
              {formatCents(balance)}
            </NavLink>
          ) : null}
          <IconButton aria-label={mode === 'dark' ? 'Use light theme' : 'Use dark theme'} onClick={toggleMode}>
            {mode === 'dark' ? <LightModeOutlinedIcon /> : <DarkModeOutlinedIcon />}
          </IconButton>
          {isAuthenticated ? <ProfileMenu /> : (
            <NavLink to="/login" className={styles.signIn}>
              Sign in
            </NavLink>
          )}
          <span className={styles.menuButton}>
            <IconButton aria-label="Open menu" onClick={() => setMenuOpen(true)}>
              <Badge color="secondary" badgeContent={count} invisible={count === 0}>
                <MenuIcon />
              </Badge>
            </IconButton>
          </span>
        </div>
      </header>

      {/* Phone menu. */}
      <Drawer anchor="right" open={menuOpen} onClose={() => setMenuOpen(false)}>
        <div className={styles.drawer}>
          <div className={styles.drawerTop}>
            <strong>{user ? user.name : 'Browse'}</strong>
            <IconButton aria-label="Close menu" onClick={() => setMenuOpen(false)}>
              <CloseIcon />
            </IconButton>
          </div>
          {user ? <p className={styles.role}>{roleLabel(user.role)}</p> : null}
          {nav}
        </div>
      </Drawer>

      <main className={styles.main}>
        <BackLink />
        <Outlet />
      </main>
      <footer className={styles.footer}>
        <div>
          <strong className={styles.footerBrand}>CartGenie</strong>
          <p>© 2027 CartGenie. All rights reserved.</p>
        </div>
        <nav className={styles.footerLinks} aria-label="Shop policies">
          <NavLink to="/returns" className={styles.footerLink}>
            Return policy
          </NavLink>
          <NavLink to="/terms" className={styles.footerLink}>
            Terms and conditions
          </NavLink>
        </nav>
        <div className={styles.footerSupport}>
          <p>Customer support</p>
          <a href="mailto:support@cartgenie.local">support@cartgenie.local</a>
        </div>
      </footer>
    </div>
  );
}
