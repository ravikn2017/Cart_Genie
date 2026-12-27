# CartGenie agent

The agent is a separate Python process. Starting the Java API does not start it. Catalog, cart, and pay stay on the Java API. If this process is down, only Shop Assistant fails.

## Layers

| Layer | Files | Job | Talks to the LLM? |
| --- | --- | --- | --- |
| Door | `app/main.py` | Takes `GET /health`, `POST /chat`, and `POST /chat/end`, runs the graph once | No |
| Brain | `state/`, `nodes/`, `graph/` | Decides which steps run and in what order | Only the `assistant` node |
| Hands | `tools/`, `mcp_client/` | The only code that talks to Java or MCP | No |
| Record | `guards/`, fields on `state/` | Code fills one flight record per turn | No |

Phase 6 keeps the Phase 5 visit memory and handoff. `bind_customer` still accepts only a `CUSTOMER` token. The door loads prior messages, counters, and any pending refund for that customer and session id, runs the graph, and saves the reply. Catalog, reviews, orders, and refund terms are loaded again from Java on every turn. Sessions live in memory, keyed by session id and customer id, and expire after 30 minutes idle (`SESSION_IDLE_SECONDS`, default `1800`). `POST /chat/end` drops the visit. An agent restart clears memory. CORS allows the React origins `http://localhost:5174` and `http://127.0.0.1:5174`.

The `assistant` node asks the model for a structured turn: the reply plus `answered`, `asked_for_person`, `frustrated`, `out_of_scope`, `need_summary`, and an optional refund proposal (`order_id`, optional `order_item_id`, optional `amount_cents`, `reason`). Code routes to `handoff`, `file_refund`, or END. Hand off when the customer asks for a person, the ask is out of scope, the same need is unresolved after 2 assistant replies, frustration is flagged twice in a row, or shop data fails to load twice. During an active refund, out of scope, unresolved, and frustration do not hand off. Asking for a person, a repeated load error, or a stalled missing refund fact still can. One vague question gets a clarifying question. The handoff text is a template filled by code with the need summary, what was tried, `SUPPORT_PHONE` (default `1-800-555-0199`), and the session id. After a handoff, later messages in that visit repeat the number and session id, and the model is not called again.

A refund-terms question ends at the reply. A refund request turns on refund mode and stays there until the refund is filed or cancelled. Short answers fill the refund checklist. During refund mode, unresolved and frustration counts do not hand the chat off. Asking for a person still hands off immediately. The loop guard watches the same missing fact, not the turn count. The limit comes from admin policy `refundFollowUpLimit` (default 5). After that many repeats of the same missing fact, the assistant offers to keep answering or speak with a person. If the fact is still missing after that offer, the chat hands off. `orderFollowUpLimit` is stored on the same policy for a later order agent. When the order, product, full return or partial amount, and reason are known, the assistant restates them and waits for the customer to confirm on a later turn. Code then checks that the order is in this customer's loaded orders, the status is `PAID`, `createdAt` is within `refundWindowDays`, the product is named or the order has one line, the reason is at least 20 characters, and a partial amount is within the line total and `maxPartialPercent`. A failed check becomes a reply. `file_refund` is a fake: it does not call Java or MCP, it never changes the amount, and it returns a typed status. At or under `FAKE_AUTO_REFUND_LIMIT_CENTS` (default `2000`) the status is `AUTO_APPROVED`. Over that test limit it is `PENDING_APPROVAL`. `explain_result` turns that status into the sentence the customer sees. The `AUTO_APPROVED` sentence says no real money moved.

Phase 7a saves one flight record per signed-in `POST /chat` turn. `main.py` creates `turn_id` and the time. `load_shop_context` appends each Java read with its path and HTTP status. The orders call records `/api/v1/orders` and omits the bearer token. `assistant` stores `context`, the exact text the model saw. A failed refund check sets `blocked_by` to `input_validation`. `file_refund` appends the fake refund call and stores the typed `refund` result. `guards/injection_markers.py` records phrases such as `ignore previous instructions` in the customer message and in review text. A finding is recorded, not blocked. `tool_calls`, `blocked_by`, and `findings` use an append reducer, like `messages`. After the graph returns, `main.py` stores `reply`, runs the record through `mask_data`, and posts it to Java `POST /api/v1/agent-turns` with `X-Agent-Recorder-Key` from `AGENT_RECORDER_KEY`. A signed-out turn is not saved. A failed save logs a short line and still returns the chat reply. The saved record contains no JWT. `POST /chat` still returns only `{ "reply": "..." }`. An admin can list and open saved turns on the Admin Turns tab.

Each `POST /chat` turn is traced in Langfuse when `LANGFUSE_PUBLIC_KEY` and `LANGFUSE_SECRET_KEY` are set in the repo-root `.env`. `LANGFUSE_BASE_URL` defaults to `https://cloud.langfuse.com`. The LangGraph callback records the turn, the model call, and the node path. `user_id` is the customer id and `session_id` is the chat session. JWTs and bearer tokens are redacted before export. Set `LANGFUSE_TRACING_ENABLED=false` to turn tracing off. Pytest keeps tracing off.

The model is still `gpt-6-luna` with `reasoning_effort` set to `none`. Override those with `OPENAI_MODEL` and `OPENAI_REASONING_EFFORT`. `OPENAI_API_KEY`, `JWT_SECRET`, `JAVA_API_BASE_URL`, `AGENT_RECORDER_KEY`, and the Langfuse keys come from the repo-root `.env`. A missing key or a failed model call returns HTTP 503 with `The assistant could not reply.` A missing, invalid, or non-customer token returns `Please sign in to use the shop assistant.` The graph picture is `docs/shop_graph.png`. The exporter rewrites that PNG only when the mermaid source changes.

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

The agent is up when http://127.0.0.1:8090/health returns `{"status":"ok"}`. FastAPI docs are at http://127.0.0.1:8090/docs. Scalar on port 8095 documents only the Java API.

`POST /chat` takes `{"message":"...","session_id":"..."}` and `Authorization: Bearer <customer JWT>`. The reply is grounded in Java catalog, review, and order reads for that customer, and it can use earlier lines from the same visit. A handoff reply includes `SUPPORT_PHONE` and the session id. In Swagger, click **Authorize**, paste only the customer `accessToken`, then call `/chat`. Do not use an admin or manager token. `POST /chat/end` takes `{"session_id":"..."}` and the same customer token.

The React Shop Assistant on port 5174 calls only this process for chat. A confirmed refund in this phase is a fake result. It does not write a Java refund row.

## Test

```bash
cd agent
source .venv/bin/activate
pytest
```
