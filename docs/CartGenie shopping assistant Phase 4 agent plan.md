# Phase 4: Remember the visit, and the React page

`POST /chat` on port **8090** keeps the conversation for one visit, so follow-up questions work. The React Shop Assistant stops using the local preview and talks only to the agent. Catalog, reviews, orders, and refund terms are still loaded from Java on every turn. Refunds, MCP, handoff, and conversation-quality rules stay later.

This phase follows [CartGenie shopping assistant phased learning plan.md](CartGenie%20shopping%20assistant%20phased%20learning%20plan.md) Phase 4 and the session rules in the shop assistant service plan. The compiled graph stays the Phase 3 graph. LangGraph is still stateless between requests. Memory lives in a small in-memory store the door owns.

Java is **8095**. React is **5174**. The assistant UI already exists as a preview in `frontend/src/hooks/useAssistant.tsx`, `frontend/src/pages/Assistant/AssistantPage.tsx`, and `frontend/src/components/AssistantDock.tsx`. Phase 4 wires that UI. It does not invent a second chat page.

**Role mismatch before this phase.** React showed the assistant to every signed-in user, including `STORE_MANAGER` and `ADMIN`. The agent does not. `bind_customer` accepts only role `CUSTOMER`. A manager or admin token gets `Please sign in to use the shop assistant.` and the model is not called. That restriction stays. Staff `GET /orders` is unscoped, so a staff token must not load shop context. Phase 4 hides the assistant UI for staff so the page matches `/chat`.

```mermaid
flowchart TD
  react["React: session id plus customer JWT"]
  chat["POST /chat"]
  bindId["Read customer id from JWT"]
  loadMem["Load messages for session id and customer id"]
  graph["Phase 3 graph: bind, load shop, assistant"]
  saveMem["Save messages and last-seen time"]
  reply["Return reply"]
  react --> chat
  chat --> bindId
  bindId -->|"missing or invalid"| signIn["Sign-in reply, no session write"]
  bindId -->|"CUSTOMER id"| loadMem
  loadMem --> graph
  graph --> saveMem
  saveMem --> reply
```

## What to build

**Session key.** Memory is keyed by `session_id` **and** `customer_id` from the JWT. A stolen session id with another customer's token finds nothing and starts empty.

**What is kept vs reloaded.** Keep only the conversation messages and a last-seen time. Reload catalog, reviews, orders, and refund terms on every turn. Stale stock would be a bug.

**Expiry.** Drop a session after 30 minutes with no message, or when React says the visit ended. An agent restart clears everything. Nothing is written to Postgres. `SESSION_IDLE_SECONDS` defaults to `1800` and can be shortened for a test.

**Context size.** Cap how many old messages are sent to the model, for example the last 20. The store can keep the visit; the prompt does not have to grow without bound.

LangGraph checkpointers exist. Read about them so the option is known, then build the simple store.

**Door.** `POST /chat` takes `{ "message": "...", "session_id": "..." }` and `Authorization: Bearer <customer JWT>`. A missing or invalid token still returns the sign-in sentence and does not create a session. A valid customer token loads prior messages, appends the new line, runs the graph, saves the returned messages, and returns the last assistant text. `POST /chat/end` with `{ "session_id": "..." }` deletes that customer's session. CORS allows `http://localhost:5174` and `http://127.0.0.1:5174`. The browser calls `:8090` directly. Vite still proxies only `/api` to Java.

**React.** `frontend/src/services/assistantApi.ts` posts to `:8090` with the access token. It does not use the Java `apiClient`. The browser must not call MCP or `POST /api/v1/orders/{id}/refund-requests`. The assistant nav, `/assistant`, and the dock are shown only when `user.role === 'CUSTOMER'`. Closing the dock, leaving `/assistant`, or signing out ends the visit.

## Out of scope

- Conversation rules, structured signals, human handoff, `SUPPORT_PHONE` (Phase 5)
- Refund branch, MCP, AGENT tokens, audit hash chain (Phases 6–8)
- Any change under `backend/`
- Saving chat to Postgres
- LangGraph checkpointers as the memory implementation

## Test it

1. Start Postgres, Java on 8095, the agent on 8090, then React on 5174.
2. Ask `How much is the blue mug?` then `Is it in stock?`. The second answer treats "it" as the mug.
3. Reuse a session id with a different customer's token. That customer starts empty.
4. Set `SESSION_IDLE_SECONDS=60`, wait, and confirm the next turn starts fresh.
5. Restart the agent. Memory is gone.
6. From React DevTools, confirm the browser calls only `:8090/chat` and `:8090/chat/end`, never MCP or the refund endpoint.
7. Stop the agent. Shop catalog, cart, and pay still work. The assistant shows a short error.
8. Sign in as a store manager and as an admin. The Assistant nav link, `/assistant` page, and dock are gone. A curl `POST /chat` with that staff token still returns the sign-in sentence.
9. `pytest` passes with a fake model and a fake Java client, including the session-memory tests.

## Exit check

- Why is the graph still stateless if the customer can ask a follow-up?
- Why is the customer id part of the session key?
- Why reload catalog and orders every turn, and keep only messages?
- Why not save the conversation to Postgres?
- Why does the browser call `:8090` instead of Java for chat?
- Why is `/chat` limited to `CUSTOMER` even though managers and admins can shop?
- Why hide the assistant in React for staff, instead of letting them see the sign-in sentence?
