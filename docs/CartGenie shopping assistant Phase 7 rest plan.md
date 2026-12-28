# Phase 7: Refund over MCP

Phase 7a is already in place: `agent_turns`, the recorder key, the agent send, and the Admin Turns tab. This plan is the rest of [docs/CartGenie shopping assistant Phase 7 V_5.0.md](docs/CartGenie%20shopping%20assistant%20Phase%207%20V_5.0.md). A confirmed refund is filed by Java. The agent reaches that write only through `mcp-refund` on stdio. Refunds are no longer fake. Every signed-in turn already leaves a flight record.

Java is **8095**. The agent is **8090**. React is **5174**. Postgres is **5436**. Keep `autoRefundLimitPercent` at **0** until every test in this plan passes.

## What is true today

- [agent/nodes/file_refund.py](agent/nodes/file_refund.py) is still a fake. It uses `FAKE_AUTO_REFUND_LIMIT_CENTS`, which defaults to 2000 cents, and setting that env value to 0 gives 2000 again. The chat can say `AUTO_APPROVED` even when the admin limit is 0.
- [agent/nodes/explain_result.py](agent/nodes/explain_result.py) still says "No real money moved."
- There is no `mcp-refund/` directory and no `mcp` package in [agent/requirements.txt](agent/requirements.txt).
- [RefundRequestController.java](backend/src/main/java/com/cartgenie/controller/RefundRequestController.java) accepts only `STORE_MANAGER` or `ADMIN`. Staff `file()` always sets `APPROVED` and moves money.
- `assertAgentRefundAllowed` and `withinAutoRefundLimit` exist in [RefundPolicyService.java](backend/src/main/java/com/cartgenie/service/RefundPolicyService.java) and nothing calls them.
- Login JWTs have `sub` as email, `userId`, and `role`. They have no audience. Java never compares `userId` with the loaded user.
- [agent/refund/checks.py](agent/refund/checks.py) copies a fixed proposal field list. There is no `whole_order` marker. A multi-item "return the mug" can drop the line and use the order total. "Return the whole order" asks which product.
- Java accepts only two refund shapes: whole order with no line and no amount, or one line plus an amount. A line without an amount, or an amount without a line, is 400.
- The refund path needs no new migration. Role `AGENT`, statuses `AUTO_APPROVED` and `PENDING_APPROVAL`, and the percent columns already exist. V015 is already `agent_turns`.

## Words and split of work

- **MCP server `mcp-refund`:** a Python script with no port. It waits on stdin and answers on stdout. It offers one tool, `file_refund_request`. That tool makes one HTTP call to Java. It has no database and makes no refund decision.
- **MCP client `agent/mcp_client/refund_client.py`:** lives in the agent process. It starts the server, lists tools, calls the tool, and closes it.
- **Stdio:** the pipe between them.
- **Java stays the authority.** The LLM proposes. Agent code checks. MCP carries. Java decides.
- The LLM does not call the MCP tool. `file_refund` calls the client after the customer confirms.
- MCP is the narrow doorway: one tool, four fields, a fixed description, and a token that lives only in a short-lived process.

## End-to-end flow

Example: Ana bought a mug for 5000 cents and wants 1000 cents back because it is chipped.

1. Ana explains the problem. The LLM produces a proposal. The assistant restates it and waits. Nothing is filed.
2. Ana says yes in a later message. `route_after_assistant` runs `validate_proposal`, then sends the turn to `file_refund`.
3. `file_refund` turns the proposal into the exact fields Java accepts.
4. Agent code signs an `AGENT` token for Ana.
5. The client starts a new `mcp-refund` process with that token in its environment.
6. The client lists tools and compares them with `tool_pin.json`. Any difference stops here.
7. The client calls the tool with order, line, amount, and reason. No token and no customer id in the arguments.
8. `token_check.py` checks the token. The server posts to Java with it as `Authorization`.
9. Java checks the token, ownership, refund rules, and the auto-refund limit. Limit 0 saves `PENDING_APPROVAL`. Limit 20 can save `AUTO_APPROVED` and move the money.
10. The result travels back, the child exits, and `explain_result` tells Ana what happened.

