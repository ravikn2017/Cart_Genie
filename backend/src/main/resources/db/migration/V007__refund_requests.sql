CREATE TABLE refund_requests (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id UUID NOT NULL REFERENCES orders (id),
    order_item_id UUID REFERENCES order_items (id),
    amount_cents BIGINT NOT NULL,
    reason VARCHAR(2000) NOT NULL,
    status VARCHAR(32) NOT NULL,
    requested_by_user_id UUID NOT NULL REFERENCES users (id),
    requested_by_role VARCHAR(32) NOT NULL,
    on_behalf_of_user_id UUID REFERENCES users (id),
    decided_by_user_id UUID REFERENCES users (id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    decided_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT refund_requests_amount_cents_check CHECK (amount_cents > 0),
    CONSTRAINT refund_requests_reason_check CHECK (char_length(reason) >= 20),
    CONSTRAINT refund_requests_status_check CHECK (
        status IN ('APPROVED', 'PENDING_APPROVAL', 'AUTO_APPROVED', 'REJECTED')
    ),
    CONSTRAINT refund_requests_role_check CHECK (
        requested_by_role IN ('CUSTOMER', 'STORE_MANAGER', 'ADMIN')
    ),
    CONSTRAINT refund_requests_decision_check CHECK (
        (status IN ('APPROVED', 'REJECTED') AND decided_by_user_id IS NOT NULL AND decided_at IS NOT NULL)
        OR (status = 'PENDING_APPROVAL' AND decided_by_user_id IS NULL AND decided_at IS NULL)
        OR (status = 'AUTO_APPROVED' AND decided_by_user_id IS NULL AND decided_at IS NOT NULL)
    )
);

CREATE INDEX idx_refund_requests_order_id ON refund_requests (order_id);
CREATE INDEX idx_refund_requests_status ON refund_requests (status);
CREATE UNIQUE INDEX refund_requests_one_active_per_order
    ON refund_requests (order_id)
    WHERE status <> 'REJECTED';

CREATE TABLE refund_policy (
    id SMALLINT PRIMARY KEY,
    auto_refund_limit_cents BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    version INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT refund_policy_singleton CHECK (id = 1),
    CONSTRAINT refund_policy_limit_check CHECK (auto_refund_limit_cents >= 0)
);

INSERT INTO refund_policy (id, auto_refund_limit_cents) VALUES (1, 0);
