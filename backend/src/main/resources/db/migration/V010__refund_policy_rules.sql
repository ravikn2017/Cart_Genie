ALTER TABLE refund_policy ADD COLUMN refund_window_days INTEGER NOT NULL DEFAULT 30;
ALTER TABLE refund_policy ADD COLUMN allow_partial_refund BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE refund_policy ADD COLUMN max_partial_percent INTEGER NOT NULL DEFAULT 50;

ALTER TABLE refund_policy ADD CONSTRAINT refund_policy_window_check
    CHECK (refund_window_days >= 1);
ALTER TABLE refund_policy ADD CONSTRAINT refund_policy_partial_percent_check
    CHECK (max_partial_percent BETWEEN 1 AND 100);

ALTER TABLE users DROP CONSTRAINT users_role_check;
ALTER TABLE users ADD CONSTRAINT users_role_check
    CHECK (role IN ('CUSTOMER', 'STORE_MANAGER', 'ADMIN', 'AGENT'));

ALTER TABLE audit_logs DROP CONSTRAINT audit_logs_actor_role_check;
ALTER TABLE audit_logs ADD CONSTRAINT audit_logs_actor_role_check
    CHECK (actor_role IN ('CUSTOMER', 'STORE_MANAGER', 'ADMIN', 'AGENT'));

ALTER TABLE refund_requests DROP CONSTRAINT refund_requests_role_check;
ALTER TABLE refund_requests ADD CONSTRAINT refund_requests_role_check
    CHECK (requested_by_role IN ('CUSTOMER', 'STORE_MANAGER', 'ADMIN', 'AGENT'));
