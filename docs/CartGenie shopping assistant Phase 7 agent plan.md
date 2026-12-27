# Phase 7: Refund over MCP with a stand-in JWT

A confirmed refund that passes the Phase 6 checks is filed by Java. The agent reaches that write only through an `mcp-refund` child process on stdio. The child offers exactly one pinned tool. The fake refund and `FAKE_AUTO_REFUND_LIMIT_CENTS` go away. An `AUTO_APPROVED` result in this phase is a real money movement.

This phase follows [CartGenie shopping assistant phased learning plan_V4.0.md](CartGenie%20shopping%20assistant%20phased%20learning%20plan_V4.0.md) Phase 7, with one agreed change: the stand-in is a test-signed short-lived `AGENT` JWT, and Java gains the agent refund path so a small refund can be `AUTO_APPROVED`. Phase 8 adds the exchange that mints that token from the customer's JWT. The audit hash chain, kill switch, and saving the flight record stay later.

Java is **8095**. React is **5174**. The Shop Assistant page already shows the reply text. `POST /chat` still returns only `{ "reply": "..." }`. The browser never calls MCP or the refund endpoint.

**Build Phase 6a first.** The live graph is Phase 6 with the flight record: `bind_customer` → `load_shop_context` → `assistant`, then `handoff`, `file_refund` → `explain_result`, or END. [agent/nodes/file_refund.py](../agent/nodes/file_refund.py) is still a fake. It does not call Java or MCP. [agent/mcp_client/](../agent/mcp_client/) has no refund client yet. There is no `mcp-refund/` process. `POST /api/v1/orders/{id}/refund-requests` accepts only `STORE_MANAGER` or `ADMIN`, and that staff call always sets `APPROVED` and moves the money. The `AGENT` role exists. Java does not yet file an agent refund. The auto-refund limit is `autoRefundLimitPercent`, not the old cents column.

```mermaid
flowchart TD
  chat["POST /chat plus customer JWT"]
  validate["Phase 6 checks"]
  mint["Local helper signs stand-in AGENT JWT"]
  child["Start mcp-refund, token in env"]
  pin[Check tool pin]
  tool["file_refund_request"]
  tokenCheck[token_check]
  java["Java agent refund path"]
  explain[explain_result]
  chat --> validate
  validate --> mint
  mint --> child
  child --> pin
  pin --> tool
  tool --> tokenCheck
  tokenCheck --> java
  java --> explain
```

## What the stand-in is

Phase 7 calls Java with a short-lived JWT. It does not yet exchange the customer's access token for that JWT.

The stand-in is a JWT signed with the same `JWT_SECRET` as the shop. Its claims are role `AGENT`, audience `refund-mcp`, the customer id, and a short expiry, for example 5 minutes. Tests and a local helper mint it directly. `mcp-refund/app/token_check.py` reads it from the child process environment and checks signature, expiry, audience, and role. `mcp-refund` then sends that same token to Java as `Authorization: Bearer`.

The customer's 15-minute JWT stays in the agent for identity and shop reads. It is not placed in the MCP environment and it is not a tool argument. Phase 8 adds the missing exchange: the agent sends the customer JWT to Java, and Java returns this `AGENT` token. Phase 7 proves the pipe, the pin, and the Java agent refund rules.

A store-manager token is not the stand-in. Today's staff call always sets `APPROVED` and moves the money. That would hide the auto-refund check.

## Java path this phase adds

`POST /api/v1/orders/{id}/refund-requests` keeps the staff path. A new agent path accepts the stand-in:

- The order belongs to the customer id in the token.
- The order is `PAID`, inside the refund window, and the reason is at least 20 characters.
- A partial amount is within the line total and `maxPartialPercent`. Above that, Java rejects the request.
- At or under `autoRefundLimitPercent` of the item value, the row is `AUTO_APPROVED` and the money moves. `decided_by` stays empty. The audit row records the agent as actor and role `AGENT`.
- Above that percent, the row is `PENDING_APPROVAL` and no money moves. An `AGENT` token cannot approve or reject.
- A full return uses the order total as the item value for the auto-refund check. Max partial percent does not cap a full return.
- The auto-refund limit is a percent, as in [backend/src/main/java/com/cartgenie/service/RefundPolicyService.java](../backend/src/main/java/com/cartgenie/service/RefundPolicyService.java).

Staff refunds stay immediate `APPROVED` and do not use these limits. Do not edit an applied Flyway migration. The `AGENT` role and the percent columns are already in the schema.

## MCP path

`file_refund` stops using the fake limit. It calls only [agent/mcp_client/refund_client.py](../agent/mcp_client/refund_client.py). That client is the only code that knows about MCP, and its result stays typed: status, refund id, and amount.

Stdio has no `Authorization` header. The token travels in the child process environment. The model never sees it.

