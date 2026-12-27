ALTER TABLE refund_policy
    ADD COLUMN auto_refund_limit_percent INTEGER NOT NULL DEFAULT 0;

ALTER TABLE refund_policy
    ADD CONSTRAINT refund_policy_auto_percent_check
    CHECK (auto_refund_limit_percent BETWEEN 0 AND 100);

ALTER TABLE refund_policy DROP CONSTRAINT refund_policy_limit_check;
ALTER TABLE refund_policy DROP COLUMN auto_refund_limit_cents;
