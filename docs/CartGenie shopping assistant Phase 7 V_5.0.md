# Phase 7: Refund over MCP with a stand-in JWT (updated)

Reviewed against the CartGenie code on 2026-12-27, and extended the same day with refund scenarios and a saved flight record. This replaces the earlier Phase 7 plan. The goal: a refund the customer confirmed is filed by Java, and the agent can reach that write only through a small `mcp-refund` child process that offers one pinned tool. Every signed-in chat turn also leaves a flight record in Java.

Ports: Java **8095**, agent **8090**, React **5174**, Postgres **5436**.

## The four answers first

1. **What are the MCP client and server?** The server is a small Python program, `mcp-refund`, that offers one tool, `file_refund_request`. The client is code inside your agent, `refund_client.py`, that starts that program, asks it to run the tool, and reads the result. Neither exists yet. You build both in this phase.
2. **Does the agent call without a token until Phase 8?** No. Every refund call in Phase 7 carries a real, signed, 5-minute JWT with role `AGENT`. What changes in Phase 8 is only **who signs it**: the agent signs it in Phase 7, and Java signs it in Phase 8.
3. **Does an auto-refund limit of 0 send every agent refund to a person?** Yes, every agent refund that passes Java's rules becomes `PENDING_APPROVAL` and no money moves. A request that breaks a rule is refused outright and never reaches the manager. This becomes true once you connect Java's existing limit check to the new agent path. Today nothing calls it.
4. **Is there an audit trail in Phase 7?** Yes. Java writes an audit row for every refund it files, in the same transaction as the refund. The agent's own flight record is now saved in Java in this phase too, in a new `agent_turns` table. Phase 8 makes the audit rows tamper-evident, and Phase 8a ties the two together.

## What changed from the earlier plan

These came from reading the code. The first five would stop the phase from working or give a wrong result.

| # | Earlier plan | What the code does | Correction |
| --- | --- | --- | --- |
| 1 | The token holds role, audience, customer id and expiry | Java's `JwtAuthenticationFilter` finds the user by the token's `sub`, which is the **email**. With no `sub`, Java answers 401 | Copy `sub` and `userId` from the verified customer token |
| 2 | Java "checks it again" | Java checks signature, expiry and email. It never looks at the audience, and never compares `userId` with the user it loaded | Add both checks for `AGENT` tokens |
| 3 | The tool arguments go straight to Java | Java requires `orderItemId` and `amountCents` **together or not at all**. The agent often has only one of them | Add the mapping step below |
| 4 | An extra `customerId` is rejected by the schema | The current Python MCP SDK **silently ignores** extra arguments when you use the simple `@tool` decorator | Forbid extra fields yourself, as described below |
| 5 | A pin failure "returns an error" and is also recorded in `blocked_by` | If a node raises, `/chat` returns 503, the session is not saved, and no flight record is built | Return a typed error from the client; do not raise |
| 6 | The audit row records "the agent as actor" | There is no agent user. The actor column points at `users`, and `requested_by_user_id` cannot be empty | Actor is the customer's user, with role `AGENT` |
| 7 | `AUTO_APPROVED` leaves `decided_by` empty | Correct, but the database also requires `decided_at` to be **filled** for that status | Set `decided_at`, leave `decided_by` empty |
| 8 | Build Phase 6a first | The 6a code is there, but the line that prints the record in `agent/app/main.py` (line 182) is commented out | Leave it off. Save the record in Java instead, as described in "Save the flight record" |
| 9 | A whole-order return is just "no line and no amount" | For an order with several items, the agent answers that with "Which product?" and never files it | Add an explicit whole-order marker to the proposal |

## Words you need

**MCP** is a standard way for a program to offer tools and for another program to call them. The messages are JSON.

**MCP server: `mcp-refund`.** "Server" is misleading here. It is not a website, has no port, and does not run all the time. It is an ordinary Python script that waits for messages on its standard input and answers on its standard output. It answers two questions: "what tools do you have?" and "please run this tool". Its tool makes one HTTP call to Java. It has no database access and makes no refund decisions.

**MCP client: `agent/mcp_client/refund_client.py`.** This is a library object inside the agent process. You create it, use it for one refund, and close it. It launches the server as a child process and holds both ends of the pipe.

**Stdio** is that pipe. The client writes to the child's standard input and reads its standard output.

**Java stays the authority.** The LLM proposes, the agent checks, MCP carries, and Java decides. If everything in Python were wrong or hacked, Java's rules would still have to hold.

### Why put MCP in the middle?

The agent could call Java directly. The MCP step gives you a narrow doorway: one tool, four allowed fields, a fixed description, and a token that lives only in a short-lived process. The rest of the agent never handles a refund endpoint. It also gives Phase 10 one object to hand to the Refund agent and to nobody else.

