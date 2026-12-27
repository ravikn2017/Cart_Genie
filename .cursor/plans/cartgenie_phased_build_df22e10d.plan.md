---
name: CartGenie phased build
overview: "Build a small CartGenie shop as one Spring Boot service on Postgres, in three stops: schema first (including a dummy company ledger), JWT APIs tested in Postman, then a React app in the Digital Wallet style. The Python agent is left for later and will only call these HTTP APIs."
todos:
  - id: phase-1-db
    content: "Phase 1: Postgres via Docker, Flyway schema (shop tables plus company accounts and ledger), JPA entities and repositories, app boots and health check passes"
    status: completed
  - id: phase-2-api
    content: "Phase 2: JWT access and refresh tokens, orders, dummy pay/refund against master accounts, inventory, product reviews, audit APIs, Postman collection"
    status: completed
  - id: build-now-api-db
    content: "Build now: V007 Postgres plus cart, refund-request, and refund-policy APIs. No React, agent, or MCP"
    status: completed
  - id: phase-3-react
    content: "Phase 3: React + Vite frontend in the Digital Wallet page/service/hook layout, including balance, pay, and refund"
    status: completed
isProject: false
---

# CartGenie: simple shop, three phases

One Spring Boot app (not the Digital Wallet microservices split). Same habits as that project: Java 17, Spring Data JPA repositories, Flyway, Postgres in Docker, `ddl-auto: validate`, React + Vite + TypeScript later.

Postgres host port **5436** so it does not collide with Digital Wallet on 5432 or other local Postgres on 5433. API on **8095** so it does not use Digital Wallet’s 8080–8088.

```mermaid
flowchart LR
  Postman[Postman]
  React[React later]
  API[CartGenie API]
  DB[(Postgres)]
  Postman --> API
  React --> API
  API --> DB
```

Agent code is not part of this work. APIs stay plain JSON under `/api/v1` so a Python agent can call them later.

We stop after each phase. Phase 1 is the only build after you approve this plan.

## Dummy payments

Yes. CartGenie keeps a few company master accounts in the same Postgres database. There is no card processor. Money only moves from one account to another.

Two platform accounts are seeded in Flyway:

- **OPENING_FLOAT** — a dummy company pool used to fund new customers. Starts with a large balance.
- **PLATFORM_CASH** — money the company has taken in from paid orders. Starts at 0.

Each user gets a **CUSTOMER** account at registration. Signup moves a fixed dummy amount (50000 cents, $500) from `OPENING_FLOAT` to that customer account.

Every movement is one ledger row plus a balance change on both accounts, in the same database transaction:

- **Pay** a pending order: `CUSTOMER` → `PLATFORM_CASH`. Order becomes `PAID`.
- **Refund** a paid order: `PLATFORM_CASH` → `CUSTOMER`. Stock goes back. Order becomes `REFUNDED`.
- **Cancel** an unpaid order: no money moves. Stock goes back. Order becomes `CANCELLED`.

The sum of all account balances stays constant after the opening float is seeded. Balances are stored on the account and updated only together with an insert-only ledger row.

```mermaid
flowchart LR
  Float[OPENING_FLOAT]
  Customer[CUSTOMER account]
  Cash[PLATFORM_CASH]
  Float -->|seed on register| Customer
  Customer -->|pay order| Cash
  Cash -->|refund| Customer
```

## Data model

