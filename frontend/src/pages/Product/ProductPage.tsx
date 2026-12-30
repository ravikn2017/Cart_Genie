import { useEffect, useState } from 'react';
import { Alert, Button, Rating, TextField } from '@mui/material';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { getErrorMessage, useAuth } from '@/hooks/useAuth';
import { useCart } from '@/hooks/useCart';
import { listInventory } from '@/services/inventoryApi';
import { createReview, deleteReview, likeReview, listReviews, unlikeReview } from '@/services/reviewApi';
import type { InventoryItem, ProductReview } from '@/types/shop';
import { productImage } from '@/utils/images';
import { formatCents, formatWhen } from '@/utils/money';
import styles from './product.module.css';

/** One product with its details, an add-to-cart button, and its reviews. */
export default function ProductPage() {
  const { id = '' } = useParams();
  const navigate = useNavigate();
  const { user, isAuthenticated } = useAuth();
  const { addItem } = useCart();
  const [item, setItem] = useState<InventoryItem | null>(null);
  const [reviews, setReviews] = useState<ProductReview[]>([]);
  // Reviews marked useful since the page opened. The API calls these likes, and does not
  // say which ones this user marked earlier, so those still show "Useful".
  const [liked, setLiked] = useState<Record<string, boolean>>({});
  const [error, setError] = useState('');
  const [reviewError, setReviewError] = useState('');
  const [rating, setRating] = useState<number | null>(5);
  const [comment, setComment] = useState('');
  const [quantity, setQuantity] = useState(1);
  const [missing, setMissing] = useState(false);

  // The API has no single-product call, so find it in the catalog.
  const load = async () => {
    const [catalog, reviewRows] = await Promise.all([listInventory(), listReviews(id)]);
    const found = catalog.find((row) => row.id === id) ?? null;
    setItem(found);
    setMissing(!found);
    setReviews(reviewRows);
  };

  useEffect(() => {
    let mounted = true;
    load()
      .catch((err: unknown) => {
        if (mounted) {
          setError(getErrorMessage(err));
        }
      });
    return () => {
      mounted = false;
    };
    // load closes over id
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [id]);

  const onAdd = async () => {
    if (!isAuthenticated) {
      navigate('/login', { state: { from: `/catalog/${id}` } });
      return;
    }
    setError('');
    try {
      await addItem(id, quantity);
    } catch (err) {
      setError(getErrorMessage(err));
    }
  };

  const onReview = async () => {
    if (!rating) {
      return;
    }
    setReviewError('');
    try {
      await createReview({ inventoryId: id, rating, comment: comment.trim() || undefined });
      setComment('');
      await load();
    } catch (err) {
      setReviewError(getErrorMessage(err));
    }
  };

  // Liking returns the updated review. Unliking returns nothing, so reload them all.
  const onLike = async (review: ProductReview) => {
    if (!isAuthenticated) {
      navigate('/login', { state: { from: `/catalog/${id}` } });
      return;
    }
    try {
      if (liked[review.id]) {
        await unlikeReview(review.id);
        setLiked((current) => ({ ...current, [review.id]: false }));
      } else {
        const updated = await likeReview(review.id);
        setLiked((current) => ({ ...current, [review.id]: true }));
        setReviews((current) => current.map((row) => (row.id === review.id ? updated : row)));
        return;
      }
      const reviewRows = await listReviews(id);
      setReviews(reviewRows);
    } catch (err) {
      setReviewError(getErrorMessage(err));
    }
  };

  const onDelete = async (reviewId: string) => {
    setReviewError('');
    try {
      await deleteReview(reviewId);
      await load();
    } catch (err) {
      setReviewError(getErrorMessage(err));
    }
  };

  if (error && !item) {
    return <Alert severity="error">{error}</Alert>;
  }

  if (missing) {
    return (
      <div>
        <h1>This product is not in the catalog.</h1>
        <Button component={Link} to="/catalog">Back to the shop</Button>
      </div>
    );
  }

  if (!item) {
    return <p>Loading the product…</p>;
  }

  return (
    <div className={styles.page}>
      <section className={styles.hero}>
        <img className={styles.image} src={productImage(item)} alt="" />
        <div>
          <p className={styles.kicker}>{item.brand || item.category || item.sku}</p>
          <h1>{item.name}</h1>
          <p className={styles.price}>{formatCents(item.priceCents)}</p>
          <p className={styles.copy}>{item.description}</p>
          <p className={styles.stock}>{item.stockQuantity < 1 ? 'Out of stock' : `${item.stockQuantity} in stock`}</p>
          <div className={styles.buy}>
            <TextField
              label="Qty"
              type="number"
              size="small"
              value={quantity}
              onChange={(event) => setQuantity(Math.max(1, Number(event.target.value) || 1))}
              inputProps={{ min: 1, max: Math.max(item.stockQuantity, 1) }}
            />
            <Button variant="contained" onClick={() => void onAdd()} disabled={item.stockQuantity < 1}>
              Add to cart
            </Button>
          </div>
          {error ? <Alert severity="error">{error}</Alert> : null}
        </div>
      </section>

      <section className={styles.reviews}>
        <h2>Reviews</h2>
        {reviewError ? <Alert severity="warning">{reviewError}</Alert> : null}
        {isAuthenticated ? (
          <div className={styles.form}>
            <Rating value={rating} onChange={(_event, value) => setRating(value)} />
            <TextField
              label="Comment"
              value={comment}
              onChange={(event) => setComment(event.target.value)}
              fullWidth
              multiline
              minRows={2}
            />
            <Button variant="contained" onClick={() => void onReview()} disabled={!rating}>
              Publish review
            </Button>
          </div>
        ) : (
          <p>
            <Link to="/login" state={{ from: `/catalog/${id}` }}>Sign in</Link> to review this product.
          </p>
        )}
        <div className={styles.list}>
          {reviews.length === 0 ? <p className={styles.muted}>No reviews yet.</p> : null}
          {reviews.map((review) => (
            <article key={review.id} className={styles.review}>
              <Rating value={review.rating} readOnly size="small" />
              <p>{review.comment || 'No comment'}</p>
              <p className={styles.muted}>{formatWhen(review.createdAt)} · {review.likeCount} found this useful</p>
              <div className={styles.reviewActions}>
                <Button size="small" onClick={() => void onLike(review)}>
                  {liked[review.id] ? 'Undo useful' : 'Useful'}
                </Button>
                {user?.role === 'ADMIN' ? (
                  <Button size="small" color="error" onClick={() => void onDelete(review.id)}>
                    Delete
                  </Button>
                ) : null}
              </div>
            </article>
          ))}
        </div>
      </section>
    </div>
  );
}
