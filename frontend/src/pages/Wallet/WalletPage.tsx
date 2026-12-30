import { FormEvent, useEffect, useState } from 'react';
import { Alert, Button, TextField } from '@mui/material';
import { Link } from 'react-router-dom';
import { addFunds, fetchMyAccount, fetchMyLedger } from '@/services/accountApi';
import { getErrorMessage } from '@/services/httpClient';
import type { Account, LedgerEntry } from '@/types/shop';
import { dollarsToCents, formatCents, formatWhen, notifyMoneyMoved, statusLabel } from '@/utils/money';
import styles from './wallet.module.css';

/** The user's balance, a form to add practice money, and their list of transfers. */
export default function WalletPage() {
  const [account, setAccount] = useState<Account | null>(null);
  const [ledger, setLedger] = useState<LedgerEntry[]>([]);
  const [amount, setAmount] = useState('');
  const [error, setError] = useState('');
  const [isAdding, setIsAdding] = useState(false);

  const load = () => {
    Promise.all([fetchMyAccount(), fetchMyLedger()])
      .then(([nextAccount, nextLedger]) => {
        setAccount(nextAccount);
        setLedger(nextLedger);
      })
      .catch((err: unknown) => {
        setError(getErrorMessage(err));
      });
  };

  // Reload whenever money moves elsewhere in the app.
  useEffect(() => {
    load();
    window.addEventListener('cg-money-moved', load);
    return () => {
      window.removeEventListener('cg-money-moved', load);
    };
  }, []);

  const onSubmit = async (event: FormEvent) => {
    event.preventDefault();
    setError('');
    const amountCents = dollarsToCents(amount);
    if (amountCents === null || amountCents <= 0) {
      setError('Enter an amount greater than zero.');
      return;
    }
    setIsAdding(true);
    try {
      const nextAccount = await addFunds(amountCents);
      setAccount(nextAccount);
      setAmount('');
      notifyMoneyMoved();
      const nextLedger = await fetchMyLedger();
      setLedger(nextLedger);
    } catch (err) {
      setError(getErrorMessage(err));
    } finally {
      setIsAdding(false);
    }
  };

  return (
    <div className={styles.page}>
      <header>
        <p className={styles.kicker}>Wallet</p>
        <h1>{account ? formatCents(account.balanceCents) : '…'}</h1>
        <p className={styles.lead}>{account?.name ?? 'Your shop account'}</p>
      </header>
      {error ? <Alert severity="error">{error}</Alert> : null}
      <form className={styles.form} onSubmit={(event) => void onSubmit(event)} noValidate>
        <TextField
          label="Amount"
          value={amount}
          onChange={(event) => setAmount(event.target.value)}
          inputProps={{ inputMode: 'decimal' }}
        />
        <Button className={styles.addFunds} type="submit" variant="contained" disabled={isAdding}>
          {isAdding ? 'Adding…' : 'Add funds'}
        </Button>
      </form>
      <div className={styles.list}>
        {ledger.length === 0 && account ? <p className={styles.lead}>No transfers yet.</p> : null}
        {ledger.map((entry) => {
          // Money into this account is "In". Everything else is "Out".
          const incoming = account ? entry.toAccountId === account.id : false;
          return (
            <article key={entry.id} className={styles.row}>
              <div>
                <h2>{incoming ? 'In' : 'Out'} · {statusLabel(entry.reason)}</h2>
                <p>{formatWhen(entry.createdAt)}</p>
              </div>
              <div className={styles.amount}>
                <strong>{incoming ? '+' : '−'}{formatCents(entry.amountCents)}</strong>
                {entry.orderId ? <Link to={`/orders/${entry.orderId}`}>Order</Link> : null}
              </div>
            </article>
          );
        })}
      </div>
    </div>
  );
}