The LLM does **not** call the MCP tool. In your graph it only fills in a refund proposal. The `file_refund` node, which is plain code, calls the client after the customer confirms.

## End-to-end flow

```mermaid
sequenceDiagram
  participant B as React
  participant A as Agent graph
  participant C as refund_client in the agent
  participant M as mcp-refund child process
  participant J as Java
  participant D as Postgres
  B->>A: POST /chat with customer JWT
  A->>A: Phase 6 checks and customer confirmation
  A->>A: Sign 5-minute AGENT JWT
  A->>C: file refund
  C->>M: Start process, token in its environment
  C->>M: List tools
  M-->>C: One tool
  C->>C: Compare with the pin
  C->>M: Call file_refund_request
  M->>M: token_check
  M->>J: POST refund-requests with AGENT JWT
  J->>J: Token, ownership, rules, limit
  J->>D: Refund row, audit row, money if auto-approved
  J-->>M: Status, id, amount
  M-->>C: Tool result
  C->>M: Close, process exits
  C-->>A: Typed result
  A-->>B: Reply text
```

Here is the same thing for one customer. Ana bought a mug for 5000 cents and wants 1000 cents back because it is chipped.

1. Ana explains the problem. The LLM produces a proposal. The assistant restates it and waits. Nothing is filed.
2. Ana says "yes" in a later message. `route_after_assistant` runs `validate_proposal`, then sends the turn to `file_refund`.
3. `file_refund` turns the proposal into the exact fields Java accepts.
4. Agent code signs an `AGENT` token for Ana.
5. The client starts a new `mcp-refund` process with that token in its environment.
6. The client asks for the tool list and compares it with `tool_pin.json`. Any difference stops here.
7. The client calls the tool with the order, line, amount and reason. There is no token and no customer id in the arguments.
8. `token_check.py` checks the token. The server then posts to Java with it as the `Authorization` header.
9. Java checks the token, that the order is Ana's, the refund rules, and the auto-refund limit. With the limit at 0 it saves `PENDING_APPROVAL`. With the limit at 20 it saves `AUTO_APPROVED` and moves the money.
10. The result travels back, the child process exits, and `explain_result` tells Ana what happened.

## How the MCP client is created

Creating the client takes three pieces of information: which program to run, in which folder, and with which environment variables. In the Python SDK (2.4.1 when this was reviewed) the first object is `StdioServerParameters`, and it is passed to `Client`. The life of a client looks like this:

```text
describe the program   command = this Python, args = -m app.server, folder = mcp-refund/
                       env = AGENT_TOKEN, JWT_SECRET, JAVA_API_BASE_URL
open the client        the SDK starts the child process and says hello
list tools             compare with the pin; stop if different
call the tool          only if the pin matched
leave the block        the SDK closes the pipe and the process ends
```

Four things to know before you write it:

- **The child does not inherit your environment.** The SDK passes on only a few safe variables, such as `PATH` and `HOME`. In a test, the parent's `JWT_SECRET` and `OPENAI_API_KEY` were not visible in the child. So you must pass the three variables above yourself. Do not load the repo's `.env` in `mcp-refund`, because that would hand it your OpenAI and Langfuse keys.
- **The client is async and your graph is not.** `/chat` and all nodes are ordinary functions. Because FastAPI runs an ordinary `def` endpoint in a worker thread, `file_refund` can call the async client with `asyncio.run(...)`. That would fail if `/chat` were later changed to `async def`.
- **`mcp-refund` must never `print()`.** Standard output carries the protocol. Send log lines to standard error, and never log the token or the environment.
- **Add the `mcp` package** to `agent/requirements.txt` with an exact version. The simplest setup is to run the child with the agent's own Python, so both use the same version. That test used Python 3.13; your venv is 3.14, so confirm it installs there first.

**One process per refund.** A process's environment is fixed when it starts. A shared, long-running server would keep the first customer's token and file the next customer's refund under the wrong name.

## The token: Phase 7 compared with Phase 8

| | Phase 7, stand-in | Phase 8, real exchange |
| --- | --- | --- |
| Is there a token? | Yes | Yes |
| Who signs it? | Agent code, using `JWT_SECRET` | Java, after checking the customer's JWT |
| What is in it? | Role `AGENT`, audience `refund-mcp`, customer, about 5 minutes | The same |
| How does it travel? | Child environment, then `Authorization` header to Java | The same |
| What do `token_check.py` and Java verify? | Signature, expiry, audience, role, customer | The same, plus the kill switch in Java |
| Which code changes? | | Only the function that obtains the token |

