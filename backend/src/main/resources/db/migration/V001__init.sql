CREATE EXTENSION IF NOT EXISTS "pgcrypto";

CREATE FUNCTION reject_row_mutation()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION '% is insert-only', TG_TABLE_NAME;
END;
$$;

CREATE TABLE users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    email VARCHAR(255) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    name VARCHAR(255) NOT NULL,
    role VARCHAR(32) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    version INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT users_email_unique UNIQUE (email),
    CONSTRAINT users_role_check CHECK (role IN ('CUSTOMER', 'ADMIN'))
);

CREATE INDEX idx_users_email ON users (email);

CREATE TABLE inventory (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    sku VARCHAR(64) NOT NULL,
    name VARCHAR(255) NOT NULL,
    description VARCHAR(2000),
    price_cents BIGINT NOT NULL,
    stock_quantity INTEGER NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    version INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT inventory_sku_unique UNIQUE (sku),
    CONSTRAINT inventory_price_cents_check CHECK (price_cents >= 0),
    CONSTRAINT inventory_stock_quantity_check CHECK (stock_quantity >= 0)
);

CREATE INDEX idx_inventory_sku ON inventory (sku);

CREATE TABLE orders (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users (id),
    status VARCHAR(32) NOT NULL,
    total_cents BIGINT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    version INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT orders_status_check CHECK (status IN ('PENDING_PAYMENT', 'PAID', 'CANCELLED', 'REFUNDED')),
    CONSTRAINT orders_total_cents_check CHECK (total_cents >= 0)
);

CREATE INDEX idx_orders_user_id ON orders (user_id);

CREATE TABLE order_items (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id UUID NOT NULL REFERENCES orders (id),
    inventory_id UUID NOT NULL REFERENCES inventory (id),
    quantity INTEGER NOT NULL,
    unit_price_cents BIGINT NOT NULL,
    CONSTRAINT order_items_quantity_check CHECK (quantity > 0),
    CONSTRAINT order_items_unit_price_cents_check CHECK (unit_price_cents >= 0)
);

CREATE INDEX idx_order_items_order_id ON order_items (order_id);
CREATE INDEX idx_order_items_inventory_id ON order_items (inventory_id);

CREATE TABLE accounts (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    kind VARCHAR(32) NOT NULL,
    code VARCHAR(64),
    name VARCHAR(255) NOT NULL,
    user_id UUID REFERENCES users (id),
    balance_cents BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    version INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT accounts_code_unique UNIQUE (code),
    CONSTRAINT accounts_user_id_unique UNIQUE (user_id),
    CONSTRAINT accounts_kind_check CHECK (kind IN ('PLATFORM', 'CUSTOMER')),
    CONSTRAINT accounts_balance_cents_check CHECK (balance_cents >= 0),
    CONSTRAINT accounts_kind_shape_check CHECK (
        (kind = 'PLATFORM' AND user_id IS NULL AND code IS NOT NULL)
        OR (kind = 'CUSTOMER' AND user_id IS NOT NULL AND code IS NULL)
    )
);

CREATE INDEX idx_accounts_code ON accounts (code);
CREATE INDEX idx_accounts_user_id ON accounts (user_id);

CREATE TABLE ledger_entries (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    from_account_id UUID NOT NULL REFERENCES accounts (id),
    to_account_id UUID NOT NULL REFERENCES accounts (id),
    amount_cents BIGINT NOT NULL,
    reason VARCHAR(32) NOT NULL,
    order_id UUID REFERENCES orders (id),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT ledger_entries_amount_cents_check CHECK (amount_cents > 0),
    CONSTRAINT ledger_entries_reason_check CHECK (reason IN ('SEED', 'PAYMENT', 'REFUND')),
    CONSTRAINT ledger_entries_accounts_differ_check CHECK (from_account_id <> to_account_id)
);

CREATE INDEX idx_ledger_entries_from_account_id ON ledger_entries (from_account_id);
CREATE INDEX idx_ledger_entries_to_account_id ON ledger_entries (to_account_id);
CREATE INDEX idx_ledger_entries_order_id ON ledger_entries (order_id);

CREATE TRIGGER ledger_entries_insert_only
    BEFORE UPDATE OR DELETE ON ledger_entries
    FOR EACH ROW
    EXECUTE FUNCTION reject_row_mutation();

CREATE TABLE product_reviews (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users (id),
    inventory_id UUID NOT NULL REFERENCES inventory (id),
    rating INTEGER NOT NULL,
    comment VARCHAR(2000),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT product_reviews_user_inventory_unique UNIQUE (user_id, inventory_id),
    CONSTRAINT product_reviews_rating_check CHECK (rating BETWEEN 1 AND 5)
);

CREATE INDEX idx_product_reviews_user_id ON product_reviews (user_id);
CREATE INDEX idx_product_reviews_inventory_id ON product_reviews (inventory_id);

CREATE TABLE refresh_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    token_hash VARCHAR(255) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT refresh_tokens_token_hash_unique UNIQUE (token_hash)
);

CREATE INDEX idx_refresh_tokens_user_id ON refresh_tokens (user_id);
CREATE INDEX idx_refresh_tokens_expires_at ON refresh_tokens (expires_at);

CREATE TABLE audit_logs (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    actor_id UUID REFERENCES users (id),
    action VARCHAR(64) NOT NULL,
    entity_type VARCHAR(64) NOT NULL,
    entity_id UUID,
    detail VARCHAR(2000),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_audit_logs_actor_id ON audit_logs (actor_id);
CREATE INDEX idx_audit_logs_entity ON audit_logs (entity_type, entity_id);

CREATE TRIGGER audit_logs_insert_only
    BEFORE UPDATE OR DELETE ON audit_logs
    FOR EACH ROW
    EXECUTE FUNCTION reject_row_mutation();