```mermaid
sequenceDiagram
  participant B as React
  participant A as Agent graph
  participant C as refund_client
  participant M as mcp-refund
  participant J as Java
  participant D as Postgres
  B->>A: POST /chat with customer JWT
  A->>A: Phase 6 checks and confirmation
  A->>A: Sign 5-minute AGENT JWT
  A->>C: file refund
  C->>M: Start process, token in env
  C->>M: List tools
  C->>C: Compare with the pin
  C->>M: Call file_refund_request
  M->>M: token_check
  M->>J: POST refund-requests with AGENT JWT
  J->>D: Refund row, audit row, money if auto-approved
  J-->>A: Status, id, amount
  A-->>B: Reply text
```

## Build order

Each step can be tested before the next, so a failure has one cause.

1. Whole-order marker and checks. Fake refund stays.
2. Java agent path. Test with a token signed in a unit test or pasted into Postman. No Python.
3. Stand-in token function and `token_check.py`. Plain unit tests. No MCP.
4. `mcp-refund` alone. MCP Inspector lists and calls the tool.
5. `refund_client.py` and the pin. Call it from a test. No LLM.
6. Connect `file_refund` and `explain_result`. Then try the browser.

## Whole-order marker and proposal mapping

Add `whole_order` to the proposal. Never guess it from a missing amount. Copy it in `normalize_proposal`, `merge_proposal`, and `proposals_match` in [agent/refund/checks.py](agent/refund/checks.py), or it will silently disappear. Update `missing_refund_fact`, `missing_fact_reply`, `resolve_line`, and `validate_refund_facts` so a whole-order return on several items does not ask "Which product?".

Java understands exactly two kinds of refund:

- Whole order: no line and no amount. All money goes back and all stock is restored.
- Part of the money for one line: a line and an amount. The customer keeps the item. No stock is restored.

Today, on an order with a mug at 5000 cents and a TV at 200000 cents:

- "Return the mug" is accepted with a refund of 205000 cents, because the line is dropped and the order total is used.
- "Return the whole order" asks which product and never files.

Mapping `file_refund` must send:

- Whole order: no line, no amount.
- Line and amount: both, unchanged.
- Amount only, and the order has one line: the amount, plus that line's id.
- Line only, one line on the order, quantity 1: no line, no amount. This is the whole order.
- Line only, in any other case: file nothing.

When nothing is filed for a line-only request on several items, or one unit out of quantity 2, offer: return the whole order, keep the item and get part of its price back, or talk to a person. Run this in `validate_refund_facts` before confirmation.

Because real money is involved, code writes the confirmation facts, such as "whole order, 2 items, 205000 cents". After filing, tell the customer the amount from Java's response, not the proposal.

## Refund scenarios

Support means Phase 7 adds the agent's way to do what staff can already do in Java. Not supported means nobody can do it as described, in the agent or in Java. Limit is `autoRefundLimitPercent`. Partial cap is `maxPartialPercent`, 50 by default, and applies only to the agent. The kill switch is Phase 8 and is not built here.

### Complete returns

- One order, one item. Phase 7. Agent confirms, then files a whole-order return. Java refunds the total, restores stock, sets `REFUNDED`. Manager approves or rejects if waiting, or can file it directly. Limit 0 to 99: manager. Limit 100: automatic.
- One order, several items, all returned. Phase 7, needs the whole-order marker. Agent confirms every item and the total, then files once. Java refunds the total, restores stock for every line, sets `REFUNDED`. One manager decision for the whole order. Limit compared with the order total. 0 to 99: manager. 100: automatic.
- One order, several items, one or some returned. Not supported. Agent files nothing. Offers a whole-order return, a partial refund, or a person. Java has no such operation. Staff workaround: refund up to the full price of one line, then correct stock by hand.
- One line with quantity 2, one unit returned. Not supported. Same agent reply. Java has no quantity on a refund. Staff workaround: refund the price of one unit, then correct stock by hand.
- Several orders, one item each. Phase 7, one order at a time. Agent finishes one order, then starts the next. Each has its own confirmation and its own process. Java creates one refund per order. Manager decides each request separately. Limit checked for each order.
- Several orders, several items each, all returned. Phase 7, one order at a time. Same as above, as a whole order each time. Stock restored for every line.

### Partial refunds, customer keeps the item