"Stand-in" means the token was issued by the wrong party. It does not mean a missing or fake check.

**The claims.** Put the minting in one function that takes the customer's verified token and returns the `AGENT` token. Phase 8 replaces the inside of that function.

| Claim | Value | Why |
| --- | --- | --- |
| `sub` | The customer's email, copied from their token | Java looks the user up by this |
| `userId` | The customer id, copied from their token | Java compares it with the user it found |
| `role` | `AGENT` | Java's filter takes the role from the token |
| `aud` | `refund-mcp` | Says what the token is for |
| `iat`, `exp` | Now, and now plus 5 minutes | Limits the damage if it leaks |

Copy the values from the token `bind_customer` has verified. Never take them from the chat message or the proposal. Keep the new token in a local variable, not in graph state, because state is traced to Langfuse.

**The known gap.** To sign the token, the agent must hold `JWT_SECRET`, the same secret that signs every shop token. A hacked agent could therefore sign itself an `ADMIN` token. `mcp-refund` has the same power, because with this kind of signature (HS256) the key that checks is also the key that signs. This is acceptable on your own machine and is the reason Phase 7 should not go to production. Phase 8 makes Java the proper issuer, but the risk is fully gone only when Python no longer holds the signing secret. That needs a public and private key pair, explained next.

### The key pair must cover the main login JWT too

Today **both** tokens use one shared secret. `JwtService` signs the login JWT with `JWT_SECRET`, and the agent's `bind_customer` checks it with the same value. There is no key pair anywhere in the project.

With a shared secret, whoever can check a token can also create one. With a key pair (RS256), the **private key signs** and the **public key only checks**. Java keeps the private key. The agent and `mcp-refund` get the public key, which is safe to hand out because it cannot sign anything.

Changing only the `AGENT` token would not close the gap. The agent would still hold `JWT_SECRET` to check customer logins, so a hacked agent could still sign itself an `ADMIN` login. Move both tokens together, in Phase 8:

| | Phase 7 | Phase 8 |
| --- | --- | --- |
| Login JWT | Java signs with the shared secret | Java signs with the private key |
| `AGENT` token | Agent signs with the shared secret | Java signs with the private key |
| What Python holds | The secret, so it can sign anything | The public key, so it can only check |

It has to wait for Phase 8 because in Phase 7 the agent still signs the stand-in itself. The change touches `JwtService` and its settings, `bind_customer`, `token_check.py`, and the test helpers that sign tokens. PyJWT also needs the `cryptography` package for RS256. Both Python checks must accept only RS256. Login tokens issued before the switch stop working, but refresh tokens are random strings stored in the database, not JWTs, so a signed-in customer can refresh and carry on.

## Turn the proposal into what Java accepts

Java understands exactly two kinds of refund:

- **Whole order:** no line and no amount. All the money goes back and all the stock is restored.
- **Part of the money for one line:** a line and an amount. The customer keeps the item, and no stock is restored.

A line without an amount, or an amount without a line, gets a 400 error. The agent's own checks are looser, so two things go wrong today. Both were confirmed by running `refund/checks.py` on its own with sample orders.

Take one order with a mug at 5,000 cents and a TV at 200,000 cents:

| The customer says | Today's agent | Why it is wrong |
| --- | --- | --- |
| "Return the mug" | Accepts it, with a refund amount of **205,000** | It drops the line and uses the order total. The customer would be refunded for the TV as well |
| "Return the whole order" | Asks "Which product on that order should I refund?" | It insists on a line, so a correct request never gets through |

**Fix both with one explicit marker.** Add a field to the proposal that says which kind of refund this is, for example `whole_order: true`. The code must never guess it from a missing amount. `normalize_proposal` and `merge_proposal` copy a fixed list of fields, so add it there too or it will silently disappear.

| Proposal holds | What `file_refund` sends |
| --- | --- |
| Whole order | No line, no amount |
| Line and amount | Both, unchanged |
| Amount only, and the order has one line | The amount, plus that line's id |
| Line only, one line on the order, quantity 1 | No line, no amount. This is the whole order |
| Line only, in any other case | **Nothing is filed.** Explain the choices below |

**What the agent says in that last case.** Java cannot take back one item out of several, or one unit out of a quantity of two. So the agent offers what is possible: return the whole order, keep the mug and get part of its price back, or talk to a person. Put this check in `validate_refund_facts`, so that it runs before the customer is asked to confirm.

Because real money is now involved, let code write the facts in the confirmation, such as "whole order, 2 items, 205,000 cents". After filing, tell the customer the amount from Java's response, not the one from the proposal.

## Refund scenarios

**How to read the Support column**

