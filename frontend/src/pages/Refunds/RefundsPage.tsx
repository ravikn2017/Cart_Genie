import { useEffect, useState } from 'react';
import { Alert, Button, MenuItem, TextField } from '@mui/material';
import StatusChip from '@/components/StatusChip';
import { getErrorMessage } from '@/services/httpClient';
import { listOrders } from '@/services/orderApi';
import { approveRefund, fileRefund, listRefundRequests, rejectRefund } from '@/services/refundApi';
import type { Order, RefundRequest } from '@/types/shop';
import { dollarsToCents, formatCents, formatWhen, lineTotalCents, notifyMoneyMoved } from '@/utils/money';
import styles from './refunds.module.css';

export default function RefundsPage() {
  const [orders, setOrders] = useState<Order[]>([]);
  const [requests, setRequests] = useState<RefundRequest[]>([]);
  const [orderId, setOrderId] = useState('');
  const [mode, setMode] = useState<'full' | 'partial'>('full');
  const [lineId, setLineId] = useState('');
  const [amount, setAmount] = useState('');
  const [reason, setReason] = useState('');
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [busy, setBusy] = useState(false);

  const load = async () => {
    const [nextOrders, nextRequests] = await Promise.all([listOrders(), listRefundRequests()]);
    setOrders(nextOrders);
    setRequests(nextRequests);
  };

  useEffect(() => {
    load().catch((err: unknown) => setError(getErrorMessage(err)));
  }, []);

  const paidOrders = orders.filter((order) => order.status === 'PAID');
  const selected = paidOrders.find((order) => order.id === orderId);
  const queue = [...requests].sort((left, right) => {
    const pending = (status: string) => (status === 'PENDING_APPROVAL' ? 0 : 1);
    return pending(left.status) - pending(right.status) || right.createdAt.localeCompare(left.createdAt);
  });
  const waiting = queue.filter((request) => request.status === 'PENDING_APPROVAL').length;

  const submit = async () => {
    if (reason.trim().length < 20) {
      setError('Write a reason of at least 20 characters.');
      return;
    }
    if (!orderId) {
      setError('Choose a paid order.');
      return;
    }
    setBusy(true);
    setError('');
    setNotice('');
    try {
      if (mode === 'partial') {
        const amountCents = dollarsToCents(amount);
        if (!lineId || amountCents === null || amountCents < 1) {
          setError('Choose a line and an amount greater than zero.');
          setBusy(false);
          return;
        }
        await fileRefund(orderId, { reason: reason.trim(), orderItemId: lineId, amountCents });
      } else {
        await fileRefund(orderId, { reason: reason.trim() });
      }
      notifyMoneyMoved();
      setReason('');
      setAmount('');
      setNotice('Refund filed. For staff, the money moves in this same call.');
      await load();
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setBusy(false);
    }
  };

  const decide = async (id: string, approve: boolean) => {
    setError('');
    try {
      if (approve) {
        await approveRefund(id);
        notifyMoneyMoved();
      } else {
        await rejectRefund(id);
      }
      await load();
    } catch (err) {
      setError(getErrorMessage(err));
    }
  };

  return (
    <div className={styles.page}>
      <header>
        <p className={styles.kicker}>Refunds</p>
        <h1>Refund queue</h1>
        <p className={styles.lead}>
          {waiting === 0
            ? 'Nothing is waiting for a decision.'
            : `${waiting} request${waiting === 1 ? '' : 's'} waiting for approval.`}
        </p>
      </header>
      {error ? <Alert severity="error">{error}</Alert> : null}
      {notice ? <Alert severity="success">{notice}</Alert> : null}
      <div className={styles.layout}>
        <section className={styles.list}>
          {queue.length === 0 ? <p className={styles.lead}>No refund requests yet.</p> : null}
          {queue.map((request) => (
            <article key={request.id} className={styles.card}>
              <div>
                <h2>{formatCents(request.amountCents)} · {request.productName}</h2>
                <p>{request.reason}</p>
                <p>{request.requestedByName} · {formatWhen(request.createdAt)}</p>
              </div>
              <StatusChip status={request.status} />
              {request.status === 'PENDING_APPROVAL' ? (
                <div className={styles.actions}>
                  <Button onClick={() => void decide(request.id, false)}>Reject</Button>
                  <Button variant="contained" onClick={() => void decide(request.id, true)}>Approve</Button>
                </div>
              ) : null}
            </article>
          ))}
        </section>
        <section className={styles.form}>
          <h2>File a refund</h2>
          <p className={styles.lead}>A full refund returns the goods. A partial refund returns money on one line.</p>
          <div className={styles.pair}>
            <TextField select label="Paid order" value={orderId} onChange={(event) => { setOrderId(event.target.value); setLineId(''); }}>
              {paidOrders.map((order) => (
                <MenuItem key={order.id} value={order.id}>
                  {formatCents(order.totalCents)} · {formatWhen(order.createdAt)}
                </MenuItem>
              ))}
            </TextField>
            <TextField select label="Kind" value={mode} onChange={(event) => setMode(event.target.value as 'full' | 'partial')}>
              <MenuItem value="full">Full return</MenuItem>
              <MenuItem value="partial">Partial, one line</MenuItem>
            </TextField>
          </div>
          {mode === 'partial' && selected ? (
            <div className={styles.pair}>
              <TextField select label="Line" value={lineId} onChange={(event) => setLineId(event.target.value)}>
                {selected.items.map((item) => (
                  <MenuItem key={item.id} value={item.id}>
                    {item.name} · max {formatCents(lineTotalCents(item))}
                  </MenuItem>
                ))}
              </TextField>
              <TextField label="Amount (USD)" value={amount} onChange={(event) => setAmount(event.target.value)} />
            </div>
          ) : null}
          <TextField
            label="Reason"
            value={reason}
            onChange={(event) => setReason(event.target.value)}
            multiline
            minRows={2}
            helperText={`${reason.trim().length} / 20 characters minimum`}
          />
          <Button variant="contained" onClick={() => void submit()} disabled={busy}>
            {busy ? 'Filing…' : 'File refund'}
          </Button>
        </section>
      </div>
    </div>
  );
}