- One order, one item. Phase 7. Agent confirms the item and amount, then files line and amount. Java checks the partial cap, refunds the amount, leaves stock alone, sets `PARTIALLY_REFUNDED`. Limit 0: manager. Otherwise automatic when the amount is within the limit percent of that line.
- One order, several items, money back on one. Phase 7. Same, after making sure which item. Afterwards no other refund is possible on this order. Tell the customer this before they confirm. Limit compared with that line's price, not the order total.
- One order, several items, money back on several. Not supported. Agent files nothing. Explains that only one item per order can be refunded and hands off to a person. Java accepts one line per request and one active refund per order. Staff have the same limit.
- Several orders, one item each. Phase 7, one order at a time. One confirmation and one filing per order. One partial refund per order.
- Several orders, several items each. One item per order: Phase 7. More than one item on the same order: not supported. Agent files one item per order, or hands off.

### Rules behind the scenarios

- One refund per order, ever, unless the first request was rejected. After a full or partial refund the order is no longer `PAID`, so a second one is refused. This applies to staff too.
- A waiting request blocks the order. Staff must approve or reject it before filing a different refund. They cannot change its amount.
- The limit is checked per request, with no daily or per-customer total. Five orders can produce five automatic refunds. Keep the limit at 0 until tests pass.
- A return here is only bookkeeping. Stock goes up as soon as the refund is approved. Nothing waits for the parcel. With the limit below 100, the manager's approval is the place to make that check.
- Several items in one refund is a later shop change, not Phase 7. It needs refund lines, a list request, stock per line, more than one refund per order, and staff screens.

## Java agent path

Use the existing address `POST /api/v1/orders/{id}/refund-requests`, with a separate service method for the agent. Do not loosen the staff method.

Three doors must open for `AGENT`, or the call returns 403:

1. The rule for this path in [SecurityConfig.java](backend/src/main/java/com/cartgenie/config/SecurityConfig.java).
2. `@PreAuthorize` on the controller method.
3. `requireStaff()` in the service. Leave this on the staff path and send `AGENT` callers to the new method.

Do not open list, approve, or reject to `AGENT`.

Agent checks, in order:

1. The token has role `AGENT`, audience `refund-mcp`, and a `userId` that matches the loaded user. Apply this only to `AGENT` tokens. Customer and staff tokens have no audience.
2. Lock the order. If it does not belong to this customer, answer 404.
3. The order is `PAID`, and it has no refund request already waiting.
4. The reason, the line, and the amount are valid, using the checks that already exist. Reason at least 20 characters. Line and amount together or not at all. Amount greater than 0 and not above the line total.
5. Window and partial rules: call `assertAgentRefundAllowed`. Window uses `createdAt`. Partial refunds require `allowPartialRefund`. Amount must not exceed `maxPartialPercent` of the line.
6. Ask `withinAutoRefundLimit`. For a full return, item value is the order total. For a partial, item value is the line total.
7. Save the result.

`AUTO_APPROVED`:

- `applyRefund` runs. Money moves. Stock restored only for a whole-order return.
- `requested_by_user_id` and `on_behalf_of_user_id` are the customer.
- `requested_by_role` is `AGENT`.
- `decided_by_user_id` is empty.
- `decided_at` is now.
- Order becomes `REFUNDED` or `PARTIALLY_REFUNDED`.

`PENDING_APPROVAL`:

- Nothing moves. No ledger row.
- Same customer and `AGENT` role fields.
- `decided_by_user_id` is empty.
- `decided_at` is empty.
- Order stays `PAID`.

The database enforces the two decided rows, so a mistake shows up as 409.

Also refuse, with no refund row and no audit row:

- Unpaid, cancelled, already refunded, or partially refunded order.
- Outside `refundWindowDays`.
- Partial refunds turned off.
- Amount above `maxPartialPercent`.
- Amount above the line price.
- Reason shorter than 20 characters.
- Line that is not on this order.
- Policy row missing. Java returns an error and files nothing.

A waiting request that a manager later approves writes `REFUND_APPROVED` with the manager as actor. A reject writes `REFUND_REJECTED`. Those staff paths stay as they are.

Give Java a clear message when a request is already waiting, instead of only "Request conflicts with existing data".

## Auto-refund limit

The setting is `autoRefundLimitPercent` on the Admin Policy tab. It is a percent of the item's value, not an amount of money.

- New database default is 0.
- Null is not possible. The column is `NOT NULL`.
- Below 0 or above 100 is refused.
- Missing policy row: Java files nothing.
- No rounding. Java compares `amount * 100` with `item value * percent` in whole numbers.
- `withinAutoRefundLimit` returns no for any percent of 0 or less, before arithmetic.

