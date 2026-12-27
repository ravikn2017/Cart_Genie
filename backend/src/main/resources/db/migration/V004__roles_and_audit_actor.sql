ALTER TABLE users DROP CONSTRAINT users_role_check;
ALTER TABLE users ADD CONSTRAINT users_role_check
    CHECK (role IN ('CUSTOMER', 'STORE_MANAGER', 'ADMIN'));

ALTER TABLE audit_logs RENAME COLUMN actor_id TO actor_user_id;
ALTER TABLE audit_logs ADD COLUMN actor_role VARCHAR(32);

ALTER TABLE audit_logs DISABLE TRIGGER audit_logs_insert_only;

UPDATE audit_logs AS log
SET actor_role = users.role
FROM users
WHERE log.actor_user_id = users.id
  AND log.actor_role IS NULL;

UPDATE audit_logs
SET actor_role = 'CUSTOMER'
WHERE actor_role IS NULL;

ALTER TABLE audit_logs ENABLE TRIGGER audit_logs_insert_only;

ALTER TABLE audit_logs ALTER COLUMN actor_role SET NOT NULL;
ALTER TABLE audit_logs ADD CONSTRAINT audit_logs_actor_role_check
    CHECK (actor_role IN ('CUSTOMER', 'STORE_MANAGER', 'ADMIN'));

ALTER INDEX idx_audit_logs_actor_id RENAME TO idx_audit_logs_actor_user_id;
