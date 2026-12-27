ALTER TABLE refund_policy
    ADD COLUMN refund_follow_up_limit INTEGER NOT NULL DEFAULT 5;

ALTER TABLE refund_policy
    ADD COLUMN order_follow_up_limit INTEGER NOT NULL DEFAULT 5;

ALTER TABLE refund_policy
    ADD CONSTRAINT refund_policy_refund_follow_up_check
    CHECK (refund_follow_up_limit BETWEEN 1 AND 20);

ALTER TABLE refund_policy
    ADD CONSTRAINT refund_policy_order_follow_up_check
    CHECK (order_follow_up_limit BETWEEN 1 AND 20);