- **Phase 7:** staff can do this in Java today. This phase adds the agent's way to do it.
- **Not supported:** nobody can do it as described, in the agent or in Java.

"Limit" is `autoRefundLimitPercent`. "Partial cap" is `maxPartialPercent`, 50 by default, and applies only to the agent. The kill switch column describes Phase 8, with the switch turned off.

### Complete returns

| Scenario | Support | What the agent does | What Java does | What a manager or admin does | Limit impact | Future kill switch impact |
| --- | --- | --- | --- | --- | --- | --- |
| One order, one item | Phase 7 | Confirms, then files a whole-order return | Refunds the total, restores stock, sets the order to `REFUNDED` | Approves or rejects if it is waiting. Can also file it directly | 0 to 99: manager. 100: automatic | Agent files nothing and hands off. Staff can still file |
| One order, several items, all returned | Phase 7, needs the whole-order marker | Confirms every item and the total, then files once | Refunds the total, restores stock for every line, sets `REFUNDED` | Same as above, with one decision for the whole order | Compared with the order total. 0 to 99: manager. 100: automatic | Same as above |
| One order, several items, **one or some returned** | **Not supported** | Files nothing. Offers a whole-order return, a partial refund, or a person | Has no such operation | Workaround: refund up to the full price of **one** line, then correct the stock by hand in inventory | None, because nothing is filed | None for the agent. The staff workaround still works |
| One line with quantity 2, one unit returned | **Not supported** | Same as above | Has no quantity on a refund | Same workaround, for the price of one unit | None | Same as above |
| Several orders, one item each | Phase 7, one order at a time | Finishes one order, then starts the next. Each has its own confirmation and its own process | Creates one separate refund per order | Decides each request separately | Checked for each order. 0 to 99: manager. 100: automatic | Switching off midway stops the remaining ones. Refunds already filed stay |
| Several orders, several items each, all returned | Phase 7, one order at a time | Same as above, as a whole order each time | Same as above, with stock restored for every line | Same as above | Same as above | Same as above |

### Partial refunds, where the customer keeps the item

| Scenario | Support | What the agent does | What Java does | What a manager or admin does | Limit impact | Future kill switch impact |
| --- | --- | --- | --- | --- | --- | --- |
| One order, one item | Phase 7 | Confirms the item and amount, then files line and amount | Checks the partial cap, refunds the amount, leaves stock alone, sets `PARTIALLY_REFUNDED` | Approves or rejects if it is waiting. Can file directly up to the full line price | 0: manager. Otherwise automatic when the amount is within the limit percent of that line | Agent files nothing and hands off. Staff can still file |
| One order, several items, money back on **one** | Phase 7 | Same, after making sure which item | Same. Afterwards **no other refund is possible on this order** | Same | Compared with that line's price, not the order total | Same as above |
| One order, several items, money back on **several** | **Not supported** | Files nothing. Explains that only one item per order can be refunded and hands off to a person | Accepts one line per request and one active refund per order | Has the same limit in Java. Can refund one line only | None, because nothing is filed | None for the agent |
| Several orders, one item each | Phase 7, one order at a time | One confirmation and one filing per order | One partial refund per order | Decides each separately | Checked for each line separately | Switching off midway stops the remaining ones. Refunds already filed stay |
| Several orders, several items each | One item per order: Phase 7. More than one: **not supported** | Files one item per order, or hands off | Same limit for every order | Same limit | Checked for each line separately | Same as above |

### Rules behind the tables

- **One refund per order, ever,** unless the first request was rejected. After a full or partial refund the order is no longer `PAID`, so a second one is refused. This applies to staff too. Tell the customer this before they confirm a partial refund on an order with several items.
- **Waiting requests block the order.** Staff must approve or reject the waiting request before filing a different refund. They cannot change its amount.
- **The limit is checked per request, with no daily or per-customer total.** Five orders can produce five automatic refunds. That is another reason to keep it at 0 for now.
- **The kill switch does not freeze the queue.** Requests already waiting can still be approved or rejected.
- **A "return" here is only bookkeeping.** Stock goes up as soon as the refund is approved. Nothing in the project waits for the parcel to arrive or checks its condition. With the limit below 100, the manager's approval is the place to make that check.

**If you want several items in one refund later,** treat it as its own phase. It needs a table of refund lines with a line, quantity, amount and "is it coming back" for each, a Java request that accepts a list, stock restored per line, a way to refund an order more than once, and new screens for staff. It is a change to the shop itself, not to the agent, so it should not be mixed into Phase 7.

## Java path this phase adds

Use the existing address, `POST /api/v1/orders/{id}/refund-requests`, with a separate service method for the agent. Do not loosen the staff method, because it always approves and moves money.

