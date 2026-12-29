import { useState } from 'react';
import { Avatar, Chip, Menu } from '@mui/material';
import { useNavigate } from 'react-router-dom';
import { useAuth } from '@/hooks/useAuth';
import { roleLabel } from '@/utils/money';
import styles from './profileMenu.module.css';

/** Returns up to two initials, so "Ada Lovelace" becomes "AL". */
function initials(name: string): string {
  return name
    .trim()
    .split(/\s+/)
    .slice(0, 2)
    .map((part) => part.charAt(0).toUpperCase())
    .join('');
}

/** The avatar in the header. It opens a menu with the user's details and sign-out. */
export default function ProfileMenu() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const [anchor, setAnchor] = useState<HTMLElement | null>(null);
  const [isLoggingOut, setIsLoggingOut] = useState(false);

  if (!user) {
    return null;
  }

  const onLogout = async () => {
    setIsLoggingOut(true);
    try {
      await logout();
      setAnchor(null);
      navigate('/');
    } finally {
      setIsLoggingOut(false);
    }
  };

  return (
    <>
      <button
        type="button"
        className={styles.trigger}
        aria-label="Profile"
        aria-haspopup="menu"
        aria-expanded={anchor !== null}
        onClick={(event) => setAnchor(event.currentTarget)}
      >
        <Avatar className={styles.avatar}>{initials(user.name) || 'CG'}</Avatar>
      </button>
      <Menu
        anchorEl={anchor}
        open={anchor !== null}
        onClose={() => setAnchor(null)}
        anchorOrigin={{ vertical: 'bottom', horizontal: 'right' }}
        transformOrigin={{ vertical: 'top', horizontal: 'right' }}
      >
        <div className={styles.card}>
          <Avatar className={styles.avatarLarge}>{initials(user.name) || 'CG'}</Avatar>
          <div>
            <p className={styles.name}>{user.name}</p>
            <p className={styles.email}>{user.email}</p>
            <Chip size="small" label={roleLabel(user.role)} />
          </div>
        </div>
        <button type="button" className={styles.signOut} onClick={() => void onLogout()} disabled={isLoggingOut}>
          {isLoggingOut ? 'Signing out…' : 'Sign out'}
        </button>
      </Menu>
    </>
  );
}
