---
name: CartGenie role access
overview: Add three roles to CartGenie so customers can shop, store managers can change inventory and refund orders, and admins are the only super-users. Every existing endpoint gets an explicit allow rule.
todos:
  - id: document-rbac
    content: Update the phased plan, backend rules, and review/security phase notes with the three-role matrix
    status: completed
  - id: phase-2-rbac
    content: Enforce roles on every endpoint, seed the store manager, and add Postman 403 and 200 role checks
    status: completed
  - id: phase-3-rbac-ui
    content: Hide inventory, refund, user, balance, and audit screens by role in the React app
    status: completed
isProject: false
---

# Role-based access

Three roles on `users.role`. Registration always creates `CUSTOMER` and ignores any role sent in the body. Only an admin can change a role, and an admin cannot change their own role (avoids locking out the last super-user).

Spring Security role hierarchy: `ADMIN` includes `STORE_MANAGER`, which includes `CUSTOMER`. A manager or admin can also shop. Checks use `@PreAuthorize` on the controller and the same ownership or role check again in the service.

Local seed users in phase 2, each with the usual $500 customer account:

- `admin@cartgenie.local` / `admin123` — `ADMIN`
- `manager@cartgenie.local` / `manager123` — `STORE_MANAGER`

The JWT includes the role. A role change shows up on the next login or refresh.

## Who can do what

**Anyone, no token**

- Register, login, refresh
- `GET /api/v1/inventory` and `GET /api/v1/inventory/{id}/product-reviews` (browse only)

**CUSTOMER** (order owner only)

- Own account and own ledger
- Place an order, list and read own orders, pay own pending order, cancel own unpaid order
- Create one product review per inventory item
- No inventory writes, no refunds, no other user's orders, no accounts list, no audit log, no role changes

**STORE_MANAGER** (and admin, via hierarchy)

- `POST /api/v1/inventory` and `PATCH /api/v1/inventory/{id}` (name, price, stock)
- List and read every order
- `POST /orders/{id}/refund` on a paid order. No body is a full refund and restores stock. `{ orderItemId, amountCents }` refunds that amount on one line and leaves the item with the customer. Either result closes the order
- Cannot pay or cancel someone else's order
- Cannot list balances, read the audit log, delete a review, or change roles

**ADMIN only**

- `GET /api/v1/accounts` (platform and customer balances)
- `GET /api/v1/audit-logs`
- `GET /api/v1/users` and `PATCH /api/v1/users/{id}/role`
- `DELETE /api/v1/product-reviews/{id}`

Refunds move company cash, so the customer who placed the order cannot refund it. They can still cancel before payment. Wrong role returns 403. Missing token returns 401.

## Inventory is not "any logged-in user"

`GET /api/v1/inventory` stays public so a customer can browse and place an order.

`POST /api/v1/inventory` and `PATCH /api/v1/inventory/{id}` are denied to `CUSTOMER` in two places:

- `SecurityFilterChain` matches those methods and paths with `hasAnyRole("STORE_MANAGER", "ADMIN")`. A customer token gets 403 and never reaches the controller.
- The inventory service checks the same role again before it writes.

A rule that only says `.anyRequest().authenticated()` would let customers update stock. That rule is not used for inventory writes. Postman asserts the customer call returns 403 and the manager call returns 200.

```mermaid
flowchart TD
  publicBrowse[Public catalog and reviews]
  customer[CUSTOMER own orders and pay]
  manager[STORE_MANAGER inventory and refunds]
  admin[ADMIN users balances audit]
  publicBrowse --> customer
  customer --> manager
  manager --> admin
```

## Audit trail

`orders.user_id` is the customer who placed the order. It is not overwritten when someone else refunds.

`inventory` has no user column. A product is not owned by a manager. Each create or update appends one `audit_logs` row:

- `actor_user_id` — the store manager (or admin) who did it
- `actor_role` — `STORE_MANAGER` or `ADMIN` at that moment, not looked up from `users` later
- `action` — `INVENTORY_CREATED` or `INVENTORY_UPDATED`
- `entity_type` — `INVENTORY`
- `entity_id` — that inventory row
- `detail` — what changed, such as stock 10 to 25
- `created_at`

Manager A then manager B on the same item is two rows, ordered by `created_at`. A new product from manager B is a third row with a new `entity_id`.

Order actions use the same log. `ORDER_PLACED`, `PAYMENT`, and `CANCEL` store the customer as actor. `REFUND` stores the manager or admin as actor. The order row still points at the customer.

`product_reviews.user_id` is who wrote the review. `REVIEW_DELETED` stores the admin.

## Agent role (later)

Do not reuse `STORE_MANAGER` or `ADMIN` for the assistant. Add `AGENT`. It sits outside the staff hierarchy, so it cannot update inventory, list balances, read the audit log, or change roles.

Privileges, only for the one customer the conversation is bound to:

- Read that customer's orders and product reviews
- File a full or partial refund request on a paid order that customer owns

Partial refunds, the shopping cart, and refund-request rows are in the current API. A partial refund is one dollar amount on one line, such as $25 for a mouse, plus a required reason. The customer keeps the item. That status is closed. Staff requests are approved as they are filed. The agent, later, uses the same request through MCP. At or under the admin auto-refund limit the API sets `AUTO_APPROVED` with no manager in `decided_by`. The audit log still records that agent user and role `AGENT`. The reason text stays on `refund_requests.reason`. Over the limit a store manager or admin decides. The model does not move the money itself.

Each agent step is an audit row: `actor_user_id` is the agent, `actor_role` is `AGENT`, `on_behalf_of_user_id` is the customer, action is `REFUND_REQUESTED` or `REFUND_REJECTED`. The approval row is a normal `REFUND` whose actor is the manager. This needs a new migration after `V004`, which does not allow `AGENT` yet.

## What changes in the existing plan

Update [cartgenie_phased_build_df22e10d.plan.md](.cursor/plans/cartgenie_phased_build_df22e10d.plan.md), [.cursor/.rules/backend.md](.cursor/.rules/backend.md), and the phase notes in the code-review and security-scan skills so they match this matrix.

Phase 1 only stores the role string (`CUSTOMER`, `STORE_MANAGER`, `ADMIN`). No new tables.

Phase 2 enforces the matrix, seeds the manager, and adds Postman calls that expect 403: customer patch inventory, customer refund, manager read audit, manager change a role. Admin calls for those same routes expect 200. New audit actions: inventory created, role changed, review deleted.

Phase 3 shows inventory and refunds to managers, and users, balances, and audit only to admins. Customers do not see those screens.