**Three doors need to open for `AGENT`**, or you will get 403 and wonder why:

1. The rule for this path in `SecurityConfig`.
2. The `@PreAuthorize` on the controller method.
3. `requireStaff()` in the service. Leave this on the staff path and send `AGENT` callers to the new method.

Do not open list, approve or reject to `AGENT`.

**The order of checks on the agent path:**

1. The token has role `AGENT`, audience `refund-mcp`, and a `userId` that matches the loaded user. Apply this only to `AGENT` tokens, because customer and staff tokens have no audience.
2. Lock the order. If it does not belong to this customer, answer 404, as the other order endpoints do.
3. The order is `PAID`, and it has no refund request already waiting.
4. The reason, the line and the amount are valid, using the checks that already exist.
5. The window and partial rules hold: call `assertAgentRefundAllowed`. It is already written and tested, but nothing calls it yet.
6. Ask `withinAutoRefundLimit`. It is also written and tested, and also not called yet.
7. Save the result:

| | `AUTO_APPROVED` | `PENDING_APPROVAL` |
| --- | --- | --- |
| Money and stock | `applyRefund` runs | Nothing moves |
| `requested_by_user_id` and `on_behalf_of_user_id` | Customer | Customer |
| `requested_by_role` | `AGENT` | `AGENT` |
| `decided_by_user_id` | Empty | Empty |
| `decided_at` | **Now** | **Empty** |
| Order status | `REFUNDED` or `PARTIALLY_REFUNDED` | Stays `PAID` |

The database enforces the two "decided" rows, so a mistake there shows up as a 409. **The refund path needs no migration.** The role, statuses and percent columns are already in the schema.

## What the auto-refund limit really does

The setting is `autoRefundLimitPercent` in the `refund_policy` table. An admin changes it on the Admin page's Policy tab. It is a **percent of the item's value**, not an amount of money.

**What 0 means.** `withinAutoRefundLimit` returns "no" for any percent of 0 or less, before doing any arithmetic. So once the agent path uses it, 0 means nothing is auto-approved. The Admin page already describes it that way.

| Case | What happens |
| --- | --- |
| New database | The default is 0 |
| Null | Not possible. The column is `NOT NULL`, and leaving the field out of an update keeps the old value |
| Below 0 or above 100 | Refused by the request check, the service and the database |
| Policy row missing | Java returns an error and files nothing. This is the safe direction |
| Rounding | None. Java compares `amount × 100` with `item value × percent` in whole numbers |

**0 does not turn agent refunds off.** The agent still files requests and a manager must handle each one. Turning them off is the Phase 8 kill switch. Also, 0 does not mean "everything goes to a person": an unpaid order, someone else's order, a late request or an amount over the cap is refused and creates no row for the manager.

**Example, for an item worth 5000 cents with `maxPartialPercent` at 50:**

| Limit | 1000 back | 1001 back | 2501 back | Full return |
| --- | --- | --- | --- | --- |
| 0 | Manager | Manager | Refused | Manager |
| 20 | Automatic | Manager | Refused | Manager |
| 50 | Automatic | Automatic | Refused | Manager |
| 100 | Automatic | Automatic | Refused | **Automatic** |

Two consequences are easy to miss:

- **A full return is always 100 percent of the value.** It is automatic only when the limit is exactly 100.
- **There is no money ceiling.** At 20 percent, a 200,000-cent TV allows an automatic 40,000-cent refund. Keep the limit at 0 until every test below passes.

**The fake behaves differently from Java.** Today `file_refund` ignores the admin's setting. It uses `FAKE_AUTO_REFUND_LIMIT_CENTS`, which defaults to 2000 cents, and setting that to 0 gives you 2000 again. So the chat can say `AUTO_APPROVED` now even though the admin limit is 0. Delete this setting and its function in this phase.

To see your current value, open the Policy tab, or run `SELECT auto_refund_limit_percent FROM refund_policy;`. The live database was not checked in this review.

## Audit trail

Four records are involved. They have different authors, which is what makes them useful.

| Record | Written by | In Phase 7 |
| --- | --- | --- |
| `refund_requests` | Java | What was asked, for whom, and its status |
| `audit_logs` | Java | Who did what, and when |
| `ledger_entries` | Java | Money that moved. No row for a pending refund |
| `agent_turns` (new) | Java stores it, but the **agent wrote the contents** | What the agent saw, decided and called |

**What Java writes to `audit_logs`:**

