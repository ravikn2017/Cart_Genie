-- Unanswered chat turns in a row before the assistant hands the customer to a person.
ALTER TABLE refund_policy
    ADD COLUMN unresolved_handoff_turns INTEGER NOT NULL DEFAULT 3;

ALTER TABLE refund_policy
    ADD CONSTRAINT refund_policy_unresolved_handoff_check
    CHECK (unresolved_handoff_turns BETWEEN 2 AND 5);