One refund, step by step:

1. The model proposes a refund, and code validates it.
2. Code in the agent, not the model, mints the stand-in JWT for the customer id from the customer token.
3. `refund_client.py` starts a new `mcp-refund` process and puts the token in that process's environment.
4. The client checks the tool pin, then calls `file_refund_request` with only `orderId`, optional `orderItemId`, optional `amountCents`, and `reason`.
5. `token_check.py` reads the token from the environment. No token, or a bad one, means every call is refused.
6. `mcp-refund` calls `POST /api/v1/orders/{id}/refund-requests` with that same token. Java checks it again, plus order ownership and the amount limits.
7. The process exits. The token dies with it.

**One process per refund.** The environment is fixed when a process starts. A shared long-running `mcp-refund` would keep the first customer's token. One process per refund, never shared between customers, prevents that. The process is gone after the call.

**Allowlist.** The server offers only `file_refund_request`. Both server and client reject any other name. The input schema has no customer id, role, URL, or token.

**Pinning.** Each time the client starts the refund server, before any tool call, it hashes the tool's name, description, and input schema with SHA-256 and compares that hash to [agent/mcp_client/tool_pin.json](../agent/mcp_client/tool_pin.json). A changed description, or an extra tool, refuses the call and the chat returns an error.

**Flight record.** `file_refund` still appends the tool call. The recorded arguments are the order id, optional line, amount, and reason. They contain no token. `refund` holds Java's response, not the old fake result. A pin failure or a refused token sets `blocked_by` to tool constraint. A Java rejection sets `blocked_by` to backend policy.

**Explain.** `explain_result` says the money moved when Java returns `AUTO_APPROVED`. It says the request is waiting for a store manager when Java returns `PENDING_APPROVAL`. It no longer says that no real money moved.

## Files touched

- `mcp-refund/app/server.py` — one tool, stdio, allowlist
- `mcp-refund/app/token_check.py` — environment token checks
- `mcp-refund/app/java_client.py` — posts the refund with the same token
- `agent/mcp_client/refund_client.py` — starts one child per refund, checks the pin, calls the tool
- `agent/mcp_client/tool_pin.json` — pinned name, description, and schema hash
- `agent/nodes/file_refund.py` — calls the client instead of the fake
- `agent/nodes/explain_result.py` — real `AUTO_APPROVED` and `PENDING_APPROVAL` sentences
- Java refund endpoint, security rule, and agent filing path
- Agent and Java tests for the stand-in, pin, schema, and refund status
- `agent/README.md` and `docs/shop_graph.png` if the graph picture changes

## Out of scope

- The Java endpoint that exchanges a customer JWT for the `AGENT` token (Phase 8)
- Audit hash chain, kill switch, and saving the flight record (Phases 8 and 8a)
- Letting the model see or choose the token
- Using a store-manager token as the stand-in
- Changing the staff refund path
- A listening port on `mcp-refund`

## Test it

The stand-in is easy to test because the test signs it. No token-exchange endpoint is required.

1. Start Postgres, Java on 8095, the agent on 8090, then React on 5174.
2. Run the MCP server alone with the MCP Inspector and confirm it lists exactly one tool.
3. Unit-test `token_check`: missing token, expired token, wrong signature, wrong audience, and role `CUSTOMER` are refused.
4. Start `mcp-refund` with no token in its environment. The tool call is refused.
5. Call the tool with an extra `customerId`. The schema rejects it.
6. Change one word of the tool description, or add a second tool. The client refuses before the call, and the chat returns an error.
7. Set `autoRefundLimitPercent` to 20. Confirm a refund of 20 percent of a paid line. The `refund_requests` row is `AUTO_APPROVED` and the money moves. Confirm a refund of 40 percent. The row is `PENDING_APPROVAL`, no money moves, and the store manager can see it. Confirm an amount above `maxPartialPercent`. Java rejects it.
8. Confirm an amount above the line price. Java rejects it, even if the model asked for it.
9. Run two refunds for two customers. Each row has its own customer id, and two child processes were started. Each process is gone after its call.
10. Search the flight record and the tool arguments for `eyJ`. Nothing is found.
11. `pytest` uses the stand-in helper and a fake or test Java client for the pin and schema cases, and the real refund endpoint for the status cases.

## Exit check

- Why stdio and not HTTP for this server?
- What attack does pinning stop that the allowlist does not?
- Why is the Phase 7 token a short-lived JWT, and why is it not yet minted from the customer's JWT?
- Why must the token travel in the child environment, and not as a tool argument?
- Why does each refund start its own `mcp-refund` process?
- Why is a store-manager token the wrong stand-in?
- What is the difference between a partial amount above `maxPartialPercent` and a partial amount above `autoRefundLimitPercent`?
