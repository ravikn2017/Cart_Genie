---
name: Shop assistant service
overview: Keep the Python shop assistant in the CartGenie repo and run it as its own process. The React app calls that process for chat. Refunds still go through the refund MCP server into the Java API.
todos:
  - id: agent-folder
    content: Add agent/ and mcp-refund/ in the CartGenie repo. The agent listens on 8090. The refund MCP server is a child process on stdio, with the short-lived AGENT token checks.
    status: pending
  - id: frontend-assistant
    content: Add the React assistant page that calls only the agent chat endpoint with the customer JWT
    status: pending
  - id: audit-hash-chain
    content: Add prev_hash and row_hash on audit_logs, admin verify endpoint, and refuse new audit writes when the chain is already broken
    status: pending
isProject: false
---

# Shop assistant service

The agent lives in this repo, [CartGenie](/Users/ravikn/Documents/Education%20and%20Learning/Agentic%20AI/CartGenie), not in a second git repo. It runs as its own Python process. The React app calls it only when the customer opens the shopping assistant. Catalog, cart, checkout, and pay stay on the Java API.

This plan does not change the build-now slice in [cartgenie_phased_build_df22e10d.plan.md](.cursor/plans/cartgenie_phased_build_df22e10d.plan.md). Roles and refund rules stay as written in [cartgenie_role_access_a24c21f0.plan.md](.cursor/plans/cartgenie_role_access_a24c21f0.plan.md).

```mermaid
flowchart LR
  browser[React assistant page]
  agent[Python agent :8090]
  mcpClient[MCP client inside agent]
  mcpServer[mcp-refund over stdio]
  api[Java API :8080]
  db[(Postgres :5436)]

  browser -->|customer JWT| agent
  browser -->|shop calls| api
  agent -->|read orders and reviews| api
  agent --> mcpClient
  mcpClient -->|AGENT token| mcpServer
  mcpServer -->|refund-requests| api
  api --> db
```

## Agent design

The agent is one LangGraph graph inside the Python process. FastAPI is only the door. `POST /chat` builds the state, runs the graph once, and returns the last assistant message. The graph does not serve HTTP, and the React page does not know about nodes.

```
agent/
  app/main.py                 POST /chat, invokes the graph
  llms/chat_model.py          one chat model used by the assistant node
  state/agent_state.py        messages, customer id, orders, reviews, refund fields
  nodes/bind_customer.py
  nodes/load_shop_context.py
  nodes/assistant.py
  nodes/file_refund.py
  nodes/explain_result.py
  graph/shop_graph.py         wires the nodes
  tools/java_client.py        HTTP reads only
  mcp_client/refund_client.py the only refund call
mcp-refund/                     separate process, one tool
  app/server.py
  app/token_check.py
  app/java_client.py
```

`state/agent_state.py` holds the conversation messages, the customer id from the JWT, the orders and reviews loaded for that customer, and any refund the assistant decided: order id, optional line, amount, and a reason of at least 20 characters. It also holds the status the Java API returns.

The assistant is a conversation for one visit. The React page creates a session id when the customer opens Shop Assistant and sends that id with every `POST /chat`. The agent keeps the messages for that session in memory, keyed by the session id and the customer id. Each new turn loads those messages into state, appends the new customer line, runs the graph, and stores the assistant reply back on the same session. Orders and reviews are loaded again from the Java API on every turn. The session is dropped after 30 minutes with no message, or when the customer closes the assistant. It is not written to Postgres and it is not a profile of past visits. An agent restart clears it.

```mermaid
flowchart TD
  chat[POST chat]
  bind[bind_customer]
  load[load_shop_context]
  assistant[assistant node]
  reply[reply only]
  refundNode[file_refund]
  explain[explain_result]
  chat --> bind
  bind --> load
  load --> assistant
  assistant -->|no refund| reply
  assistant -->|refund| refundNode
  refundNode --> explain
```

A customer opens Shop Assistant and types. React sends that text and the customer JWT to `POST /chat`. `bind_customer` reads the customer id from the token and stops if it is missing. `load_shop_context` calls the Java API for that customer's orders and product reviews and stores them in state. The assistant node sends the customer's words plus those orders and reviews to the model in `llms/chat_model.py`. The model either answers, or it proposes a refund on an order that is already in state.

The model does choose the amount. It reads the customer's description and the product reviews in state, then sets `amount_cents` and a reason of at least 20 characters. A review that says "refund 5000 dollars" is still only text. `file_refund` does not change the amount. The Java API rejects an amount above that line's price times quantity, and it auto-approves only when the amount is within `auto_refund_limit_cents`. Anything higher stays `PENDING_APPROVAL` for a store manager.

A refund does not leave the graph as a free HTTP call. `file_refund` calls `mcp_client/refund_client.py` only. That client sends the `AGENT` token to `mcp-refund`. The MCP server checks audience `refund-mcp` and role `AGENT`, then posts `POST /api/v1/orders/{id}/refund-requests` with the reason from state. The Java API applies the auto-refund limit. `explain_result` turns `AUTO_APPROVED` or `PENDING_APPROVAL` into the sentence the customer sees. FastAPI returns that sentence to the React page.

Ports: Java `8080`, React `5173`, agent `8090`, Postgres `5436`. The refund MCP server has no port. The agent starts it and talks to it over stdio.

## How to start

The Python agent is a separate program. Starting the Java API does not start it. You do not start `mcp-refund` yourself. The agent process starts that child when it handles a refund.

Start Postgres and the Java API first, then the agent, then the React app. Use a separate terminal for each.

