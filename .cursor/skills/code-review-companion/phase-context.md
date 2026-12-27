# Phase review context (CartGenie)

Short expectations for reviews. Full roadmap: `.cursor/plans/cartgenie_phased_build_df22e10d.plan.md`.

Phase notes supplement the five-pillar checklist.

## Phase 1 — Database

- Docker Postgres 16 on port 5436, database `cartgenie`
- Flyway `V001` schema, `V002` three products, `V003` `OPENING_FLOAT` and `PLATFORM_CASH`
- JPA entities and `JpaRepository` interfaces only. App starts and `/actuator/health` is OK
- Hibernate `ddl-auto: validate`

**Watch for:** controllers or security added early, float money types, edited migrations, port 5432.

## Phase 2 — APIs and Postman

- Register, login, refresh, logout. Access 15 minutes, refresh 7 days, hash stored. Token role applies until the next login or refresh
- Register opens a customer account and moves $500 from `OPENING_FLOAT`. Role in the body is ignored
- Local users: `admin@cartgenie.local` / `admin123`, `manager@cartgenie.local` / `manager123`
- Orders: place or cart checkout (`PENDING_PAYMENT`, stock down), pay, cancel. Refunds are `POST /orders/{id}/refund-requests` with a reason of at least 20 characters. A full refund restores stock. A partial refund is one amount on one line, keeps the item, and closes the order. `autoRefundLimitPercent` is stored for a later agent as a percent of the item value and is not used by staff
- Customers cannot patch inventory or refund (403). Managers cannot read the audit log or change roles (403). Admins can
- Postman collection walks that matrix and both refunds

**Watch for:** pay without a balance check, refund that does not restore stock, a customer refund succeeding, ledger row without both balance updates, customer reading another user's orders, audit update/delete endpoints.

## Phase 3 — React

- Vite app: pages, components, services, hooks, types, CSS Modules
- Bearer token, one refresh retry on 401
- Screens for catalog, orders, balance, and product review. Managers see inventory and refunds. Users, balances, and audit are admin-only

**Watch for:** calling a second backend port, tokens logged to the console, staff screens shown to a customer.

## Out of scope unless the user asks

Shopping cart, partial refunds, card networks, gateway, mobile, Python agent.
