ALTER TABLE ledger_entries DROP CONSTRAINT ledger_entries_reason_check;

ALTER TABLE ledger_entries
    ADD CONSTRAINT ledger_entries_reason_check CHECK (reason IN ('SEED', 'PAYMENT', 'REFUND', 'TOP_UP'));
