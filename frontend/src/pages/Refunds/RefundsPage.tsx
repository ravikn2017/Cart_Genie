import { useEffect, useMemo, useState } from 'react';
import { Alert, Button, MenuItem, Tab, Tabs, TextField } from '@mui/material';
import StatusChip from '@/components/StatusChip';
import { getErrorMessage } from '@/services/httpClient';
import { listOrders } from '@/services/orderApi';
import { approveRefund, fileRefund, listRefundRequests, rejectRefund } from '@/services/refundApi';
import type { Order, RefundRequest } from '@/types/shop';
import { dollarsToCents, formatCents, formatWhen, lineTotalCents, notifyMoneyMoved, roleLabel, statusLabel } from '@/utils/money';
import styles from './refunds.module.css';

/** "queue" holds waiting requests. "decided" holds approved and rejected ones. */
type QueueTab = 'queue' | 'decided';

/**
 * Where staff decide refund requests and file their own. Each card shows a short
 * summary of the customer's refund history, with the full record under "More
 * details".
 */
export default function RefundsPage() {
  const [orders, setOrders] = useState<Order[]>([]);
  const [requests, setRequests] = useState<RefundRequest[]>([]);
  const [tab, setTab] = useState<QueueTab>('queue');
  // The card with its details open. Only one is open at a time.
  const [openedId, setOpenedId] = useState<string | null>(null);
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

  const ordersById = useMemo(() => {
    const next = new Map<string, Order>();
    orders.forEach((order) => next.set(order.id, order));
    return next;
  }, [orders]);
  const paidOrders = orders.filter((order) => order.status === 'PAID');
  const selected = paidOrders.find((order) => order.id === orderId);
  const waiting = requests.filter((request) => request.status === 'PENDING_APPROVAL');
  const decided = requests.filter((request) => request.status !== 'PENDING_APPROVAL');
  const visible = (tab === 'queue' ? waiting : decided)
    .slice()
    .sort((left, right) => right.createdAt.localeCompare(left.createdAt));

  // File a refund for a customer. Staff refunds are approved at once.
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
      setTab('decided');
      await load();
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setBusy(false);
    }
  };

  // Approve or reject a waiting request, then reload the list.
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
          {waiting.length === 0
            ? 'Nothing is waiting for a decision.'
            : `${waiting.length} request${waiting.length === 1 ? '' : 's'} waiting for approval.`}
        </p>
      </header>
      {error ? <Alert severity="error">{error}</Alert> : null}
      {notice ? <Alert severity="success">{notice}</Alert> : null}
      <Tabs value={tab} onChange={(_event, value: QueueTab) => setTab(value)}>
        <Tab value="queue" label={`In queue (${waiting.length})`} />
        <Tab value="decided" label={`Decided (${decided.length})`} />
      </Tabs>
      <div className={styles.layout}>
        <section className={styles.list}>
          {visible.length === 0 ? (
            <p className={styles.lead}>
              {tab === 'queue' ? 'No refund requests are waiting.' : 'No decided refund requests yet.'}
            </p>
          ) : null}
          {visible.map((request) => {
            const customer = customerOf(request, ordersById);
            const history = customerHistory(requests, ordersById, customer.id, request.id);
            const order = ordersById.get(request.orderId);
            const open = openedId === request.id;
            return (
              <article key={request.id} className={styles.card}>
                <div className={styles.cardHead}>
                  <div>
                    <h2>{formatCents(request.amountCents)} · {request.productName}</h2>
                    <p className={styles.summary}>
                      {customer.name}
                      {' · '}
                      {history.requestCount} request{history.requestCount === 1 ? '' : 's'}
                      {' · '}
                      {history.approved} approved
                      {' · '}
                      {formatCents(history.refundedCents)} returned
                    </p>
                    <p className={styles.kind}>
                      {request.orderItemId ? 'Partial refund' : 'Full refund'}
                      {' · '}
                      {formatWhen(request.createdAt)}
                    </p>
                    <p className={open ? styles.reasonOpen : styles.reasonPreview}>{request.reason}</p>
                  </div>
                  <div className={styles.headActions}>
                    <StatusChip status={request.status} />
                    {request.status === 'PENDING_APPROVAL' ? (
                      <div className={styles.actions}>
                        <Button onClick={() => void decide(request.id, false)}>Reject</Button>
                        <Button variant="contained" onClick={() => void decide(request.id, true)}>Approve</Button>
                      </div>
                    ) : null}
                  </div>
                </div>

                <button
                  type="button"
                  className={styles.detailsToggle}
                  aria-expanded={open}
                  onClick={() => setOpenedId(open ? null : request.id)}
                >
                  {open ? 'Hide details' : 'More details'}
                </button>

                {open ? (
                  <div className={styles.details}>
                    <dl className={styles.facts}>
                      <div>
                        <dt>Customer</dt>
                        <dd>{customer.name}</dd>
                      </div>
                      <div>
                        <dt>Email</dt>
                        <dd>{customer.email || 'Not available'}</dd>
                      </div>
                      <div>
                        <dt>Filed by</dt>
                        <dd>{request.requestedByName} · {filerLabel(request.requestedByRole)}</dd>
                      </div>
                      <div>
                        <dt>Filed</dt>
                        <dd>{formatWhen(request.createdAt)}</dd>
                      </div>
                      <div>
                        <dt>Order</dt>
                        <dd>
                          {order ? formatCents(order.totalCents) : 'Unknown'}
                          {' · '}
                          {statusLabel(request.orderStatus)}
                        </dd>
                      </div>
                      {request.decidedByName ? (
                        <div>
                          <dt>Decided by</dt>
                          <dd>{request.decidedByName}{request.decidedAt ? ` · ${formatWhen(request.decidedAt)}` : ''}</dd>
                        </div>
                      ) : null}
                    </dl>

                    <div className={styles.record}>
                      <p className={styles.label}>Customer record</p>
                      <div className={styles.stats}>
                        <div>
                          <strong>{history.requestCount}</strong>
                          <span>Requests</span>
                        </div>
                        <div>
                          <strong>{history.approved}</strong>
                          <span>Approved</span>
                        </div>
                        <div>
                          <strong>{history.rejected}</strong>
                          <span>Rejected</span>
                        </div>
                        <div>
                          <strong>{history.pending}</strong>
                          <span>Waiting</span>
                        </div>
                        <div>
                          <strong>{formatCents(history.refundedCents)}</strong>
                          <span>Returned</span>
                        </div>
                        <div>
                          <strong>{history.orderCount}</strong>
                          <span>{history.orderCount === 1 ? 'Order' : 'Orders'}</span>
                        </div>
                      </div>
                    </div>

                    <div className={styles.history}>
                      <p className={styles.label}>Earlier requests</p>
                      {history.earlier.length === 0 ? (
                        <p className={styles.emptyHistory}>No earlier refund requests.</p>
                      ) : (
                        <table>
                          <thead>
                            <tr>
                              <th>When</th>
                              <th>Amount</th>
                              <th>Item</th>
                              <th>Status</th>
                            </tr>
                          </thead>
                          <tbody>
                            {history.earlier.map((earlier) => (
                              <tr key={earlier.id}>
                                <td>{formatWhen(earlier.createdAt)}</td>
                                <td>{formatCents(earlier.amountCents)}</td>
                                <td>{earlier.productName}</td>
                                <td>{statusLabel(earlier.status)}</td>
                              </tr>
                            ))}
                          </tbody>
                        </table>
                      )}
                    </div>
                  </div>
                ) : null}
              </article>
            );
          })}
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

