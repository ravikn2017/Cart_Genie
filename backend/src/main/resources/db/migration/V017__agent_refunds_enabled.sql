-- Off is the safe starting point. Agent refunds stay blocked until an admin turns them on.
ALTER TABLE refund_policy
    ADD COLUMN agent_refunds_enabled BOOLEAN NOT NULL DEFAULT FALSE;
