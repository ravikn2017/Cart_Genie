# Storage Rules

PostgreSQL 16 via `backend/docker-compose.yml`. Database `cartgenie`, user `cartgenie`, host port **5436** (Digital Wallet uses 5432).

## Schema

- UUID primary keys. `TIMESTAMP WITH TIME ZONE`. Snake_case names
- Money is `BIGINT` cents, not `DECIMAL` and not floating point
- `version INTEGER` on rows that concurrent updates touch (`users`, `inventory`, `orders`, `accounts`)
- Foreign keys and indexes on user id, order id, and account lookups
- Unique: user email, inventory sku, platform account code, one `product_reviews` row per user and inventory item, refresh token hash

## Migrations

- Flyway under `backend/src/main/resources/db/migration/`
- `V001__init.sql`, then `V002__seed_inventory.sql`, `V003__seed_accounts.sql`
- Never edit a migration that has already been applied
- Seed: three products; `OPENING_FLOAT` at 100000000 cents; `PLATFORM_CASH` at 0
- Hibernate validates. It does not create or alter tables

## Insert-only tables

- `ledger_entries`: from account, to account, amount cents, reason `SEED` | `PAYMENT` | `REFUND`, optional order id
- `audit_logs`: actor, action, entity type, entity id, detail, created at
- `refresh_tokens`: user id, token hash, expires at. Raw token is never stored

## Integrity

- After the opening float is seeded, transfers move money. They do not create or destroy it
- Customer balances and platform balances change only inside the transfer transaction
