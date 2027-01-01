# CartGenie agent

The agent is a separate Python process. Starting the Java API does not start it. Catalog, cart, and pay stay on the Java API. If this process is down, only Shop Assistant fails.

## Layers

| Layer | Files | Job | Talks to the LLM? |
| --- | --- | --- | --- |
| Door | `app/main.py` | Takes `GET /health`, `POST /chat`, `POST /chat/refund-decision`, and `POST /chat/end`, runs the graph once | No |
| Brain | `state/`, `nodes/`, `graph/` | Decides which steps run and in what order | Only the `assistant` node |
| Hands | `tools/`, `mcp_client/` | The only code that talks to Java or MCP | No |
| Record | `guards/`, fields on `state/` | Code fills one flight record per turn | No |

`bind_customer` accepts only a current RS256 `CUSTOMER` token, checked with `JWT_PUBLIC_KEY_PATH`. The door loads prior messages, counters, and any pending refund for that customer and session id, runs the graph, and saves the reply. Catalog, reviews, orders, and refund terms are loaded again from Java on every turn. Sessions live in memory, keyed by session id and customer id, and expire after 30 minutes idle (`SESSION_IDLE_SECONDS`, default `1800`). `POST /chat/end` drops the visit. An agent restart clears memory. CORS allows the React origins `http://localhost:5174` and `http://127.0.0.1:5174`.

The `assistant` node asks the model for a structured turn: the reply plus `answered`, `asked_for_person`, `frustrated`, `out_of_scope`, `need_summary`, and an optional refund proposal (`order_id`, optional `order_item_id`, optional `amount_cents`, `reason`). Code routes to `handoff` or END. Only a Yes click on the refund card routes to `file_refund`, and that turn skips this node. Hand off when the customer asks for a person, the ask is out of scope, the need is still unresolved after `unresolvedHandoffTurns` messages in a row (admin policy, default 3, from 2 to 5), frustration is flagged twice in a row, or shop data fails to load twice. During an active refund, out of scope, unresolved, and frustration do not hand off. Asking for a person, a repeated load error, or a stalled missing refund fact still can. One vague question gets a clarifying question. The handoff text is a template filled by code with the customer's own words, what was tried, `SUPPORT_PHONE` (default `1-800-555-0199`), and the session id. It does not use the model's `need_summary`. After a handoff, later messages in that visit repeat the number and session id, and the model is not called again.

A refund-terms question ends at the reply. A refund request, or a reported problem with an item (`item_problem`), turns on refund mode and stays there until the refund is filed, cancelled, or declined (`refund_declined`). When the customer keeps the item and names no amount, code asks once how bad the problem is, then `refund/offer.py` reads `GET /api/v1/agent/refund-policy` with an `AGENT` token and offers the right-away amount (`autoRefundLimitPercent`) and the most a store manager can approve (`maxPartialPercent`). If that policy cannot be read, only the public maximum is offered. A product with at least `cleanRecordMinReviews` reviews and none below `cleanRecordMinRating` has a clean record: the offer suggests a return for a full refund first, and Java sends every partial refund on it to a store manager. The customer's own review is not counted. When the item is not the whole order, chat cannot return it, so only the manager-approved partial is offered. Short answers fill the refund checklist. During refund mode, unresolved and frustration counts do not hand the chat off. Asking for a person still hands off immediately. The loop guard watches the same missing fact, not the turn count. The limit comes from admin policy `refundFollowUpLimit` (default 5). After that many repeats of the same missing fact, the assistant offers to keep answering or speak with a person. If the fact is still missing after that offer, the chat hands off. `orderFollowUpLimit` is stored on the same policy for a later order agent. When the order, product, full return or partial amount, and reason are known, code shows a refund card and waits for a click. Before the card is shown, and again after a Yes, code checks that the order is in this customer's loaded orders, the status is `PAID`, `createdAt` is within `refundWindowDays`, the product is named or the order has one line, the reason is at least 20 characters, and a partial amount is within the line total and `maxPartialPercent`. A whole-order return uses `whole_order` and does not ask which product. Returning one item out of several, or one unit out of a quantity of two, files nothing. A failed check becomes a reply. `file_refund` maps the proposal, asks Java for a 5-minute `AGENT` token with the customer JWT and `AGENT_EXCHANGE_KEY`, and calls `mcp-refund`. Java decides `AUTO_APPROVED` or `PENDING_APPROVAL` from `autoRefundLimitPercent`. If assistant refunds are switched off, Java returns `AGENT_REFUNDS_OFF` and the customer is given the support number. Chat stays open. Customer replies name the items on the order and do not include order ids. If Java refuses a second refund, the reply names those items and says an order can have only one refund. `explain_result` tells the customer the money was returned, or that a store manager must decide. It does not say `AUTO_APPROVED`.

