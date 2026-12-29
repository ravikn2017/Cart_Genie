-- Replace the one insert-only trigger with separate update and delete triggers.
-- Updates stay refused. Deletes can be turned off at startup for local cleanup.
DROP TRIGGER IF EXISTS audit_logs_insert_only ON audit_logs;

CREATE TRIGGER audit_logs_no_update
    BEFORE UPDATE ON audit_logs
    FOR EACH ROW
    EXECUTE FUNCTION reject_row_mutation();

CREATE TRIGGER audit_logs_no_delete
    BEFORE DELETE ON audit_logs
    FOR EACH ROW
    EXECUTE FUNCTION reject_row_mutation();
