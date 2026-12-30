import { useEffect, useMemo, useRef, useState } from 'react';
import { Alert, Button, Dialog, DialogActions, DialogContent, DialogTitle } from '@mui/material';
import StatusChip from '@/components/StatusChip';
import { useAuth } from '@/hooks/useAuth';
import { getErrorMessage } from '@/services/httpClient';
import { listInventory } from '@/services/inventoryApi';
import { cancelOrder, listOrders, payOrder } from '@/services/orderApi';
import { isStaff } from '@/types/auth';
import type { InventoryItem, Order, OrderItem } from '@/types/shop';
import { productImage } from '@/utils/images';
import { formatCents, formatWhen, lineTotalCents, notifyMoneyMoved } from '@/utils/money';
import styles from './orders.module.css';

/**
 * The order list with the selected order beside it. Customers see their own
 * orders and staff see everyone's.
 */
export default function OrdersPage() {
  const { user } = useAuth();
  const [orders, setOrders] = useState<Order[]>([]);
  const [inventory, setInventory] = useState<InventoryItem[]>([]);
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const [error, setError] = useState('');
  // The action waiting for a yes in the dialog.
  const [pending, setPending] = useState<'pay' | 'cancel' | null>(null);
  const [busy, setBusy] = useState(false);
  const panelRef = useRef<HTMLElement | null>(null);
  const staff = isStaff(user?.role);
  // Orders do not include photos, so look them up in the catalog.
  const inventoryById = useMemo(() => {
    const next = new Map<string, InventoryItem>();
    inventory.forEach((item) => next.set(item.id, item));
    return next;
  }, [inventory]);
  const selected = orders.find((order) => order.id === selectedId) ?? orders[0] ?? null;

  useEffect(() => {
    let mounted = true;
    Promise.all([listOrders(), listInventory()])
      .then(([nextOrders, nextInventory]) => {
        if (!mounted) {
          return;
        }
        setOrders(nextOrders);
        setInventory(nextInventory);
        setSelectedId(nextOrders[0]?.id ?? null);
      })
      .catch((err: unknown) => {
        if (mounted) {
          setError(getErrorMessage(err));
        }
      });
    return () => {
      mounted = false;
    };
  }, []);

  // Pay or cancel, then replace that order in the list.
  const confirm = async () => {
    if (!pending || !selected) {
      return;
    }
    setBusy(true);
    setError('');
    try {
      const next = pending === 'pay' ? await payOrder(selected.id) : await cancelOrder(selected.id);
      if (pending === 'pay') {
        notifyMoneyMoved();
      }
      setOrders((current) => current.map((order) => (order.id === next.id ? next : order)));
      setPending(null);
    } catch (err) {
      setError(getErrorMessage(err));
      setPending(null);
    } finally {
      setBusy(false);
    }
  };

  // Only the customer who placed the order can pay or cancel it.
  const owns = selected ? user?.id === selected.userId : false;
  const unpaid = selected?.status === 'PENDING_PAYMENT';

  return (
    <div className={styles.page}>
      <header>
        <p className={styles.kicker}>Orders</p>
        <h1>{staff ? 'Every order' : 'Your orders'}</h1>
      </header>
      {error ? <Alert severity="error">{error}</Alert> : null}
      {orders.length === 0 && !error ? <p className={styles.muted}>No orders yet.</p> : null}
      {orders.length > 0 ? (
        <div className={styles.layout}>
          <div className={styles.list}>
            {orders.map((order) => {
              const active = selected?.id === order.id;
              return (
                <button
                  key={order.id}
                  type="button"
                  className={`${styles.card}${active ? ` ${styles.cardOn}` : ''}`}
                  aria-pressed={active}
                  onClick={() => {
                    setSelectedId(order.id);
                    // On small screens the details are above the list, so scroll up to them.
                    if (window.matchMedia('(max-width: 900px)').matches) {
                      panelRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' });
                    }
                  }}
                >
                  <div className={styles.thumbs}>
                    {order.items.slice(0, 3).map((item) => (
                      <img
                        key={item.id}
                        src={itemImage(item, inventoryById)}
                        alt=""
                      />
                    ))}
                    {order.items.length > 3 ? <span>+{order.items.length - 3}</span> : null}
                  </div>
                  <div className={styles.cardBody}>
                    <h2>{formatCents(order.totalCents)}</h2>
                    <p>{itemSummary(order.items)}</p>
                    <p>{formatWhen(order.createdAt)}</p>
                    {staff ? <p>Customer {order.userId.slice(0, 8)}</p> : null}
                  </div>
                  <StatusChip status={order.status} />
                </button>
              );
            })}
          </div>
          {selected ? (
            <aside ref={panelRef} className={styles.panel}>
              <p className={styles.kicker}>Selected order</p>
              <div className={styles.panelHead}>
                <div>
                  <h2>{formatCents(selected.totalCents)}</h2>
                  <p>{formatWhen(selected.createdAt)}</p>
                  {selected.refundedCents > 0 ? <p>Refunded {formatCents(selected.refundedCents)}</p> : null}
                </div>
                <StatusChip status={selected.status} />
              </div>
              <div className={styles.lines}>
                {selected.items.map((item) => (
                  <article key={item.id} className={styles.line}>
                    <img src={itemImage(item, inventoryById)} alt="" />
                    <div>
                      <h3>{item.name}</h3>
                      <p>{item.quantity} × {formatCents(item.unitPriceCents)}</p>
                    </div>
                    <strong>{formatCents(lineTotalCents(item))}</strong>
                  </article>
                ))}
              </div>
              {owns && unpaid ? (
                <div className={styles.actions}>
                  <Button variant="outlined" onClick={() => setPending('cancel')}>Cancel</Button>
                  <Button variant="contained" onClick={() => setPending('pay')}>
                    Pay {formatCents(selected.totalCents)}
                  </Button>
                </div>
              ) : null}
            </aside>
          ) : null}
        </div>
      ) : null}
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

/** Returns the product photo, or a placeholder if it has left the catalog. */
function itemImage(item: OrderItem, inventoryById: Map<string, InventoryItem>): string {
  const product = inventoryById.get(item.inventoryId);
  return productImage(product ?? { sku: item.sku, name: item.name, imageUrl: null });
}

/** Lists the items in one line, such as "Blue mug × 2, Desk lamp". */
function itemSummary(items: OrderItem[]): string {
  if (items.length === 0) {
    return 'No items';
  }
  return items
    .map((item) => (item.quantity > 1 ? `${item.name} × ${item.quantity}` : item.name))
    .join(', ');
}
