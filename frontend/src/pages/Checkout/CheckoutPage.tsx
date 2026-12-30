import { useState } from 'react';
import { Alert, Button } from '@mui/material';
import { Link, useNavigate } from 'react-router-dom';
import { getErrorMessage } from '@/hooks/useAuth';
import { useCart } from '@/hooks/useCart';
import { checkoutCart } from '@/services/orderApi';
import { cartTotalCents, formatCents } from '@/utils/money';
import styles from '../Cart/cart.module.css';

/**
 * Reviews the cart and places the order. This takes the stock but no money. The
 * customer pays on the order page, which opens next.
 */
export default function CheckoutPage() {
  const navigate = useNavigate();
  const { cart, refresh } = useCart();
  const [error, setError] = useState('');
  const [isPlacing, setIsPlacing] = useState(false);
  const items = cart?.items ?? [];
  const total = cartTotalCents(items);

  const place = async () => {
    setError('');
    setIsPlacing(true);
    try {
      const order = await checkoutCart();
      // The API has emptied the cart, so update the count in the header.
      await refresh();
      navigate(`/orders/${order.id}`);
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setIsPlacing(false);
    }
  };

  if (items.length === 0) {
    return (
      <div className={styles.empty}>
        <h1>Nothing to check out</h1>
        <Button component={Link} to="/catalog" variant="contained">Back to the shop</Button>
      </div>
    );
  }

  return (
    <div className={styles.page}>
      <header>
        <p className={styles.kicker}>Checkout</p>
        <h1>Place the order</h1>
        <p className={styles.lead}>This reserves stock and creates an order waiting for payment. No money moves yet.</p>
      </header>
      {error ? <Alert severity="error">{error}</Alert> : null}
      <div className={styles.list}>
        {items.map((item) => (
          <article key={item.id} className={styles.row}>
            <div>
              <h2>{item.name}</h2>
              <p>{item.quantity} × {formatCents(item.priceCents)}</p>
            </div>
            <strong>{formatCents(item.priceCents * item.quantity)}</strong>
          </article>
        ))}
      </div>
      <footer className={styles.footer}>
        <div>
          <p>Due now, paid next</p>
          <strong>{formatCents(total)}</strong>
        </div>
        <Button variant="contained" size="large" onClick={() => void place()} disabled={isPlacing}>
          {isPlacing ? 'Placing…' : 'Place order'}
        </Button>
      </footer>
    </div>
  );
}
