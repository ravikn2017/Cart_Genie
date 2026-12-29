import { useEffect } from 'react';
import AssistantChat from '@/components/AssistantChat';
import { useAssistant } from '@/hooks/useAssistant';
import { useAuth } from '@/hooks/useAuth';
import styles from './assistant.module.css';

/** The full-page assistant. It shows the same conversation as the floating dock. */
export default function AssistantPage() {
  const { user } = useAuth();
  const { startVisit } = useAssistant();

  useEffect(() => {
    if (user?.role === 'CUSTOMER') {
      startVisit();
    }
  }, [user, startVisit]);

  return (
    <div className={styles.page}>
      <header>
        <p className={styles.kicker}>Shop</p>
        <h1>Shop assistant</h1>
        <p className={styles.lead}>
          Ask about products, reviews, your orders, and refund terms. After you confirm, this chat can file a refund. It cannot order or pay.
        </p>
      </header>
      <section className={styles.panel}>
        <AssistantChat />
      </section>
    </div>
  );
}