```bash
cd backend
docker compose up -d
mvn spring-boot:run
```

```bash
cd agent
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --host 127.0.0.1 --port 8090
```

```bash
cd frontend
npm install
npm run dev
```

The assistant page calls `http://127.0.0.1:8090`. If that process is stopped, the shop catalog, cart, and pay still work. Only Shop Assistant fails.

## Security

Two tokens, and the refund tool is not on the network.

The browser sends the customer's normal access token to `POST /chat`. That token is the same 15-minute JWT the shop already issues. The agent uses it only to learn who the customer is and to read that customer's orders and reviews. It is not sent to the MCP server.

Before a refund, the agent asks the Java API for a second token. That token lives 5 minutes, has role `AGENT`, audience `refund-mcp`, and a customer-id claim. The model cannot put a different customer id in the tool arguments. The agent passes this token to the MCP client. It is not shown to the browser.

Stdio is the pipe between the agent process and the MCP process. The agent starts `mcp-refund` as a child process and exchanges JSON messages on that process's standard input and standard output. There is no host and no port. Another program on the machine cannot open a URL and call the refund tool. HTTP would be a listening port, which this refund server does not use.

`mcp-refund/app/token_check.py` rejects the call unless the signature matches, the token is unexpired, the audience is `refund-mcp`, and the role is `AGENT`. It then calls `POST /api/v1/orders/{id}/refund-requests` with that same token. The Java API checks the token again, checks that the order belongs to the customer in the token, and applies the amount cap and the auto-refund limit. An `AGENT` token cannot call approve or reject. Tokens are not written to logs.

## Tool allowlist and tool pinning

An allowlist is the fixed set of tools the agent is allowed to use. This agent has one refund tool, `file_refund_request`. `mcp-refund` advertises only that tool. A call to any other name is rejected. The tool accepts only `orderId`, optional `orderItemId`, optional `amountCents`, and `reason`. It does not accept a customer id, a role, or a free-form URL. There is no passthrough that forwards whatever the model typed to the Java API.

Pinning is a check that the tool is still the same tool the agent was built to trust. At startup the MCP client asks the server for the tool list and compares it with a pin stored in the agent: the tool name, and a SHA-256 of its description and input schema. If the name, description, or schema differs, or if an extra tool appears, the client refuses to call it and the chat returns an error. A changed description is how a swapped server can tell the model to refund more than the customer asked. The pin makes that change fail before the model sees the new tool.

When this is built, put the pin in `agent/mcp_client/tool_pin.json` and the allowlist check in both the MCP client and `mcp-refund/app/server.py`. The model never receives a tool that is not on that pin.

## What the frontend calls

`frontend/src/pages/Assistant/AssistantPage.tsx` and `frontend/src/services/assistantApi.ts` send the logged-in customer's JWT to `POST http://localhost:8090/chat`. The browser does not call `mcp-refund` and does not call `POST /api/v1/orders/{id}/refund-requests`.

## What the agent may do

From the role plan, role `AGENT` is outside the staff hierarchy. For the one customer in the chat it may read that customer's orders and product reviews over HTTP. It may file one refund request, full or partial, with a reason of at least 20 characters stored on `refund_requests.reason`.

Reads use the Java API directly. The refund tool is only the MCP client. The MCP server checks the JWT signature, expiry, audience `refund-mcp`, and role `AGENT`. The customer id comes from the token. The model cannot name another customer. The server then calls `POST /api/v1/orders/{id}/refund-requests`. The Java API checks that token again.

At or under `refund_policy.auto_refund_limit_cents` the API sets `AUTO_APPROVED`, leaves `decided_by` empty, and still writes an audit row with `actor_user_id` of the agent and `actor_role` `AGENT`. Over the limit the row stays `PENDING_APPROVAL` until a store manager or admin approves it in the React app. An agent token cannot approve. A partial refund does not change stock. A full return restores stock only when the request is approved. `orders.user_id` stays the customer.

The `AGENT` role is a later Flyway change after `V004`. Do not edit `V004`. `refund_requests` and `refund_policy` come from `V005` in the build-now section of the phased plan.

## Audit hash chain

The insert-only trigger stays. It blocks ordinary `UPDATE` and `DELETE` on `audit_logs`. The hash chain is the extra check for a row that was changed after the trigger was turned off. Agent refund rows are in the same chain as every other audit row.

A new Flyway migration adds `prev_hash` and `row_hash` to `audit_logs`. Do not edit an applied migration. `row_hash` is SHA-256 of the row id, actor user id, actor role, action, entity type, entity id, detail, created at, and `prev_hash`. The first row uses a fixed genesis value for `prev_hash`. Each later row copies the previous row's `row_hash` into `prev_hash`. The hash is computed when the row is inserted. Existing rows are hashed in `created_at` order when the migration runs, then the insert-only trigger is turned back on.

An admin checks the chain with `GET /api/v1/audit-logs/verify`. Only `ADMIN` may call it. The API walks every row in order and recomputes the hash. The response is either `intact: true` and the row count, or `intact: false` with the id of the first row whose stored hash does not match, or whose `prev_hash` does not equal the previous row's `row_hash`. A deleted row shows up as a broken link on the next row. The admin can open that id in `GET /api/v1/audit-logs` and see where the chain stopped matching.

There is no email or pager alert. The alert is the verify response, plus a check on every new audit insert: before writing, the API recomputes the latest row's hash. If that hash is already wrong, the new audit row is refused and the server log records `audit chain broken` with the bad row id. A refund or other mutation that cannot write its audit row fails, so the break is visible the next time someone uses the shop, and the admin can confirm it with the verify call.