0 does not turn agent refunds off. The agent still files requests and a manager handles each one that passed the rules. Turning refunds off is the Phase 8 kill switch. 0 also does not send every request to a person: an unpaid order, someone else's order, a late request, or an amount over the cap is refused and creates no row.

Example for an item worth 5000 cents with `maxPartialPercent` at 50:

- Limit 0: 1000 manager, 1001 manager, 2501 refused, full return manager.
- Limit 20: 1000 automatic, 1001 manager, 2501 refused, full return manager.
- Limit 50: 1000 automatic, 1001 automatic, 2501 refused, full return manager.
- Limit 100: 1000 automatic, 1001 automatic, 2501 refused, full return automatic.

A full return is always 100 percent of the value. It is automatic only when the limit is exactly 100. A limit of 99 still sends every full return to a manager.

There is no money ceiling. At 20 percent, a 200000-cent TV allows an automatic 40000-cent refund.

Delete `FAKE_AUTO_REFUND_LIMIT_CENTS` and `fake_auto_refund_limit_cents()`. After this phase the chat must follow the admin percent.

If the limit is raised above 0, update the customer terms on the Policy tab. They currently say a manager or admin reviews every refund.

## Stand-in token

Every refund call in Phase 7 carries a real signed 5-minute JWT with role `AGENT`. Phase 8 changes only who signs it.

Put minting in one function that takes the customer's verified token and returns the `AGENT` token. Phase 8 replaces the inside of that function.

Claims:

- `sub`: customer email, copied from their token. Java looks the user up by this. With no `sub`, Java answers 401.
- `userId`: customer id, copied from their token. Java compares it with the user it found.
- `role`: `AGENT`.
- `aud`: `refund-mcp`.
- `iat` and `exp`: now, and now plus 5 minutes.

Copy the values from the token `bind_customer` has verified. Never take them from the chat message or the proposal. Keep the new token in a local variable, not graph state, because state is traced to Langfuse.

The token travels in the child environment, then as the `Authorization` header to Java. It is never a tool argument.

`token_check.py` and Java both verify signature, expiry, audience, role, and customer. `token_check` refuses a missing, expired, wrongly signed, or wrong-audience token, and role `CUSTOMER`.

Known gap: to sign the token, the agent must hold `JWT_SECRET`, the same secret that signs every shop token. A hacked agent could sign itself an `ADMIN` token. `mcp-refund` has the same power, because HS256 uses one key to check and to sign. This is acceptable only on this machine. Phase 7 should not go to production. Phase 8 makes Java the issuer. The risk is fully gone only when Python no longer holds the signing secret. That needs a key pair for both the login JWT and the `AGENT` token, in Phase 8. Changing only the `AGENT` token would not close the gap, because the agent would still hold `JWT_SECRET` to check customer logins.

## mcp-refund

New files:

- `mcp-refund/app/server.py`: one tool, stdio, strict arguments.
- `mcp-refund/app/token_check.py`: signature, expiry, audience, role, customer.
- `mcp-refund/app/java_client.py`: posts the refund with the same token.

Rules:

- No port. Not a long-running website.
- Never `print()`. Standard output carries the protocol. Log to stderr. Never log the token or the environment.
- Do not load the repo `.env`. That would hand the child the OpenAI and Langfuse keys.
- The child does not inherit the parent environment. The SDK passes only a few safe variables such as `PATH` and `HOME`.
- Pass `AGENT_TOKEN`, `JWT_SECRET`, and `JAVA_API_BASE_URL` yourself.
- Do not pass `AGENT_RECORDER_KEY` to `mcp-refund`.
- Run the child with the agent's own Python.
- Add `mcp` to `agent/requirements.txt` with an exact version. Confirm it installs on the current 3.14 venv first. The V5.0 note tested SDK 2.4.1 on Python 3.13.
- Use the SDK low-level `Server` class, not the simple `@tool` decorator. The simple decorator silently ignores extra arguments.
- Describe arguments with a Pydantic model set to `extra="forbid"`. Publish that model's schema. Validate the raw arguments against it. An extra `customerId` must be refused with an error, not ignored.
- Allowed tool fields: order id, optional line id, optional amount, reason. Token and customer id are not arguments.

## refund_client and the pin

New files:

- `agent/mcp_client/refund_client.py`
- `agent/mcp_client/tool_pin.json`

Client life:

