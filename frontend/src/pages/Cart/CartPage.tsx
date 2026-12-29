import { useState } from 'react';
import { Alert, Button, IconButton } from '@mui/material';
import AddIcon from '@mui/icons-material/Add';
import RemoveIcon from '@mui/icons-material/Remove';
import { Link } from 'react-router-dom';
import { getErrorMessage } from '@/hooks/useAuth';
import { useCart } from '@/hooks/useCart';
import { cartTotalCents, formatCents } from '@/utils/money';
import styles from './cart.module.css';

/** The cart: change quantities, remove items, and go to checkout. */
export default function CartPage() {
  const { cart, isLoading, error, updateItem, removeItem } = useCart();
  const [actionError, setActionError] = useState('');
  const items = cart?.items ?? [];
  const total = cartTotalCents(items);

  // Going below 1 removes the item.
  const changeQuantity = async (id: string, quantity: number) => {
    setActionError('');
    try {
      if (quantity < 1) {
        await removeItem(id);
        return;
      }
      await updateItem(id, quantity);
    } catch (err) {
      setActionError(getErrorMessage(err));
    }
  };

  return (
    <div className={styles.page}>
      <header>
        <p className={styles.kicker}>Cart</p>
        <h1>Held, not reserved</h1>
        <p className={styles.lead}>Stock stays put until you check out.</p>
      </header>
      {error ? <Alert severity="error">{error}</Alert> : null}
      {actionError ? <Alert severity="warning">{actionError}</Alert> : null}
      {isLoading && items.length === 0 ? <p>Loading your cart…</p> : null}
      {!isLoading && items.length === 0 ? (
        <div className={styles.empty}>
          <p>Your cart is empty.</p>
          <Button component={Link} to="/catalog" variant="contained">Browse the shop</Button>
        </div>
      ) : null}
      <div className={styles.list}>
        {items.map((item) => (
          <article key={item.id} className={styles.row}>
            <div>
              <h2>{item.name}</h2>
              <p>{item.sku} · {formatCents(item.priceCents)}</p>
            </div>
            <div className={styles.qty}>
              <IconButton aria-label="Decrease quantity" onClick={() => void changeQuantity(item.id, item.quantity - 1)}>
                <RemoveIcon />
              </IconButton>
              <span>{item.quantity}</span>
              <IconButton aria-label="Increase quantity" onClick={() => void changeQuantity(item.id, item.quantity + 1)}>
                <AddIcon />
              </IconButton>
            </div>
            <strong>{formatCents(item.priceCents * item.quantity)}</strong>
            <Button color="inherit" onClick={() => void changeQuantity(item.id, 0)}>Remove</Button>
          </article>
        ))}
      </div>
      {items.length > 0 ? (
        <footer className={styles.footer}>
          <div>
            <p>Total</p>
            <strong>{formatCents(total)}</strong>
          </div>
          <Button component={Link} to="/checkout" variant="contained" size="large">Checkout</Button>
        </footer>
      ) : null}
    </div>
  );
}
