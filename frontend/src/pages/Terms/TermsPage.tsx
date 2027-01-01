import { Link } from 'react-router-dom';
import styles from './terms.module.css';

/** The terms and conditions. This text is fixed and does not come from the API. */
export default function TermsPage() {
  return (
    <div className={styles.page}>
      <header>
        <p className={styles.kicker}>CartGenie</p>
        <h1>Terms and conditions</h1>
      </header>
      <section className={styles.card}>
        <h2>Using the shop</h2>
        <p>
          CartGenie is a practice shop. The catalog, cart, and orders open after you sign in.
          Adding an item to the cart does not reserve stock. Stock is checked when you pay.
        </p>
      </section>
      <section className={styles.card}>
        <h2>Wallet</h2>
        <p>
          Payment moves your shop balance to CartGenie. New customer accounts start with $500.
          This balance is for the shop only. No card network is connected.
        </p>
      </section>
      <section className={styles.card}>
        <h2>Returns</h2>
        <p>
          Refunds follow the <Link to="/returns">return policy</Link>. You can ask for one in the
          Shop Assistant. It shows the item, the amount, and the reason, and it files the request
          only after you click Yes. A store manager or admin can also file a refund for you.
        </p>
        <p>
          Clicking Yes means those details are correct. The shop may return the money right away or
          ask a store manager to decide. An order can have only one refund, and a full return means
          every item on the order goes back.
        </p>
      </section>
      <section className={styles.card}>
        <h2>Support</h2>
        <p>
          Questions about an order or these terms can go to{' '}
          <a href="mailto:support@cartgenie.local">support@cartgenie.local</a>.
        </p>
      </section>
    </div>
  );
}