| Event | Action | Actor | Role |
| --- | --- | --- | --- |
| Agent refund approved automatically | `REFUND_AUTO_APPROVED` (new) | Customer's user | `AGENT` |
| Agent refund waiting | `REFUND_REQUESTED` (new) | Customer's user | `AGENT` |
| Manager approves it | `REFUND_APPROVED` (exists) | Manager | `STORE_MANAGER` or `ADMIN` |
| Manager rejects it | `REFUND_REJECTED` (exists) | Manager | `STORE_MANAGER` or `ADMIN` |

The two new names are constants in `AuditService`. The action column has no fixed list, so they need no migration. Read an `AGENT` row as "the agent, acting for this customer". In the detail, put the order id, the amount and the limit percent at that moment. The percent explains later why a refund was automatic, even if an admin has changed it since.

Write the audit row inside the same transaction as the refund, as the staff path does. Then you can never have a refund without its audit row, or the reverse. A database trigger already blocks editing or deleting audit rows. An admin reads them on the Audit tab.

**Refused attempts.** A refund that Java refuses rolls back and leaves no audit row, and a token refused inside `mcp-refund` never reaches Java. Both are now visible in the saved flight record, through `blocked_by`. If the two sources ever disagree about a refund, trust Java's row: the flight record is the agent's own story.

## Save the flight record

This was planned for Phase 8a. Bringing it forward makes sense: Phase 7 is where the agent first moves real money and starts a second process, so this is when you most need to see what happened. It does not depend on MCP or on refunds, so build it first and use it while debugging the rest. The commented-out print line in `main.py` can go.

**How it works.** When the graph has finished and the reply is known, `main.py` sends the record to `POST /api/v1/agent-turns`. Java saves one row. There is no address for reading, changing or deleting records, so the agent can only add.

**The table, in a new migration `V014`:**

| Column | Why |
| --- | --- |
| `id` | Java's own key |
| `turn_id`, unique | The agent's id for this turn. Sending the same turn twice gives 409 |
| `customer_id`, `session_id`, `turn_time` | For finding a turn without opening the record |
| `record` | The full JSON, as **text** |
| `created_at` | When Java received it |

- **Text, not `JSONB`.** Postgres reorders `JSONB` keys. Phase 8a needs to hash exactly the bytes that were sent, and text keeps them.
- **Java's own `id` as the key, not `turn_id`.** Spring's `save()` on a row whose key already exists **updates** it. If the agent chose the key, it could overwrite an old record. With a separate key and a unique `turn_id`, a repeat is refused.
- **No insert-only trigger here.** The record holds customer messages and orders, so you must be able to delete it later.

### Its own service credential

The refund `AGENT` token is the wrong key for this. It exists only during a refund, while every turn needs a record. In Phase 8 the kill switch also stops Java issuing it, and a blocked turn is exactly the one you want recorded.

The simplest separate credential is a **long random service key**:

- Store it in `.env`, for example as `AGENT_RECORDER_KEY`. The agent sends it in its own header, and Java compares it with its configured value using a constant-time comparison.
- A small Java filter accepts it **only** for `POST /api/v1/agent-turns` and grants one permission, such as `AGENT_RECORDER`. It must not open any other address, and no customer, staff or `AGENT` token may use this one.
- If the key is not configured in Java, refuse every record. Do not fall back to a default value, as `JWT_SECRET` does today.
- Do not pass it to `mcp-refund`.

A second JWT would be awkward here: Java looks up a user by email for every JWT, and the agent has no user. It would also depend on the shared secret you are trying to retire.

### Things to get right

- **Saving must never break the chat.** Everything in `/chat` sits inside one `try` that turns any error into a 503. Give the save its own `try`, a short timeout of about 2 seconds, and a log line on failure that contains neither the record nor the key.
- **Skip turns with no signed-in customer.** Otherwise anyone could fill the table without logging in.
- **Set a size limit in Java.** `context` holds the full prompt, including the catalog, reviews and orders, so each record is large.
- **Clean it before sending.** Pass the record through the existing `mask_data` in `observability/tracing.py`, in case a token ever slips in.
- **Know the gap.** If the graph itself crashes, for example because the LLM is down, there is no result to record and that turn is missing.

**Until Phase 8a,** look at records with SQL, for example `SELECT turn_id, customer_id, created_at FROM agent_turns ORDER BY created_at DESC;`. To match a turn with its refund, use the refund id inside the record.

### What stays for later

| Phase | What it adds |
| --- | --- |
| 8 | The hash chain on `audit_logs`, the kill switch and its audit rows, and the key pair |
| 8a | One `AGENT_TURN` audit row per turn, holding the record's hash. The admin view of a record. `turn_id` stored on each refund. A rule for deleting old records |

The hash has to wait because it is only worth something once the audit rows are chained. Until then, someone with direct database access could change a record without being noticed.

## Pin, allowlist and strict arguments

