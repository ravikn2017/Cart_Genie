import { useEffect, useState } from 'react';
import { Alert, Button } from '@mui/material';
import { Link } from 'react-router-dom';
import StatusChip from '@/components/StatusChip';
import { useAuth } from '@/hooks/useAuth';
import { getErrorMessage } from '@/services/httpClient';
import { listOrders } from '@/services/orderApi';
import { isStaff } from '@/types/auth';
import type { Order } from '@/types/shop';
import { formatCents, formatWhen } from '@/utils/money';
import styles from './orders.module.css';

export default function OrdersPage() {
  const { user } = useAuth();
  const [orders, setOrders] = useState<Order[]>([]);
  const [error, setError] = useState('');
  const staff = isStaff(user?.role);

  useEffect(() => {
    let mounted = true;
    listOrders()
      .then((next) => {
        if (mounted) {
          setOrders(next);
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
  }, []);

  return (
    <div className={styles.page}>
      <header>
        <p className={styles.kicker}>Orders</p>
        <h1>{staff ? 'Every order' : 'Your orders'}</h1>
      </header>
      {error ? <Alert severity="error">{error}</Alert> : null}
      {orders.length === 0 && !error ? <p className={styles.muted}>No orders yet.</p> : null}
      <div className={styles.list}>
        {orders.map((order) => (
          <article key={order.id} className={styles.card}>
            <div>
              <h2>{formatCents(order.totalCents)}</h2>
              <p>{formatWhen(order.createdAt)}</p>
              {staff ? <p>Customer {order.userId.slice(0, 8)}</p> : null}
            </div>
            <StatusChip status={order.status} />
            <Button component={Link} to={`/orders/${order.id}`} variant="outlined">
              Open
            </Button>
          </article>
        ))}
      </div>
    </div>
  );
}