1. Describe the program: this Python, `-m app.server`, folder `mcp-refund/`, env with the three variables.
2. Open the client. The SDK starts the child and says hello.
3. List tools. Compare with the pin. Stop if different.
4. Call the tool only if the pin matched.
5. Leave the block. The SDK closes the pipe and the process ends.

One process per refund. A shared long-running server would keep the first customer's token and file the next customer's refund under the wrong name.

Allowlist: exactly one tool, named `file_refund_request`. More, fewer, or a different name stops the refund.

Pin: SHA-256 of name, description, and input schema. Write the JSON in one fixed form before hashing, with sorted keys. The allowlist would not notice a changed description or a new field under the same name. The pin does. A library upgrade can change the hash. When that happens, read the difference and update the pin by hand. Never update it automatically. The pin does not prove the code behind the tool is unchanged. Java's checks cover that.

The client is async and the graph is not. `/chat` stays a normal `def`, so `file_refund` can call the async client with `asyncio.run`. That would fail if `/chat` later became `async def`.

The client always returns a typed result, success or error kind. It does not raise. If a node raises, `/chat` returns 503, the session is not saved, and no flight record is built.

## When something goes wrong

`file_refund` catches the typed result. `explain_result` words it. The chat must not turn into a 503.

- Pin or allowlist mismatch, or token refused in `mcp-refund`: `blocked_by` is `tool_constraint`. Customer hears the refund could not be filed, and is offered a person.
- Java 400, 403, or 404: `blocked_by` is `backend_policy`. Customer hears it could not be filed, with Java's reason only when that is safe to show.
- Java 409: `blocked_by` is `backend_policy`. Customer hears this order already has a refund, or one is waiting.
- Java 401: `blocked_by` is `backend_policy`. Customer hears the refund could not be filed, and is offered a person.
- Timeout, or the child process died: leave `blocked_by` empty. Customer hears "I could not confirm whether it was filed." Do not say it failed. Java may have finished the refund just before the connection broke. Do not retry automatically. If the customer tries again, an approved order is no longer `PAID`, and the database allows only one active refund request per order.

In the flight record, `file_refund` adds its call to `tool_calls` with order, line, amount, and reason, and now fills in the HTTP status. `refund` holds Java's response. The token appears in neither.

A refund Java refuses rolls back and leaves no audit row. A token refused inside `mcp-refund` never reaches Java. Both are visible in the saved flight record through `blocked_by`. If the record and Java's refund row disagree, trust Java.

## Audit trail

Four records, different authors:

- `refund_requests`: Java. What was asked, for whom, and its status.
- `audit_logs`: Java. Who did what, and when.
- `ledger_entries`: Java. Money that moved. No row for a pending refund.
- `agent_turns`: Java stores it, the agent wrote the contents. Already built in 7a.

New audit actions, constants in `AuditService`, no migration:

- Agent refund approved automatically: `REFUND_AUTO_APPROVED`. Actor is the customer's user. Role `AGENT`.
- Agent refund waiting: `REFUND_REQUESTED`. Actor is the customer's user. Role `AGENT`.
- Manager approves it: `REFUND_APPROVED`. Already exists.
- Manager rejects it: `REFUND_REJECTED`. Already exists.

There is no agent user. The actor column points at `users`, and `requested_by_user_id` cannot be empty. Read an `AGENT` row as "the agent, acting for this customer". Detail holds the order id, the amount, and the limit percent at that moment.

Write the audit row in the same transaction as the refund. A refused attempt writes no audit row.

## Files touched

New:

- `mcp-refund/app/server.py`
- `mcp-refund/app/token_check.py`
- `mcp-refund/app/java_client.py`
- `agent/mcp_client/refund_client.py`
- `agent/mcp_client/tool_pin.json`
- One small agent module for the stand-in token

Changed in the agent:

- `nodes/file_refund.py`: map the proposal and call the client
- `nodes/explain_result.py`: real wording for each status and error
- `refund/checks.py`, `nodes/assistant.py`, and `state/`: whole-order marker and the one-item-out-of-several check
- `config.py`: remove the fake limit
- `requirements.txt`, `README.md`, and tests that expect "No real money moved"

Changed in Java:

- `JwtService` and `JwtAuthenticationFilter`: audience and customer check for `AGENT`
- `SecurityConfig`: the agent refund path
- `RefundRequestController` and `RefundRequestService`: the agent path
- `AuditService`: two action names
- Tests for all of these

