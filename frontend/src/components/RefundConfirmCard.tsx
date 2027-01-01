import { Button } from '@mui/material';
import { Link } from 'react-router-dom';
import { REFUND_NO, REFUND_YES } from '@/hooks/useAssistant';
import type { RefundCard, RefundDecision } from '@/services/assistantApi';
import { formatCents } from '@/utils/money';
import styles from './assistantChat.module.css';

/**
 * Asks the customer to approve one refund. The click is the only thing that files
 * it, so the card shows every detail that is sent.
 *
 * @param disabled true while the assistant is answering
 */
export default function RefundConfirmCard({
  card,
  disabled,
  onAnswer,
}: {
  card: RefundCard;
  disabled: boolean;
  onAnswer: (decision: RefundDecision) => void;
}) {
  return (
    <section className={styles.refundCard} aria-label="Confirm this refund">
      <h3>Confirm this refund</h3>
      <dl>
        <dt>{card.goes_back ? 'Items' : 'Item'}</dt>
        <dd>{card.items}</dd>
        {card.ordered_on ? (
          <>
            <dt>Ordered</dt>
            <dd>{card.ordered_on}</dd>
          </>
        ) : null}
        <dt>Refund</dt>
        <dd>{formatCents(card.amount_cents)}</dd>
        <dt>Return</dt>
        <dd>{card.goes_back ? 'Yes, everything on this order goes back' : 'No, you keep the item'}</dd>
        <dt>Reason</dt>
        <dd>{card.reason}</dd>
      </dl>
      {card.notes.map((note) => <p key={note}>{note}</p>)}
      <p className={styles.refundTerms}>
        By clicking Yes you agree to the{' '}
        <Link to="/terms" target="_blank" rel="noopener noreferrer">terms and conditions</Link>.
      </p>
      <div className={styles.refundButtons}>
        <Button type="button" variant="contained" disabled={disabled} onClick={() => onAnswer('yes')}>
          {REFUND_YES}
        </Button>
        <Button type="button" variant="outlined" disabled={disabled} onClick={() => onAnswer('no')}>
          {REFUND_NO}
        </Button>
      </div>
    </section>
  );
}
