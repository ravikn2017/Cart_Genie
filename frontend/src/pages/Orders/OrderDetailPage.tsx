import { useEffect, useMemo, useState } from 'react';
import { Alert, Button, Dialog, DialogActions, DialogContent, DialogTitle } from '@mui/material';
import { Link, useParams } from 'react-router-dom';
import StatusChip from '@/components/StatusChip';
import { useAuth } from '@/hooks/useAuth';
import { cancelOrder, fetchOrder, payOrder } from '@/services/orderApi';
import { listInventory } from '@/services/inventoryApi';
import { getErrorMessage } from '@/services/httpClient';
import type { InventoryItem, Order } from '@/types/shop';
import { productImage } from '@/utils/images';
import { formatCents, formatWhen, lineTotalCents, notifyMoneyMoved } from '@/utils/money';
import styles from './orders.module.css';

/** One order on its own page. Checkout and the wallet link here. */
export default function OrderDetailPage() {
  const { id = '' } = useParams();
  const { user } = useAuth();
  const [order, setOrder] = useState<Order | null>(null);
  const [inventory, setInventory] = useState<InventoryItem[]>([]);
  const [error, setError] = useState('');
  // The action waiting for a yes in the dialog.
  const [pending, setPending] = useState<'pay' | 'cancel' | null>(null);
  const [busy, setBusy] = useState(false);
  // Orders do not include photos, so look them up in the catalog.
  const inventoryById = useMemo(() => {
    const next = new Map<string, InventoryItem>();
    inventory.forEach((item) => next.set(item.id, item));
    return next;
  }, [inventory]);

  useEffect(() => {
    let mounted = true;
    Promise.all([fetchOrder(id), listInventory()])
      .then(([nextOrder, nextInventory]) => {
        if (mounted) {
          setOrder(nextOrder);
          setInventory(nextInventory);
        }
      })
      .catch((err: unknown) => {
        if (mounted) {
          setError(getErrorMessage(err));
        }
      });
    return () => {
      mounted = false;
    };
  }, [id]);

  const confirm = async () => {
    if (!pending) {
      return;
    }
    setBusy(true);
    setError('');
    try {
      const next = pending === 'pay' ? await payOrder(id) : await cancelOrder(id);
      if (pending === 'pay') {
        notifyMoneyMoved();
      }
      setOrder(next);
      setPending(null);
    } catch (err) {
      setError(getErrorMessage(err));
      setPending(null);
    } finally {
      setBusy(false);
    }
  };

  if (!order && error) {
    return <Alert severity="error">{error}</Alert>;
  }

  if (!order) {
    return <p>Loading the order…</p>;
  }

  // Only the customer who placed the order can pay or cancel it, and only while it
  // is unpaid. Staff can view it.
  const owns = user?.id === order.userId;
  const unpaid = order.status === 'PENDING_PAYMENT';

  return (
    <div className={`${styles.page} ${styles.detail}`}>
      <header>
        <p className={styles.kicker}>Order</p>
        <h1>{formatCents(order.totalCents)}</h1>
        <p className={styles.muted}>{formatWhen(order.createdAt)}</p>
        <StatusChip status={order.status} />
        {order.refundedCents > 0 ? <p className={styles.muted}>Refunded {formatCents(order.refundedCents)}</p> : null}
      </header>
      {error ? <Alert severity="error">{error}</Alert> : null}
      <div className={styles.lines}>
        {order.items.map((item) => {
          const product = inventoryById.get(item.inventoryId);
          return (
            <article key={item.id} className={styles.line}>
              <img src={productImage(product ?? { sku: item.sku, name: item.name, imageUrl: null })} alt="" />
              <div>
                <h2>{item.name}</h2>
                <p>{item.quantity} × {formatCents(item.unitPriceCents)}</p>
              </div>
              <strong>{formatCents(lineTotalCents(item))}</strong>
            </article>
          );
        })}
      </div>
      {owns && unpaid ? (
        <div className={styles.actions}>
          <Button variant="outlined" onClick={() => setPending('cancel')}>Cancel</Button>
          <Button variant="contained" onClick={() => setPending('pay')}>Pay {formatCents(order.totalCents)}</Button>
        </div>
      ) : null}
      <Button component={Link} to="/orders">All orders</Button>
      <Dialog open={pending !== null} onClose={() => setPending(null)}>
        <DialogTitle>{pending === 'pay' ? 'Pay this order?' : 'Cancel this order?'}</DialogTitle>
        <DialogContent>
          {pending === 'pay'
            ? 'The total moves from your balance to the shop.'
            : 'Stock goes back. No money moves.'}
        </DialogContent>
        <DialogActions>
          <Button onClick={() => setPending(null)}>Keep it</Button>
          <Button variant="contained" onClick={() => void confirm()} disabled={busy}>
            {busy ? 'Working…' : 'Confirm'}
          </Button>
        </DialogActions>
      </Dialog>
    </div>
  );
}