Do not rebuild Phase 7a. Do not pass the recorder key to `mcp-refund`.

## Docs

Write `docs/CartGenie shopping assistant Phase 7 rest plan.md` with this full plan, including every scenario, limit row, token claim, and failure case.

## Tests

Use a new paid order for each refund case. After one refund the order is no longer `PAID`, or it has a request waiting.

Java:

1. Limit 0: a small valid refund becomes `PENDING_APPROVAL`. No ledger row. Order stays `PAID`. A full return does the same.
2. Limit 20 on a 5000-cent line: 1000 is `AUTO_APPROVED` and 1001 is `PENDING_APPROVAL`. A full return is also `PENDING_APPROVAL`.
3. Limit 50: 1000 and 1001 are automatic. 2501 is refused.
4. Limit 100: a full return is automatic. 2501 is still refused.
5. Amount above `maxPartialPercent`, and amount above the line price, are refused with no refund row.
6. Partial refunds turned off: a partial is refused.
7. Outside the refund window: refused.
8. Unpaid, cancelled, or already refunded order: refused.
9. Another customer's order returns 404.
10. An `AGENT` token with no audience, the wrong audience, or a `userId` that does not match `sub` is refused.
11. An `AGENT` token cannot list, approve, or reject.
12. A staff refund still becomes `APPROVED` at once. A normal customer login still works.
13. Each filed refund has exactly one audit row with role `AGENT`. Approving a waiting one adds a second row, with the manager as actor.
14. A refused agent attempt writes no refund row and no audit row.

Token and MCP:

15. `token_check` refuses a missing, expired, wrongly signed, or wrong-audience token, and role `CUSTOMER`.
16. The Inspector lists exactly one tool.
17. A call with an extra `customerId` is refused with an error, not ignored.
18. Changing one word of the description, or adding a second tool, stops the client before the call. The chat answers politely and does not return 503.
19. Two refunds for two customers create two processes and two rows with the right customers. Both processes are gone afterwards.
20. The child does not see `OPENAI_API_KEY` or `AGENT_RECORDER_KEY`.

Whole flow, including the scenario table:

21. One item, whole-order return: files once. With limit 0 it waits for a manager.
22. Several items, "return the whole order": files one request for the full total.
23. Several items, "return the mug": files nothing and offers whole-order return, partial refund, or a person.
24. Quantity 2, return one unit: files nothing and offers the same choices.
25. Partial refund on one item: files line and amount. Stock stays. Order becomes `PARTIALLY_REFUNDED` only after approval or auto-approve.
26. Partial refund on one item of a multi-item order: files that line. A later refund on the other item is refused with a clear message.
27. Money back on several items of one order: files nothing and hands off.
28. Two paid orders: finish the first refund, then the second. Two confirmations, two processes, two rows.
29. Stop Java, then confirm a refund. The reply does not claim success or failure it cannot know.
30. Confirm the same refund twice. There is only one refund row.
31. Search the saved flight records, both processes' logs, and the tool arguments for `eyJ`. Nothing is found.
32. A refund stopped by the pin, and one refused by Java, each have a record with the right `blocked_by`.
33. In the browser, confirm a small refund with the limit at 0 and see it waiting on the staff Refunds page.

Set the limit back to 0 when finished.

## Out of scope

- Phase 8: Java issuing the `AGENT` token, the key pair, the kill switch, and the audit hash chain
- Phase 8a: `AGENT_TURN` audit row, hash check, `turn_id` on refunds, deletion rule
- Returning one item out of several, or refunding several items in one request
- Audit rows for refused attempts
- Any change to how staff refunds work
- Rebuilding Phase 7a

## Exit check

- Which process is the MCP client, and which is the server? Who starts whom, and when does each end?
- What changes about the token in Phase 8, and what stays the same?
- Why does the token need the customer's email as `sub`?
- Why is it a risk that the agent holds `JWT_SECRET`, and why would a key pair for only the `AGENT` token not fix it?
- What does Java do with a line and no amount, and why must the agent not guess?
- With the limit at 0, which agent requests reach a manager and which do not?
- Why does a limit of 99 still send every full return to a manager?
- What attack does pinning stop that the allowlist does not, and what does pinning not stop?
- Which records come from Java and which from the agent? If they disagree, which do you trust?
- After a timeout, why must the chat not say that the refund failed?