**Allowlist: "which tools may exist?"** The client accepts exactly one tool, named `file_refund_request`. More, fewer or a different name stops the refund.

**Pin: "is it still the same tool?"** The client hashes the name, description and input schema with SHA-256 and compares it with `tool_pin.json`. The allowlist would not notice a changed description or a new field under the same name. The pin does. Write the JSON in one fixed form before hashing, with sorted keys, or the same tool can produce different hashes. Because the schema is generated by a library, a version upgrade can change the hash. When that happens, read the difference, then update the pin by hand. Never update it automatically.

The pin does not prove that the code behind the tool is unchanged. Someone could alter the program and keep the description. Java's checks cover that.

**Strict arguments.** With the simple `@tool` decorator, a call with an extra `customerId` succeeded in a test, and the extra field was dropped without any message. Nothing harmful got through, but your test would fail and an attack attempt would be hidden. Describe the arguments with a Pydantic model set to `extra="forbid"`, publish that model's schema, and validate the raw arguments against it. The SDK's low-level `Server` class makes this straightforward, and in the same test it refused the extra field.

## When something goes wrong

The client always **returns** a typed result, either a success (status, refund id, amount) or an error kind. `file_refund` catches it and `explain_result` words it. The chat should not turn into a 503.

| What happened | `blocked_by` | What the customer hears |
| --- | --- | --- |
| Pin or allowlist mismatch, or token refused in `mcp-refund` | `tool_constraint` | The refund could not be filed; offer a person |
| Java says 400, 403 or 404 | `backend_policy` | It could not be filed, with Java's reason only when that is safe to show |
| Java says 409 | `backend_policy` | This order already has a refund, or one is waiting |
| Java says 401 | `backend_policy` | The refund could not be filed; offer a person |
| Timeout, or the child process died | Leave empty | "I could not confirm whether it was filed." **Do not say it failed** |

The last row matters because Java may have finished the refund just before the connection broke. Do not retry automatically. If the customer tries again, they are protected from a double refund: an approved order is no longer `PAID`, and the database allows only one active refund request per order. A clear message from Java for "already waiting" is still better than today's general "Request conflicts with existing data".

In the flight record, `file_refund` keeps adding its call to `tool_calls` with order, line, amount and reason, and now fills in the HTTP status. `refund` holds Java's response. The token appears in neither.

## Files touched

**New**

- `mcp-refund/app/server.py`: one tool, stdio, strict arguments
- `mcp-refund/app/token_check.py`: signature, expiry, audience, role and customer
- `mcp-refund/app/java_client.py`: posts the refund with the same token
- `agent/mcp_client/refund_client.py`: starts one child per refund, checks the pin, calls the tool, returns a typed result
- `agent/mcp_client/tool_pin.json`
- One small agent module for the stand-in token
- One small agent module that sends the flight record
- Java: migration `V014`, and an entity, repository, service and controller for `agent_turns`
- Java: the service-key filter

**Changed in the agent**

- `nodes/file_refund.py`: maps the proposal and calls the client
- `nodes/explain_result.py`: real wording for each status and error
- `refund/checks.py`, `nodes/assistant.py` and `state/`: the whole-order marker and the "one item out of several" check
- `config.py`: remove the fake limit, add the recorder key
- `app/main.py`: send the flight record, and remove the commented-out print line
- `.env.example`: the name of the new key, with no value
- `requirements.txt`, `README.md`, and the tests that expect "No real money moved"

**Changed in Java**

- `JwtService` and `JwtAuthenticationFilter`: audience and customer check for `AGENT`
- `SecurityConfig`: the agent refund path and the record address
- `RefundRequestController`, `RefundRequestService`: the agent path
- `AuditService`: two action names
- Tests for all of these

If you raise the limit above 0, also update the customer terms on the Policy tab. They currently say that a manager or admin reviews every refund.

## Build it in this order

Each step can be tested before the next one, so a failure has only one possible cause.

1. **Save the flight record.** Table, address, service key, then the agent's send. Refunds are still fake, so nothing else can go wrong.
2. **Whole-order marker and checks in the agent.** Still with the fake refund.
3. **Java agent path.** Test with a token you sign in a unit test or paste into Postman. No Python involved.
4. **Token function and `token_check.py`.** Plain unit tests. No MCP involved.
5. **`mcp-refund` alone.** Use the MCP Inspector to list and call the tool.
6. **`refund_client.py` and the pin.** Call it from a test. No LLM involved.
7. **Connect `file_refund` and `explain_result`.** Then try it in the browser.

## Test it

Use a **new paid order for each case**. After one refund the order is no longer `PAID`, or it has a request waiting.

**Java**

