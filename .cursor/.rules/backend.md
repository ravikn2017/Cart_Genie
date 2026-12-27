# Backend Development Rules

One Spring Boot app in `backend/`. Package `com.cartgenie`. Java 17, Spring Boot 3.x. No API gateway and no extra services.

## Layout

- Layers: `controller` → `service` → `repository` → `entity`, plus `dto`, `security`, `config`, `exception`
- Constructor injection. No Lombok. Explicit getters and setters
- `@RestController`, `/api/v1/...`, `@ControllerAdvice` for errors
- `@Transactional` on service methods that change stock, balances, or orders together
- Config in `application.yml`. `ddl-auto: validate`. Flyway owns the schema

## Auth

- Stateless JWT. Public: register, login, refresh, `GET /api/v1/inventory`, and `GET /api/v1/inventory/{id}/product-reviews`
- Access token 15 minutes. Refresh token 7 days. Store only the SHA-256 hash in `refresh_tokens`
- The access token carries the role. A role change applies on the next login or refresh
- Refresh deletes the old row and issues a new pair. Logout deletes the row
- BCrypt passwords. Roles: `CUSTOMER`, `STORE_MANAGER`, `ADMIN`, `AGENT`. Hierarchy: admin includes manager, manager includes customer. `AGENT` is outside that hierarchy
- Registration always creates `CUSTOMER`. Only an admin changes roles, and not their own
- Customers shop their own account, orders, pay, cancel, and reviews. Staff can list every order, write inventory, and refund. Admins also list accounts, read audit logs, delete reviews, and change roles
- A customer reading another customer's order gets 404. Staff pay or cancel of someone else's order gets 403. A customer refund gets 403

## Money and stock

- Amounts are integer cents (`long` / `BIGINT`). No `float` or `double`
- Platform accounts: `OPENING_FLOAT`, `PLATFORM_CASH`. One `CUSTOMER` account per user
- A transfer updates both balances and inserts one `ledger_entries` row in the same transaction
- A cart does not change stock. Checkout and `POST /orders` both create a `PENDING_PAYMENT` order and decrement stock. Pay only from `PENDING_PAYMENT`. Cancel only unpaid orders
- A refund starts at `POST /orders/{id}/refund-requests` with a reason of at least 20 characters. Staff are stored as `APPROVED` and the money moves in that call. A full refund of a `PAID` order returns the money and the stock, then the status is `REFUNDED`. A body with `orderItemId` and `amountCents` refunds that amount on one line, leaves stock unchanged, and sets `PARTIALLY_REFUNDED`. Either refund closes the order. Refund rules live on `refund_policy`: `autoRefundLimitPercent` (0, percent of the item value), `refundWindowDays` (30), `allowPartialRefund` (true), `maxPartialPercent` (50). A store manager or admin can read them. Only an admin can change them. `GET /agent/refund-policy` is `AGENT` only. Staff refunds do not read these rules

## Audit

- `audit_logs` and `ledger_entries` are insert-only. No update or delete API
- Write one audit row for register, order placed, payment, cancel, refund approved, refund rejected, inventory created, inventory updated, review created, review deleted, and role changed
- Store `actor_user_id` and `actor_role` at write time. An identical inventory patch writes no row

## Data access

- Spring Data `JpaRepository` interfaces. No repository implementation classes
- Entities map to snake_case tables: `users`, `inventory`, `carts`, `cart_items`, `orders`, `order_items`, `accounts`, `ledger_entries`, `product_reviews`, `refresh_tokens`, `audit_logs`, `refund_requests`, `refund_policy`
- The review entity is `ProductReview`

## Tests

- Unit tests for services that move money or stock
- `@SpringBootTest` only when HTTP or security behavior is the point
- Do not block work because coverage is under 85% or CI is absent
