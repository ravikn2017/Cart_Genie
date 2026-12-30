import { Button } from '@mui/material';
import { Link } from 'react-router-dom';
import { useAuth } from '@/hooks/useAuth';
import styles from './home.module.css';

/** The welcome page. Guests can sign in or register. Users can enter the shop. */
export default function HomePage() {
  const { isAuthenticated } = useAuth();

  return (
    <div className={styles.page}>
      <section className={styles.hero}>
        <div>
          <p className={styles.kicker}>CartGenie</p>
          <h1>The lamp is on. The shop is behind the door.</h1>
          <p className={styles.lead}>
            This is the front desk. Sign in to open the shelf, keep a cart, and pay from a practice balance.
            New customers start with $500.
          </p>
          <div className={styles.actions}>
            {isAuthenticated ? (
              <Button component={Link} to="/catalog" variant="contained" size="large">
                Enter the shop
              </Button>
            ) : (
              <>
                <Button component={Link} to="/login" variant="contained" size="large">
                  Sign in
                </Button>
                <Button component={Link} to="/register" variant="outlined" size="large">
                  Create an account
                </Button>
              </>
            )}
          </div>
        </div>
        <div className={styles.mark} aria-hidden="true">
          <span className={styles.glow} />
          <span className={styles.shade} />
          <span className={styles.stem} />
        </div>
      </section>

      <section className={styles.steps}>
        <article>
          <h2>A private shelf</h2>
          <p>The catalog opens after you sign in. Guests stay here at the front desk.</p>
        </article>
        <article>
          <h2>A cart that waits</h2>
          <p>Adding an item does not reserve it. Stock stays put until you pay.</p>
        </article>
        <article>
          <h2>A practice balance</h2>
          <p>Payment moves dummy money to the shop. The lamp can talk, and it never spends for you.</p>
        </article>
      </section>
    </div>
  );
}
