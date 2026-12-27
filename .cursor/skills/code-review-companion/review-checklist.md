# Code Review Companion — Checklist

Use with CartGenie convention docs under `.cursor/.rules/`. Do not treat aspirational items (85% coverage, Sonar, PR templates, CI) as automatic Critical/High.

## Correctness

- [ ] Logic matches the phase plan; edge cases handled (empty catalog, expired token, insufficient balance, insufficient stock, duplicate review)
- [ ] API paths and status codes match the plan (`/api/v1/...`)
- [ ] Error paths return a consistent error shape
- [ ] Money is integer cents, not floating point
- [ ] Pay, cancel, and refund obey order status. Stock and both account balances change in the same transaction
- [ ] One `product_reviews` row per user and inventory item

## Tests

| Surface | Commands | Notes |
| ------- | -------- | ----- |
| Backend | `mvn test` in `backend/` | Unit tests for payment, refund, stock, and auth |
| Frontend | None required yet | Missing harness = Medium/Low, not Critical |
| CI | None | Do not block Approve solely for lack of CI |

- [ ] Auth, refresh, pay, refund, and stock paths have tests when those files change
- [ ] Do not fail the review solely because coverage is under 85%

## Style

- [ ] Backend layers: controller → service → repository → entity. Constructor injection. No Lombok
- [ ] Config in `application.yml`. No hardcoded production secrets
- [ ] Frontend: TypeScript, CSS Modules, pages / services / hooks / types. API calls stay in services

## Architecture

- [ ] Single app. No new microservice, gateway, or mobile module unless the user asked
- [ ] Flyway migrations are sequential and existing files are not rewritten
- [ ] `ProductReview` maps to `product_reviews`
- [ ] Insert-only: `ledger_entries`, `audit_logs`. Refresh tokens stored as hashes

## Security

- [ ] BCrypt passwords. Public routes limited to register, login, refresh, and `GET /api/v1/inventory`
- [ ] Refresh rotates by deleting the old hash. Logout deletes the hash
- [ ] Customers cannot access another customer's orders, account, or ledger
- [ ] Inventory updates, account list, and audit log reads are admin-only
- [ ] Web tokens in `localStorage` are a Medium known gap, same as Digital Wallet, unless the change widens exposure

## Storage

- [ ] UUID keys, `TIMESTAMPTZ`, `BIGINT` cents, version column on accounts, orders, inventory, users
- [ ] Postgres on host port 5436
