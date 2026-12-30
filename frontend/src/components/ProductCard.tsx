import { useState } from 'react';
import { Button, Rating } from '@mui/material';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { getErrorMessage, useAuth } from '@/hooks/useAuth';
import { useCart } from '@/hooks/useCart';
import type { InventoryItem } from '@/types/shop';
import { productImage } from '@/utils/images';
import { formatCents } from '@/utils/money';
import styles from './productCard.module.css';

/** One product in the catalog grid, with its price, rating, stock, and an add button. */
export default function ProductCard({ item }: { item: InventoryItem }) {
  const { isAuthenticated } = useAuth();
  const { addItem } = useCart();
  const navigate = useNavigate();
  const location = useLocation();
  const [isAdding, setIsAdding] = useState(false);
  const [note, setNote] = useState('');
  const soldOut = item.stockQuantity < 1;

  const onAdd = async () => {
    // Send guests to sign in, then back to this page.
    if (!isAuthenticated) {
      navigate('/login', { state: { from: location.pathname } });
      return;
    }
    setNote('');
    setIsAdding(true);
    try {
      await addItem(item.id, 1);
      setNote('Added');
    } catch (error) {
      setNote(getErrorMessage(error));
    } finally {
      setIsAdding(false);
    }
  };

  return (
    <article className={styles.card}>
      <Link to={`/catalog/${item.id}`} className={styles.mediaLink}>
        <img className={styles.image} src={productImage(item)} alt="" />
        <span className={styles.price}>{formatCents(item.priceCents)}</span>
      </Link>
      <div className={styles.body}>
        <p className={styles.meta}>{item.brand || item.category || item.sku}</p>
        <h2 className={styles.name}>
          <Link to={`/catalog/${item.id}`}>{item.name}</Link>
        </h2>
        <div className={styles.rating}>
          <Rating value={item.averageRating ?? 0} precision={0.1} readOnly size="small" />
          <span>{item.reviewCount}</span>
        </div>
        <p className={styles.stock}>{soldOut ? 'Out of stock' : `${item.stockQuantity} in stock`}</p>
        <Button variant="contained" onClick={() => void onAdd()} disabled={soldOut || isAdding}>
          {soldOut ? 'Sold out' : isAdding ? 'Adding…' : 'Add to cart'}
        </Button>
        {note ? <p className={styles.note}>{note}</p> : null}
      </div>
    </article>
  );
}