/** Names the role that filed a request. AGENT is the shop assistant. */
function filerLabel(role: string): string {
  if (role === 'AGENT') {
    return 'Assistant';
  }
  return roleLabel(role);
}

/**
 * Finds the customer behind a request, who may not be the person who filed it.
 *
 * It uses the customer fields from the API. If they are missing, it falls back to
 * the order's owner and shows a short id when the name is unknown.
 */
function customerOf(request: RefundRequest, ordersById: Map<string, Order>): { id: string; name: string; email: string } {
  const order = ordersById.get(request.orderId);
  const id = request.customerUserId || order?.userId || request.onBehalfOfUserId || request.requestedByUserId;
  const customerFiled = request.requestedByRole === 'CUSTOMER'
    || (request.requestedByRole === 'AGENT' && request.requestedByUserId === id);
  return {
    id,
    name: request.customerName || (customerFiled ? request.requestedByName : `Customer ${id.slice(0, 8)}`),
    email: request.customerEmail || '',
  };
}

/**
 * Adds up a customer's refund record, so staff can spot unusual patterns.
 *
 * @param currentId the request on this card, left out of the earlier ones
 */
function customerHistory(
  requests: RefundRequest[],
  ordersById: Map<string, Order>,
  customerId: string,
  currentId: string,
): {
  earlier: RefundRequest[];
  requestCount: number;
  approved: number;
  rejected: number;
  pending: number;
  orderCount: number;
  refundedCents: number;
} {
  const mine = requests.filter((request) => customerOf(request, ordersById).id === customerId);
  const earlier = mine
    .filter((request) => request.id !== currentId)
    .sort((left, right) => right.createdAt.localeCompare(left.createdAt));
  const customerOrders = [...ordersById.values()].filter((order) => order.userId === customerId);
  return {
    earlier,
    requestCount: mine.length,
    approved: mine.filter((request) => request.status === 'APPROVED' || request.status === 'AUTO_APPROVED').length,
    rejected: mine.filter((request) => request.status === 'REJECTED').length,
    pending: mine.filter((request) => request.status === 'PENDING_APPROVAL').length,
    orderCount: customerOrders.length,
    refundedCents: customerOrders.reduce((sum, order) => sum + order.refundedCents, 0),
  };
}
