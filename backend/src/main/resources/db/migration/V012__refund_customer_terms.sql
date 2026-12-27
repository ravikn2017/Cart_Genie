ALTER TABLE refund_policy
    ADD COLUMN customer_terms VARCHAR(4000);

UPDATE refund_policy
SET customer_terms = 'Paid orders may be refunded or returned within the refund window shown with these terms. Unpaid orders should be cancelled before payment. That is not a refund.

A full return refunds the paid amount and restores stock. A partial refund returns part of the money for one item, and the customer keeps the item. Partial refunds are available only when the shop allows them, and only up to the maximum partial percent shown with these terms.

Customers do not file refunds themselves in the shop. Ask the shop assistant to explain these terms for your order, or contact the store. A store manager or admin reviews and processes the refund. The assistant can explain the terms. It cannot approve a refund or move money.'
WHERE customer_terms IS NULL;

ALTER TABLE refund_policy
    ALTER COLUMN customer_terms SET NOT NULL;

ALTER TABLE refund_policy
    ADD CONSTRAINT refund_policy_customer_terms_check
    CHECK (char_length(customer_terms) BETWEEN 20 AND 4000);
