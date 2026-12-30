import { useEffect, useState } from 'react';
import { Alert } from '@mui/material';
import { fetchRefundTerms } from '@/services/refundApi';
import { getErrorMessage } from '@/services/httpClient';
import type { PublicRefundPolicy } from '@/types/shop';
import styles from './returns.module.css';

/** The public return policy. The rules come from the API, as set on the Admin page. */
export default function ReturnsPage() {
  const [terms, setTerms] = useState<PublicRefundPolicy | null>(null);
  const [error, setError] = useState('');

  useEffect(() => {
    fetchRefundTerms()
      .then(setTerms)
      .catch((err: unknown) => setError(getErrorMessage(err)));
  }, []);

  return (
    <div className={styles.page}>
      <header>
        <p className={styles.kicker}>Shop policy</p>
        <h1>Return policy</h1>
      </header>
      {error ? <Alert severity="error">{error}</Alert> : null}
      {terms ? (
        <>
          <section className={styles.rules}>
            <article>
              <h2>Refund window</h2>
              <p>{terms.refundWindowDays} days from the order date</p>
            </article>
            <article>
              <h2>Partial refunds</h2>
              <p>
                {terms.allowPartialRefund
                  ? `Allowed, up to ${terms.maxPartialPercent}% of the item value`
                  : 'Not offered'}
              </p>
            </article>
          </section>
          <section className={styles.terms}>
            <h2>Terms</h2>
            <p>{terms.customerTerms}</p>
          </section>
        </>
      ) : null}
    </div>
  );
}
