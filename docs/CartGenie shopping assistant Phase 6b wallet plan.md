# Phase 6b: Wallet and Add funds

Phase 6b is a shop feature, not an agent change. A signed-in customer opens Wallet, sees the current balance, and adds dummy funds. There is no card, no check, and no customer-to-customer transfer.

The existing Balance page is reused. It is not built from scratch. The route moves from `/balance` to `/wallet`.

Add funds moves the amount from `OPENING_FLOAT` to the caller's own account, so the books stay balanced. The page still looks like a simple Add funds form. The customer does not pick the source account.

Java is **8095**. React is **5174**.

## Why an audit row

Write one. The ledger row is the money movement. The audit row is who asked for it. Pay and refund already write both. Add funds should do the same, with action `FUNDS_ADDED`, the customer as actor, and the amount in the detail. The ledger reason is a new value, `TOP_UP`. Do not edit an applied migration. Add `TOP_UP` in a new Flyway script, `V014`.

## Java API

Add `POST /api/v1/accounts/me/wallet` with body `{ "amountCents": 2500 }`.

- Only the signed-in user's own `CUSTOMER` account. The request cannot name another account.
- `amountCents` must be greater than 0. Reject a missing or non-positive amount.
- In one transaction, call the existing [LedgerService.transfer](../backend/src/main/java/com/cartgenie/service/LedgerService.java) from `OPENING_FLOAT` to the customer's account, then write the audit row.
- If `OPENING_FLOAT` does not have enough balance, the call fails and neither balance changes.
- Return the updated account, including the new `balanceCents`.
- `GET /api/v1/accounts/me` and `GET /api/v1/accounts/me/ledger` stay as they are. The new ledger row appears in the existing ledger read.

[SecurityConfig.java](../backend/src/main/java/com/cartgenie/config/SecurityConfig.java) already allows `/api/v1/accounts/me/**` for `CUSTOMER`. The new POST sits under that matcher. The service still loads the account from the current user, never from the request body.

## UI

The shop already has the Balance page, a `/balance` route, and a Balance link in the shop layout. Turn that page into Wallet:

- Route becomes `/wallet`. `/balance` redirects to `/wallet`.
- Nav label, header amount link, and page title say Wallet.
- Show the current balance and the existing ledger list.
- Add one amount field and an Add funds button. The button calls `POST /api/v1/accounts/me/wallet`. On success, refresh the balance, the header amount, and the ledger. A `TOP_UP` row shows as money in.
- Show the API error if the amount is invalid or the float cannot cover it.

No other wallet actions.

## Tests

- A customer adds 2500 cents. Their balance rises by 2500, `OPENING_FLOAT` falls by 2500, one `TOP_UP` ledger row exists, and one `FUNDS_ADDED` audit row exists.
- Amount 0 or negative returns 400 and changes no balance.
- A missing token returns 401.
- The sum of all account balances is unchanged.
- In the browser, open `/wallet`, add funds, and confirm the balance and the new ledger row. `/balance` lands on Wallet. Pay an order afterward and confirm the higher balance is the one that is charged.

## Out of scope

- Cards, checks, bank transfers, or sending money to another customer
- Changing the agent, MCP, or refund flow
- Letting the customer choose the source account