1. With the limit at 0, a small valid refund becomes `PENDING_APPROVAL`. There is no ledger row and the order stays `PAID`. A full return does the same.
2. With the limit at 20 on a 5000-cent line, 1000 is `AUTO_APPROVED` and 1001 is `PENDING_APPROVAL`. A full return is also `PENDING_APPROVAL`.
3. An amount above `maxPartialPercent`, and an amount above the line price, are refused with no refund row.
4. Another customer's order returns 404.
5. An `AGENT` token with no audience, the wrong audience, or a `userId` that does not match `sub` is refused.
6. An `AGENT` token cannot list, approve or reject.
7. A staff refund still becomes `APPROVED` at once. A normal customer login still works.
8. Each filed refund has exactly one audit row with role `AGENT`. Approving a waiting one adds a second row, with the manager as actor.

**Token and MCP**

9. `token_check` refuses a missing, expired, wrongly signed or wrong-audience token, and role `CUSTOMER`.
10. The Inspector lists exactly one tool.
11. A call with an extra `customerId` is refused with an error, not ignored.
12. Changing one word of the description, or adding a second tool, stops the client before the call. The chat answers politely and does not return 503.
13. Two refunds for two customers create two processes and two rows with the right customers. Both processes are gone afterwards.

**Whole flow**

14. On an order with several items, "return the mug" files nothing and offers the alternatives. "Return the whole order" files one request for the full total.
15. Stop Java, then confirm a refund. The reply does not claim success or failure it cannot know.
16. Confirm the same refund twice. There is only one refund row.
17. After a partial refund on one item, a refund for a second item on that order is refused with a clear message.
18. Search the saved flight records, both processes' logs and the tool arguments for `eyJ`. Nothing is found.

**Flight record**

19. A product question creates one `agent_turns` row. A signed-out message creates none.
20. A refund stopped by the pin, and one refused by Java, each have a record with the right `blocked_by`.
21. A missing or wrong service key is refused. So are customer, admin and `AGENT` tokens on the same address.
22. The service key cannot file a refund, read orders or read the audit log.
23. Sending the same `turn_id` twice gives 409, and the first record is unchanged.
24. Stop only the record address, or use a wrong key in the agent. The chat still answers and the agent logs an error.

Set the limit back to 0 when you finish.

## Out of scope

- Java issuing the `AGENT` token, the key pair, the kill switch and the audit hash chain (Phase 8)
- The `AGENT_TURN` audit row, the admin view and `turn_id` on refunds (Phase 8a)
- Returning one item out of several, or refunding several items in one request
- Audit rows for refused attempts
- Any change to how staff refunds work

## Exit check

- Which process is the MCP client in, and which is the server? Who starts whom, and when does each one end?
- What exactly changes about the token in Phase 8, and what stays the same?
- Why does the token need the customer's email as `sub`?
- Why is it a risk that the agent holds `JWT_SECRET`, and why would a key pair for only the `AGENT` token not fix it?
- What does Java do with a line and no amount, and why must the agent not guess?
- Why can't the flight record use the `AGENT` token?
- Why is the record stored as text, and why is `turn_id` not the table's key?
- With the limit at 0, which agent requests reach a manager and which do not?
- Why does a limit of 99 still send every full return to a manager?
- What attack does pinning stop that the allowlist does not, and what does pinning not stop?
- Which records come from Java and which from the agent? If they disagree, which do you trust?
- After a timeout, why must the chat not say that the refund failed?

## Changes this implies for the overall phased plan

The overall plan has not been edited. To match this file it would need:

- **Phase 6a:** the record is collected, and saving replaces printing.
- **Phase 7:** add the `agent_turns` table, its address and the service key. Replace `auto_refund_limit_cents` with `autoRefundLimitPercent`.
- **Phase 8:** add the key pair for both tokens. The `AGENT` role migration listed there already exists as `V010`.
- **Phase 8a:** remove the table, the address and the credential. Keep the audit row with its hash, the admin view, `turn_id` on refunds and deletion.

## Sources

- CartGenie code: `RefundRequestService`, `RefundPolicyService`, `AuditService`, `SecurityConfig`, `JwtService`, `JwtAuthenticationFilter`, migrations `V001` to `V013`, and the `agent/` folder
- [MCP Python SDK: client over stdio](https://py.sdk.modelcontextprotocol.io/api/mcp/client/stdio/)
- [MCP Python SDK: client transports](https://py.sdk.modelcontextprotocol.io/client/transports/index.md)
- A small throwaway test of SDK 2.4.1 for environment passing, extra arguments and process exit. The refund flow itself has not been built or run.
- `agent/refund/checks.py`, run on its own with sample orders for the two whole-order cases