Flyway script [`backend/src/main/resources/db/migration/V001__init.sql`](backend/src/main/resources/db/migration/V001__init.sql). Money is integer cents. Ids are UUIDs, same as [Digital Wallet users migration](file:///Users/ravikn/Documents/Education%20and%20Learning/Digital%20Wallet/backend/auth-service/src/main/resources/db/migration/V001__create_users_table.sql).

- **users** — email, password hash, name, role `CUSTOMER`, `STORE_MANAGER`, or `ADMIN`
- **inventory** — sku, name, description, price cents, stock quantity. No user column. Who created or changed a row is only in `audit_logs`, one row per change, so a later manager does not erase an earlier one
- **carts** — one row per user. Adding an item does not change stock
- **cart_items** — cart, inventory item, quantity. One row per product in that cart
- **orders** — `user_id` of the customer who placed the order, status `PENDING_PAYMENT`, `PAID`, `PARTIALLY_REFUNDED`, `CANCELLED`, or `REFUNDED`, total cents, `refunded_cents`. `user_id` stays the customer. `PARTIALLY_REFUNDED` is closed: no second refund
- **order_items** — order, inventory item, quantity, unit price cents
- **accounts** — kind `PLATFORM` or `CUSTOMER`, unique code for platform accounts, name, user id (null for platform), balance cents, version
- **ledger_entries** — from account, to account, amount cents, reason `SEED`, `PAYMENT`, or `REFUND`, optional order id, created at. Insert only
- **product_reviews** — user, inventory item, rating 1–5, comment; one review per user per item. Java entity `ProductReview`, repository `ProductReviewRepository`
- **refresh_tokens** — user, SHA-256 hash of the token (unique), expires at, created at. Same shape as Digital Wallet `refresh_tokens`. The raw token is never stored
- **audit_logs** — `actor_user_id`, `actor_role` copied at that moment, action, entity type, entity id, detail text, created at. Insert only. No update or delete API. Role is stored on the row because a person's role can change later

Seed three products in `V002__seed_inventory.sql` (mouse, keyboard, desk). Seed the two platform accounts in `V003__seed_accounts.sql` (`OPENING_FLOAT` at 100000000 cents, `PLATFORM_CASH` at 0). Users and customer accounts are created in phase 2. Startup creates two local users when the email is missing, each funded with $500 from the float so the books still balance: `admin@cartgenie.local` / `admin123` (`ADMIN`) and `manager@cartgenie.local` / `manager123` (`STORE_MANAGER`). Those passwords are for this machine only.

## Phase 1 — database

Layout:

- [`backend/docker-compose.yml`](backend/docker-compose.yml) — Postgres 16, db `cartgenie`, user `cartgenie`, password `cartgenie`, port `5436`
- [`backend/pom.xml`](backend/pom.xml) — Spring Boot web, data-jpa, security, validation, flyway, postgres, lombok omitted (explicit getters/setters, same as Digital Wallet `User`)
- Package `com.cartgenie`: entities and `JpaRepository` interfaces only, including `AccountRepository`, `LedgerEntryRepository`, `ProductReviewRepository`, and `RefreshTokenRepository`
- [`backend/src/main/resources/application.yml`](backend/src/main/resources/application.yml) — datasource, Flyway on, Hibernate validate
- Short [`README.md`](README.md): `docker compose up -d`, then `mvn spring-boot:run`. App is up when Flyway applies and `/actuator/health` is OK

Repositories match Digital Wallet, for example [`UserRepository`](file:///Users/ravikn/Documents/Education%20and%20Learning/Digital%20Wallet/backend/auth-service/src/main/java/com/digitalwallet/auth/repository/UserRepository.java): `JpaRepository` plus finders such as `findByEmailIgnoreCase` and `findByCode`. No controllers yet.

## Phase 2 — APIs and Postman

Layers: controller → service → repository. Stateless Spring Security, same shape as [Digital Wallet SecurityConfig](file:///Users/ravikn/Documents/Education%20and%20Learning/Digital%20Wallet/backend/auth-service/src/main/java/com/digitalwallet/auth/config/SecurityConfig.java). BCrypt passwords. A valid token is not enough: `SecurityFilterChain` names the role for each route, and the service checks that role again.

Inventory writes are the case that authentication alone gets wrong. `GET /api/v1/inventory` is public so a customer can see the catalog. `POST /api/v1/inventory` and `PATCH /api/v1/inventory/{id}` use `hasAnyRole("STORE_MANAGER", "ADMIN")`. A `CUSTOMER` token is rejected with 403 before the controller runs. There is no path where "any logged-in user" can change stock or price.

Access token lasts 15 minutes. Refresh token lasts 7 days. Login and register return `{ accessToken, refreshToken, user }`. Only the hash of the refresh token is stored. `POST /api/v1/auth/refresh` deletes that row and issues a new pair (rotation). `POST /api/v1/auth/logout` deletes the row for the presented refresh token.

Endpoints:

- `POST /api/v1/auth/register`, `POST /api/v1/auth/login` — returns `{ accessToken, refreshToken, user }`. Register takes email, password, and name. It does not take a role. The API sets `CUSTOMER` and ignores a role if one is sent. It also opens the customer account and seeds $500 from `OPENING_FLOAT`. An admin later changes that role with `PATCH /api/v1/users/{id}/role`. The seeded admin and store manager are created at startup, not through register
- `POST /api/v1/auth/refresh` — public. Body is the refresh token. Returns a new access token and a new refresh token
- `POST /api/v1/auth/logout` — deletes the stored refresh token so it cannot be used again
- `GET /api/v1/accounts/me` and `GET /api/v1/accounts/me/ledger` — own balance and transfers. Any shopper, including staff
- `GET /api/v1/accounts` — admin only, platform and customer balances
- `GET /api/v1/inventory` — public catalog
- `GET /api/v1/inventory/{id}/product-reviews` — public
- `POST /api/v1/inventory` and `PATCH /api/v1/inventory/{id}` — `STORE_MANAGER` or `ADMIN`. Customer token returns 403. An identical patch returns 200 and writes no audit row
- `GET /api/v1/cart`, `POST /api/v1/cart/items`, `PATCH /api/v1/cart/items/{id}`, `DELETE /api/v1/cart/items/{id}` — the caller's own cart only. Stock is unchanged until checkout
- `POST /api/v1/cart/checkout` — the caller turns their cart into an order, then the cart is cleared. Same stock check as placing an order. Status `PENDING_PAYMENT`, no money yet
- `POST /api/v1/orders`, `GET /api/v1/orders`, `GET /api/v1/orders/{id}` — a customer sees only their orders. Staff can list and read every order. Place order checks stock, decrements it, status `PENDING_PAYMENT`, no money yet
- `POST /api/v1/orders/{id}/pay` — the customer who placed the order moves the total to `PLATFORM_CASH`, status `PAID`. Staff cannot pay someone else's order (403). Another customer gets 404
- `POST /api/v1/orders/{id}/cancel` — the customer who placed it, unpaid only, stock restored. Same 403 / 404 split as pay
- `POST /api/v1/orders/{id}/refund-requests` — the only way a refund starts. Body includes a required `reason` of at least 20 characters, plus either no amount (full return) or `{ orderItemId, amountCents }` (partial). A customer token returns 403. See Refund requests below
- `GET /api/v1/refund-requests` — `STORE_MANAGER` or `ADMIN`. Lists reason, amount, product, status, who asked, and who decided, so the business can review why stock or money went back
- `POST /api/v1/refund-requests/{id}/approve` and `POST /api/v1/refund-requests/{id}/reject` — `STORE_MANAGER` or `ADMIN`, only while status is `PENDING_APPROVAL`
- `GET /api/v1/refund-policy` and `PATCH /api/v1/refund-policy` — admin sets `autoRefundLimitCents`. Default is 0
- `POST /api/v1/product-reviews` — one review per customer per item
- `DELETE /api/v1/product-reviews/{id}` — admin only
- `GET /api/v1/users` and `PATCH /api/v1/users/{id}/role` — admin only. An admin cannot change their own role
- `GET /api/v1/audit-logs` — admin only

Each mutation writes one audit row: register, order placed, payment, cancel, refund, inventory created, inventory updated, review created, review deleted, role changed. `actor_role` is the role on the token at that moment.

[`postman/CartGenie.postman_collection.json`](postman/CartGenie.postman_collection.json) registers a customer, buys the mouse twice, and checks that a customer cannot patch inventory or refund (403). The manager adjusts stock and refunds the first order (200), and cannot read the audit log or change a role (403). The admin refunds the second order, reads balances and the audit log, changes the customer's role, and is refused when changing their own role. The collection variable is `accessToken`.

## Cart, checkout, and payment

The cart is a saved list. It is not an order and it is not a payment. Stock and money stay where they are while the customer adds, changes, or removes items.

Checkout and `POST /api/v1/orders` do the same thing: create an order in `PENDING_PAYMENT` and decrement stock. Checkout reads the lines from the cart and then clears the cart. `POST /api/v1/orders` reads the lines from the request body, which is what Postman uses when there is no cart. Neither call moves money.

Pay is the next step. The customer who owns the order moves the total from their account to `PLATFORM_CASH`, and the status becomes `PAID`. Cancel is only for an unpaid order: stock goes back, and no money moves.

```mermaid
flowchart TD
  browse[Browse catalog]
  cart[Cart no stock change]
  checkout[Checkout or POST orders]
  pending[Order PENDING_PAYMENT]
  pay[POST pay]
  paid[Order PAID]
  cancel[POST cancel]
  browse --> cart
  cart --> checkout
  checkout --> pending
  pending --> pay
  pending --> cancel
  pay --> paid
```

## Last item in stock

A cart does not hold the item. Stock falls only inside the checkout transaction, which locks the inventory row with `SELECT FOR UPDATE` before it checks the quantity. The same lock is already used by `POST /api/v1/orders`.

If one mouse is left and customer A only has it in the cart, customer B can still place the order. B's transaction locks the row, sees stock 1, and sets stock to 0. When A checks out, that transaction waits for the lock, then sees stock 0 and returns insufficient stock. A's cart is unchanged and no order is created. If both check out together, the database gives the lock to one transaction. The other waits and then fails the same way. Two orders cannot take the same last unit.

```mermaid
flowchart TD
  stockOne[Stock is 1]
  cartA[Customer A cart only]
  orderB[Customer B checkout locks the row]
  stockZero[Stock is 0]
  failA[Customer A checkout insufficient stock]
  stockOne --> cartA
  stockOne --> orderB
  orderB --> stockZero
  stockZero --> failA
```

## Refund requests

There is no refund request in the app today. A store manager or admin calls the refund endpoint and the money moves in that same call. The audit line does not store a real explanation.

Every refund becomes a `refund_requests` row first, including the ones staff make now. The long reason is persisted in `refund_requests.reason`. A short note such as "refund" is rejected. The same row stores the order, the line when it is partial, the amount, who asked, and their role. `GET /api/v1/refund-requests` reads these rows, so the business can list every case later and group them by product. The audit log only records that a refund event happened. It is not the copy the business analyzes.

A store manager or admin is the human approver. Their own request is stored as `APPROVED` and executed in that same call. A full return sends the whole total back, restores stock, and sets `REFUNDED`. A partial amount, such as $25 on one mouse, sends only that money back, leaves stock as it is, and sets `PARTIALLY_REFUNDED`. Either status closes the case.

The auto-refund limit is only for the future agent. An admin sets `autoRefundLimitCents` on `refund_policy`. It starts at 0, so nothing is automatic until they raise it. Staff requests never use it. When an `AGENT` files the request, the API compares the amount with that limit. At or under the limit, the refund request is `AUTO_APPROVED` and the money moves with no manager. `decided_by` stays empty because no person approved it. The audit log still names the agent: `actor_user_id` is the agent user and `actor_role` is `AGENT`, with action `REFUND_AUTO_APPROVED`. Over the limit, the request stays `PENDING_APPROVAL` and no money moves until a manager approves or rejects it.

```mermaid
flowchart TD
  ask[Refund request plus reason]
  staff[Store manager or admin]
  agent[Agent]
  approved[APPROVED and money moves]
  autoOk[Amount at or under admin limit]
  auto[AUTO_APPROVED and money moves]
  pending[PENDING_APPROVAL no money yet]
  human[Manager approves or rejects]
  ask --> staff
  ask --> agent
  staff --> approved
  agent --> autoOk
  autoOk -->|yes| auto
  autoOk -->|no| pending
  pending --> human
```

## Refunds

Both refunds are closed when they finish. A full refund is a return. A partial refund is money back on one line, and the customer keeps the item. The reason is on the refund request either way.

```mermaid
flowchart TD
  paid[Order PAID]
  fullRefund[No amount]
  partialRefund[Amount on one line]
  returned[REFUNDED money and stock back]
  partialClosed[PARTIALLY_REFUNDED money only case closed]
  paid --> fullRefund
  paid --> partialRefund
  fullRefund --> returned
  partialRefund --> partialClosed
```

## API catalog

The running API is the list. Springdoc writes an OpenAPI document from the controllers, and Scalar renders it. Swagger UI is not added.

- OpenAPI JSON at `/v3/api-docs`
- Scalar at `/scalar`
- A bearer-token field so a login token can be pasted once and reused on every call
- Public routes stay public. Scalar itself is open on this local app so the catalog is visible without a token

New controllers show up after a restart. Postman stays for the scripted role checks. Scalar is for browsing and trying one call.

## Phase 3 — React (after APIs work)

Vite app under [`frontend/`](frontend/), same folders as Digital Wallet: `pages`, `components`, `services`, `hooks`, `types`. Auth context, `ProtectedRoute`, Axios client that sends `Authorization: Bearer` and, on 401, calls refresh once and retries. Pages: login, register, catalog, cart, checkout, order list with pay / cancel, balance, product review. Managers see inventory and a refund form with an amount for one line, or a full refund of the order. Users, balances, and audit are admin-only. Customers do not see those screens. CSS modules, no shared design system.

## Build now: API and Postgres

This slice is only the database and the Java API. Do not build the React app, the agent, the MCP server, or the `AGENT` role. The tables below are ready for that later work.

New Flyway file `V005__cart_and_refund_requests.sql`. Do not edit `V001` or `V004`.

- `carts` — one row per user (`user_id` unique)
- `cart_items` — cart, inventory item, quantity greater than 0, one row per product in that cart
- `orders.refunded_cents` — bigint, default 0
- `orders.status` — allow `PARTIALLY_REFUNDED` in addition to the existing statuses
- `refund_requests` — order, optional order line, amount cents, `reason` text of at least 20 characters, status `APPROVED`, `PENDING_APPROVAL`, `AUTO_APPROVED`, or `REJECTED`, who asked, their role, optional `on_behalf_of_user_id`, optional `decided_by_user_id`, created at, decided at
- `refund_policy` — one row, `auto_refund_limit_cents` default 0

Cart routes, caller’s own cart only. Adding an item does not change stock. Checkout locks the inventory row, decrements stock, creates an order in `PENDING_PAYMENT`, and clears the cart. If stock is gone, checkout fails and the cart stays.

- `GET /api/v1/cart`
- `POST /api/v1/cart/items`
- `PATCH /api/v1/cart/items/{id}`
- `DELETE /api/v1/cart/items/{id}`
- `POST /api/v1/cart/checkout`

Refund routes. A customer token gets 403. The long reason is saved on `refund_requests.reason`. `GET /api/v1/refund-requests` is the list the business reads later.

- `POST /api/v1/orders/{id}/refund-requests` — body has `reason` plus either no amount (full return) or `orderItemId` and `amountCents` (partial, for example 2500). A store manager or admin is stored as `APPROVED` and the money moves in that same call. Full return restores stock and sets `REFUNDED`. Partial leaves stock unchanged and sets `PARTIALLY_REFUNDED`. The case is then closed
- `GET /api/v1/refund-requests` — store manager or admin
- `POST /api/v1/refund-requests/{id}/approve` and `POST /api/v1/refund-requests/{id}/reject` — store manager or admin, only while `PENDING_APPROVAL`. Nothing in this slice creates a pending row
- `GET /api/v1/refund-policy` and `PATCH /api/v1/refund-policy` — admin only. The limit starts at 0

`AUTO_APPROVED` is not used in this slice. The status is allowed in the database so the agent can use it later. When that happens, the audit log records the agent user and role `AGENT`. Staff refunds in this slice write an audit row with the staff user and role `STORE_MANAGER` or `ADMIN`.

The existing direct refund call is replaced by `POST /api/v1/orders/{id}/refund-requests`. Postman sends a reason of at least 20 characters. Scalar picks up the new routes after restart.

## Later: agent role

```mermaid
flowchart LR
  customer[Customer]
  manager[Store manager]
  frontend[React frontend]
  agent[Shop assistant]
  mcpClient[MCP client]
  mcpServer[Refund MCP server]
  api[Java API]
  db[(Postgres)]

  customer -->|shop| frontend
  customer -->|chat| agent
  manager -->|approve refund| frontend
  frontend -->|"JWT to cart orders pay inventory"| api
  agent -->|"HTTP read orders and reviews"| api
  agent -->|refund tool only| mcpClient
  mcpClient -->|"AGENT token audience refund-mcp"| mcpServer
  mcpServer -->|"POST refund-requests"| api
  api --> db
```

Catalog, cart, checkout, and pay stay on the Java API. The shopping assistant page in the React app calls the Python agent service. That service reads through the Java API and can reach a refund only through the MCP client. The browser never calls MCP. The MCP server files the same refund request a manager files. If the amount is within the admin limit, the API auto-approves it. If it is over the limit, a store manager approves or rejects it in the React app. Postgres holds users, carts, orders, inventory, accounts, ledger entries, refund requests, the refund policy, and audit logs.

The Python assistant is not part of phases 1–3. When it arrives it gets its own role, `AGENT`. It is not in the staff hierarchy, so it does not inherit store-manager or admin rights. Reads, such as this customer's orders and product reviews, go straight to the `/api/v1` HTTP API.

Refunds are the money path, so the agent does not call a transfer itself. The only refund tool is an MCP server with one allowlisted tool: file a refund request, including the reason, for a dollar amount on one line or for the whole order. The MCP server posts that request to `POST /api/v1/orders/{id}/refund-requests`. It cannot pass through an inventory update, a role change, or a raw transfer. The API then applies the admin limit. At or under the limit it auto-approves and moves `PLATFORM_CASH`. Over the limit it waits for a store manager or admin. A partial amount does not change stock. An `AGENT` token cannot approve a pending request.

Two checks sit on that path.

The agent calls MCP with a short-lived JWT. The MCP server checks the signature, expiry, audience `refund-mcp`, and role `AGENT`. The customer id is a claim in that token. The tool arguments cannot name a different customer. The only fields the model may send are the order id and either an amount plus line, or a full-return flag.

MCP then calls `POST /api/v1/orders/{id}/refund-requests` and sends that same token. The Java API checks it again: role `AGENT`, audience `refund-mcp`, the order belongs to the customer in the token, the order is `PAID`, and the amount is within that line or the whole order. A second request on an order that is already `REFUNDED` or `PARTIALLY_REFUNDED` is rejected. The audit row records the agent as actor and the customer as `on_behalf_of_user_id`.

The agent cannot create or change inventory, list balances, read the audit log, change roles, or touch another customer's orders.

Audit rows for agent actions set `actor_user_id` to the agent, `actor_role` to `AGENT`, and `on_behalf_of_user_id` to the customer. The refund request stores the reason. Actions include `REFUND_REQUESTED`, `REFUND_AUTO_APPROVED`, `REFUND_APPROVED`, and `REFUND_REJECTED`. `orders.user_id` stays the customer.

Cart, partial refund, and the refund-request rows ship in a new migration `V005`. Do not edit `V001`. `V005` adds `carts`, `cart_items`, `orders.refunded_cents`, status `PARTIALLY_REFUNDED`, `refund_requests`, and `refund_policy` with `auto_refund_limit_cents` default 0.

The agent still needs its own later migration. `V004` limits `actor_role` to `CUSTOMER`, `STORE_MANAGER`, and `ADMIN`, so do not edit it. Add `AGENT` to the check and add nullable `on_behalf_of_user_id` on `audit_logs`. The refund request table is already there from `V005`.

## Out of this plan

Card networks, gateway, and mobile.