`refund/confirmation.py` builds the card from the stored refund, and `/chat` returns it as `confirmation`. The customer's click goes to `POST /chat/refund-decision` with the card's one-time id. `session_store.claim_confirmation` accepts an id once, only for that customer and visit. A changed refund gets a new id. Yes files the stored refund without calling the model. No clears it and the chat continues. A typed "yes" files nothing. If shop data cannot be loaded after a Yes, nothing is filed and a fresh card is returned. The id is never put in the graph state, the prompt, or Langfuse.

Phase 7a saves one short flight record per signed-in `POST /chat` turn. `main.py` creates `turn_id` and the time. The graph still collects `context` and each Java `tool_calls` read for Langfuse. The saved row keeps `customer_message`, `reply`, `route` (`reply`, `handoff`, or `file_refund`), `shop_reads` (`ok` or the failed read), and `handoff_reason` only on a handoff. `refund` is stored only when a refund was tried. `blocked_by` and `findings` are stored only when they are present. A failed refund check still sets `blocked_by` to `input_validation`. `guards/injection_markers.py` records phrases such as `ignore previous instructions` in the customer message and in review text. A finding is recorded, not blocked. After the graph returns, `main.py` runs the short record through `mask_data` and posts it to Java `POST /api/v1/agent-turns` with `X-Agent-Recorder-Key` from `AGENT_RECORDER_KEY`. A signed-out turn is not saved. A failed save logs a short line and still returns the chat reply. The saved record contains no JWT. `refund_decision` is `yes` or `no` when the customer clicked a refund card, and a refused card is stored as `refund_confirmation` in `blocked_by`. `POST /chat` returns `{ "reply": "..." }`, plus `confirmation` while a refund waits for a click. An admin can list and open saved turns on the Admin Turns tab. The tab shows the customer name, email, visit time, and question. Turn, visit, and customer ids stay under Technical ids.

Each `POST /chat` turn is traced in Langfuse when `LANGFUSE_PUBLIC_KEY` and `LANGFUSE_SECRET_KEY` are set in the repo-root `.env`. `LANGFUSE_BASE_URL` defaults to `https://cloud.langfuse.com`. The LangGraph callback records the turn, the model call, and the node path. `user_id` is the customer id and `session_id` is the chat session. JWTs and bearer tokens are redacted before export. Set `LANGFUSE_TRACING_ENABLED=false` to turn tracing off. Pytest keeps tracing off.

The model is still `gpt-6-luna` with `reasoning_effort` set to `none`. Override those with `OPENAI_MODEL` and `OPENAI_REASONING_EFFORT`. `OPENAI_API_KEY`, `JWT_PUBLIC_KEY_PATH`, `JAVA_API_BASE_URL`, `AGENT_RECORDER_KEY`, `AGENT_EXCHANGE_KEY`, and the Langfuse keys come from the repo-root `.env`. A missing public key stops startup. A missing OpenAI key or a failed model call returns HTTP 503 with `The assistant could not reply.` A missing, invalid, or non-customer token returns `Please sign in to use the shop assistant.` The graph picture is `docs/shop_graph.png`. The exporter rewrites that PNG only when the mermaid source changes.

## Ports

- Postgres: **5436**
- Java API: **8095**
- Agent: **8090**
- React: **5174**

## Start

Start Postgres and the Java API first, then the agent, then React. Use a separate terminal for the agent.

```bash
cd agent
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --host 127.0.0.1 --port 8090
```

The agent is up when http://127.0.0.1:8090/health returns `{"status":"ok"}`. FastAPI docs are at http://127.0.0.1:8090/docs. Scalar on port 8095 documents only the Java API. Do not start `mcp-refund` yourself. The agent starts one child process per confirmed refund and stops it afterwards.

`POST /chat` takes `{"message":"...","session_id":"..."}` and `Authorization: Bearer <customer JWT>`. The reply is grounded in Java catalog, review, and order reads for that customer, and it can use earlier lines from the same visit. A handoff reply includes `SUPPORT_PHONE` and the session id. In Swagger, click **Authorize**, paste only the customer `accessToken`, then call `/chat`. Do not use an admin or manager token. `POST /chat/refund-decision` takes `{"session_id":"...","confirmation_id":"...","decision":"yes"}` (or `"no"`) and the same token. `POST /chat/end` takes `{"session_id":"..."}` and the same customer token.

The React Shop Assistant on port 5174 calls only this process for chat. A confirmed refund starts one `mcp-refund` child process, which posts to Java. The child is not a long-running server.

## Test

```bash
cd agent
source .venv/bin/activate
pytest
```
