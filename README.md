# CartGenie

CartGenie is a local shop with a Spring Boot API, a React storefront, and a Python shopping assistant. The shop can run without the assistant. Catalog, cart, wallet, and pay stay on the Java API. If the agent is down, only Shop Assistant fails.

As of 27 Dec 2026 the shop covers auth, catalog, cart, orders, dummy pay and refund, reviews, wallet top-up, refund policy, and audit logs. The assistant answers from live Java data, keeps one visit of chat in memory, hands off to a support number when the chat cannot finish, and can file a confirmed refund through MCP. Java files that refund. With `autoRefundLimitPercent` at 0, a valid agent refund waits for a manager. Each signed-in chat turn is saved as a flight record that an admin can open.

Requires Java 17, Maven, Docker, Node.js, and Python 3.

## Ports

| Process | Port | Health |
| --- | --- | --- |
| Postgres | **5436** | `docker compose` healthcheck |
| Java API | **8095** | http://localhost:8095/actuator/health |
| Agent | **8090** | http://127.0.0.1:8090/health |
| React | **5174** | http://localhost:5174 |

## Architecture

```mermaid
flowchart LR
  Browser["React shop :5174"]
  Agent["Python agent :8090"]
  API["Spring Boot API :8095"]
  DB[("Postgres :5436")]
  LLM["OpenAI gpt-6-luna"]
  LF["Langfuse"]

  Browser -->|"/api via Vite proxy"| API
  Browser -->|"POST /chat with customer JWT"| Agent
  Agent -->|"catalog, reviews, orders, refund terms"| API
  Agent -->|"mcp-refund child, AGENT JWT"| API
  Agent -->|"POST /api/v1/agent-turns with recorder key"| API
  Agent --> LLM
  Agent --> LF
  API --> DB
```

The React shop never talks to Postgres. The agent never writes shop money itself. A confirmed refund goes through `mcp-refund` to Java. Java stays the authority for accounts, orders, refunds, roles, and saved flight records.

## Roles

| Role | Shop UI | Can do |
| --- | --- | --- |
| Guest | Home, Returns, Terms, Login, Register | Browse public catalog and refund terms |
| `CUSTOMER` | Catalog, cart, checkout, orders, wallet, assistant | Buy, pay, review, add dummy funds, chat |
| `STORE_MANAGER` | Inventory, Refunds | Change stock, file and decide staff refunds |
| `ADMIN` | Admin: People, Accounts, Audit, Turns, Policy | Everything a manager can do, plus users, balances, audit, flight records, and refund policy |

Registration always creates a `CUSTOMER`. A role in the signup body is ignored. Staff inherit customer routes through the role hierarchy. Store managers and admins do not see Shop Assistant.

## Run

Copy `.env.example` to `.env` at the repo root and fill in the keys. `.env` is gitignored. Java and the agent both read that file. Create the JWT key pair once, then put the full paths in `.env`:

```bash
mkdir -p backend/keys keys
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out backend/keys/jwt-private.pem
openssl pkey -in backend/keys/jwt-private.pem -pubout -out keys/jwt-public.pem
chmod 600 backend/keys/jwt-private.pem
```

Set `JWT_PRIVATE_KEY_PATH` and `JWT_PUBLIC_KEY_PATH` to those full paths, and set `AGENT_EXCHANGE_KEY` to a long random value. Java and the agent refuse to start without their key files. A missing `AGENT_RECORDER_KEY` still lets the shop run; flight-record posts are refused. A missing `AGENT_EXCHANGE_KEY` issues no AGENT tokens. Assistant refunds start off. An admin turns them on from Admin → Policy.

### 1. Database and API

From `backend/`:

```bash
docker compose up -d
mvn spring-boot:run
```

Postgres listens on host port **5436** (database `cartgenie`, user `cartgenie`, password `cartgenie`). Flyway applies `V001` through `V020` on startup. `V019` adds demo reviews from eight reviewer accounts that cannot log in. The API is up when http://localhost:8095/actuator/health returns `{"status":"UP"}`.

### 2. Agent

Start Postgres and the Java API first. From `agent/`:

```bash
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --host 127.0.0.1 --port 8090
```

The agent is up when http://127.0.0.1:8090/health returns `{"status":"ok"}`. FastAPI docs are at http://127.0.0.1:8090/docs.

### 3. Shop UI

From `frontend/`, with the API already running:

```bash
npm install
npm run dev
```

Vite serves the shop at http://localhost:5174 and proxies `/api` to http://localhost:8095. Shop Assistant calls the agent at `http://127.0.0.1:8090`.

Start order: Postgres → Java → agent → React.

## Local accounts

On startup the API creates two local users if those emails are missing:

| Email | Password | Role |
| --- | --- | --- |
| `admin@cartgenie.local` | `admin123` | `ADMIN` |
| `manager@cartgenie.local` | `manager123` | `STORE_MANAGER` |

Those passwords are for this machine only. Java signs tokens with the private key at `JWT_PRIVATE_KEY_PATH`. The agent and `mcp-refund` hold only `JWT_PUBLIC_KEY_PATH`.

Signup moves 50000 cents ($500) from `OPENING_FLOAT` to the new customer account. The admin and manager accounts are funded the same way. A signed-in customer can add more dummy funds on Wallet. There is no card and no customer-to-customer transfer.

## Shop flow

```mermaid
flowchart TD
  Guest["Guest"] --> Register["Register or login"]
  Register --> Seed["OPENING_FLOAT seeds 50000 cents"]
  Seed --> Catalog["Browse catalog and reviews"]
  Catalog --> Cart["Add to cart"]
  Cart --> Checkout["Checkout creates an unpaid order"]
  Checkout --> Pay["Pay from wallet balance"]
  Pay --> Paid["Order PAID, stock reduced, ledger PAYMENT"]
  Paid --> Review["Leave a product review"]
  Paid --> Wallet["Wallet: balance, ledger, Add funds"]
  Wallet --> TopUp["POST /accounts/me/wallet moves TOP_UP from OPENING_FLOAT"]
```

Money is integer cents. Pay, refund, signup seed, and wallet top-up each update both account balances and insert one ledger row in the same transaction. Pay and refund also write an audit row.

Access tokens last 15 minutes. Refresh tokens last 7 days, and only their SHA-256 hash is stored. Refresh rotates the token. Logout deletes it. The shop keeps tokens in `sessionStorage`. An idle hour signs the browser out.

```mermaid
sequenceDiagram
  participant UI as React
  participant API as Java API
  participant DB as Postgres

  UI->>API: POST /api/v1/auth/login
  API->>DB: Check password, store refresh-token hash
  API-->>UI: accessToken, refreshToken, user
  UI->>API: Authorization Bearer accessToken
  API->>API: Verify JWT, load user by email
  alt access token expired
    UI->>API: POST /api/v1/auth/refresh
    API->>DB: Rotate refresh token
    API-->>UI: new accessToken and refreshToken
  end
```

## Staff refunds

A store manager or admin files a refund on a paid order. `reason` is required and must be at least 20 characters.

- No amount returns the whole order and the stock (`REFUNDED`).
- `{ orderItemId, amountCents }` returns that amount for one line and the customer keeps the item (`PARTIALLY_REFUNDED`).
- A store manager or admin refund is stored as `APPROVED` and the money moves in that same call.
- A second refund on the same order is rejected.
- Staff refunds ignore the assistant auto-refund limit.

```mermaid
flowchart TD
  Staff["Manager or admin"] --> File["POST /orders/id/refund-requests"]
  File --> Full{"Amount omitted?"}
  Full -->|yes| Whole["Full refund, restore stock, REFUNDED"]
  Full -->|no| Partial["Partial refund for one line, PARTIALLY_REFUNDED"]
  Whole --> Money["Move cents, write ledger and audit"]
  Partial --> Money
```

Admin Policy sets the rules the assistant uses: `autoRefundLimitPercent` (default 0), `refundWindowDays` (default 30), `allowPartialRefund` (default true), `maxPartialPercent` (default 50), `customerTerms`, `refundFollowUpLimit` (default 5), `orderFollowUpLimit` (default 5), `unresolvedHandoffTurns` (default 3, from 2 to 5), `cleanRecordMinReviews` (default 3, 0 turns the rule off), and `cleanRecordMinRating` (default 4). Customers read the public terms at Returns. A customer cannot read the staff refund-policy route.

## Shopping assistant

Shop Assistant is for signed-in customers only. It calls `POST http://127.0.0.1:8090/chat` with the customer JWT and a session id. It cannot place orders or pay. A refund is filed only after the customer clicks Yes on the refund card, which calls `POST /chat/refund-decision`. Java files it through the `mcp-refund` child process.

```mermaid
flowchart TD
  Chat["POST /chat"] --> Bind["bind_customer"]
  Bind --> SignedIn{"CUSTOMER token?"}
  SignedIn -->|no| SignIn["Please sign in to use the shop assistant"]
  SignedIn -->|yes| Already{"Already handed off?"}
  Already -->|yes| Handoff["handoff: repeat support number"]
  Already -->|no| Load["load_shop_context from Java"]
  Click["POST /chat/refund-decision"] -->|"No: cancel, no graph run"| End
  Click -->|"Yes, with an active card id"| Bind
  Load -->|"Yes click"| File["file_refund: checks, then MCP"]
  Load -->|"typed message"| Assistant["assistant: only LLM node"]
  Assistant --> Route{"Code routes the turn"}
  Route -->|person, stall, or stuck| Handoff
  File --> Explain["explain_result"]
  Route -->|reply or refund checklist| End["Return reply"]
  Explain --> End
  Handoff --> End
```

One chat turn:

1. `bind_customer` accepts only a `CUSTOMER` JWT. A missing, invalid, or staff token returns `Please sign in to use the shop assistant.`
2. The door loads prior messages, counters, and any pending refund for that customer and session id.
3. `load_shop_context` reads catalog, reviews, this customer's orders, and refund terms from Java again.
4. `assistant` asks `gpt-6-luna` for a structured turn: reply text, flags, and an optional refund proposal. Reasoning effort is `none`.
5. Code decides whether to reply or hand off. When a refund is ready, the reply comes with a refund card. The model does not call Java and cannot file a refund.

Conversation memory lasts for one visit and expires after 30 minutes idle (`SESSION_IDLE_SECONDS`, default `1800`). `POST /chat/end` drops the visit. An agent restart clears memory. CORS allows `http://localhost:5174` and `http://127.0.0.1:5174`.

Hand off when the customer asks for a person, the ask is out of scope, the same need is unresolved after `unresolvedHandoffTurns` messages in a row (admin policy, default 3), frustration is flagged twice in a row, or shop data fails to load twice. During an active refund, out of scope, unresolved, and frustration do not hand off. Asking for a person, a repeated load error, or a stalled missing refund fact still can. The handoff text is filled by code with the customer's own words, what was tried, `SUPPORT_PHONE` (default `1-800-555-0199`), and the session id. After a handoff, later messages in that visit repeat the number and session id, and the model is not called again.

### Refund path

A refund-terms question ends at the reply. A refund request or a reported problem with an item turns on refund mode until the refund is filed, cancelled, or declined. When the customer keeps the item, the assistant asks how bad the problem is, then offers amounts from `autoRefundLimitPercent` and `maxPartialPercent`. A product with a clean review record gets a different offer: a return for a full refund first, and any partial refund waits for a store manager. Java enforces that wait. When the order, product, full return or partial amount, and reason are known, the chat shows a refund card with the item, amount, whether it goes back, the reason, a link to the terms, and Yes and No buttons.

Only a click files the refund. Each card has a one-time id, and a changed refund gets a new one, so an old card cannot approve a new amount. A Yes files the stored refund without calling the model. A No cancels it and the chat continues. A typed "yes" files nothing and points at the buttons.

Before the card is shown, and again after a Yes, code checks that the order is in this customer's loaded orders, the status is `PAID`, `createdAt` is within `refundWindowDays`, the product is named or the order has one line, the reason is at least 20 characters, and a partial amount is within the line total and `maxPartialPercent`. A failed check becomes a reply.

`file_refund` maps the proposal to the two shapes Java accepts, asks Java for a 5-minute `AGENT` token with the customer JWT and `AGENT_EXCHANGE_KEY`, and calls `mcp-refund`. Java signs the token. `mcp-refund` checks it with the public key before it posts the refund. Java applies the window, partial cap, and `autoRefundLimitPercent`. Limit 0 sends every valid agent refund to a manager. A whole-order return sends no line and no amount. Returning one item out of several is refused before filing. If Java refuses a second refund, the reply names the items on that order and says an order can have only one refund.

```mermaid
sequenceDiagram
  participant C as Customer
  participant A as Agent
  participant M as mcp-refund
  participant J as Java API

  C->>A: I want a refund for the mug
  A->>J: Load orders, catalog, refund terms
  A-->>C: Ask for the missing fact
  C->>A: Order, item, reason, amount
  A-->>C: Refund card with Yes and No
  C->>A: Click Yes with the card id
  A->>A: validate_proposal
  A->>J: POST agent-token with customer JWT and exchange key
  J-->>A: 5-minute AGENT JWT, signed by Java
  A->>M: Start child, check tool pin, call file_refund_request
  M->>M: Check AGENT JWT with the public key
  M->>J: POST refund-requests with AGENT JWT
  J-->>M: PENDING_APPROVAL or AUTO_APPROVED
  M-->>A: Java's answer
  A-->>C: waiting for a manager, or money returned
```

### Flight record

Each signed-in `POST /chat` turn and each click on a refund card leaves one record. A click is stored as `refund_decision`, and a refused card as `refund_confirmation` in `blocked_by`. `main.py` creates `turn_id` and the time. The graph records Java reads, the exact context the model saw, tool calls, refund result, `blocked_by`, and injection-marker findings. A finding is recorded, not blocked. After the graph returns, the agent masks JWTs, posts the record to Java `POST /api/v1/agent-turns` with `X-Agent-Recorder-Key`, and still returns the reply if the save fails. A signed-out turn is not saved. The saved record contains no JWT.

```mermaid
sequenceDiagram
  participant Chat as POST /chat
  participant Main as agent main.py
  participant Java as POST /api/v1/agent-turns
  participant Db as agent_turns

  Chat->>Main: graph finished, reply known
  alt no signed-in customer
    Main-->>Chat: reply only
  else customer present
    Main->>Main: mask_data, 2s timeout
    Main->>Java: X-Agent-Recorder-Key plus record JSON
    Java->>Db: insert one row
    Java-->>Main: 201 or error
    Main-->>Chat: reply even if save failed
  end
```

An admin lists and opens saved turns on Admin → Turns. The list shows the customer name, email, visit, and question. Turns can be limited to the last 24 hours, the last 48 hours, or one past date, and the list is paged. Opening a turn shows what the customer asked, the reply, the route, and whether shop reads, a refund, or a guardrail happened. Turn, visit, and customer ids stay under Technical ids. The recorder key can only post a record. It cannot read records, file a refund, or open the audit log.

Each `POST /chat` turn is traced in Langfuse when `LANGFUSE_PUBLIC_KEY` and `LANGFUSE_SECRET_KEY` are set. `LANGFUSE_BASE_URL` defaults to `https://cloud.langfuse.com`. Set `LANGFUSE_TRACING_ENABLED=false` to turn tracing off. The graph picture is `docs/shop_graph.png`.

`OPENAI_API_KEY`, `JWT_PUBLIC_KEY_PATH`, `JAVA_API_BASE_URL`, `AGENT_RECORDER_KEY`, `AGENT_EXCHANGE_KEY`, and the Langfuse keys come from the repo-root `.env`. A missing OpenAI key or a failed model call returns HTTP 503 with `The assistant could not reply.`

More agent detail is in `agent/README.md`.

## What landed, by layer

| Area | What works today |
| --- | --- |
| Shop API | RS256 JWT auth, Java-issued AGENT tokens, inventory, cart, orders, dummy pay, staff refunds, agent refunds, reviews and likes, ledger, wallet top-up, refund policy, agent-refunds kill switch, audit logs, agent flight records |
| Shop UI | Home, catalog, product, cart, checkout, orders, wallet, returns, terms, inventory, refunds, admin, customer assistant dock |
| Agent | LangGraph visit memory, live Java reads, handoff, MCP refund filing, Langfuse tracing, saved flight records |
| Not in this build | Hash-chained audit, multi-agent order and refund subgraphs |

## API

Base path `/api/v1`. Register and login return `accessToken`, `refreshToken`, and `user`. Send `Authorization: Bearer <accessToken>` on authenticated calls.

A missing token is 401. The wrong role is 403. A customer opening another customer's order is 404.

### Public

- `POST /auth/register`
- `POST /auth/login`
- `POST /auth/refresh`
- `GET /inventory`
- `GET /inventory/{id}/product-reviews`
- `GET /refund-terms`

### Shopper (`CUSTOMER`, and staff through the role hierarchy)

- `POST /auth/logout`
- `GET /auth/me` — id, email, name, and role
- `GET /accounts/me` and `GET /accounts/me/ledger`
- `POST /accounts/me/wallet` — `{ "amountCents": 2500 }` adds dummy funds from `OPENING_FLOAT`
- `GET /cart`, `POST /cart/items`, `PATCH /cart/items/{id}`, `DELETE /cart/items/{id}`, `POST /cart/checkout`
- `POST /orders`, `GET /orders`, `GET /orders/{id}`
- `POST /orders/{id}/pay` and `/cancel` — only the customer who placed the order
- `POST /product-reviews`
- `POST /product-reviews/{id}/likes` and `DELETE /product-reviews/{id}/likes`

### Store manager or admin

- `POST /inventory` and `PATCH /inventory/{id}`
- `POST /orders/{id}/refund-requests`
- `GET /refund-requests`
- `POST /refund-requests/{id}/approve` and `POST /refund-requests/{id}/reject` — only while the request is `PENDING_APPROVAL`
- `GET /refund-policy`

### Admin

- `GET /accounts`
- `GET /accounts/ledger`
- `GET /audit-logs`
- `GET /agent-turns` and `GET /agent-turns/{turnId}`
- `GET /users` and `PATCH /users/{id}/role` (not their own role)
- `DELETE /product-reviews/{id}`
- `PATCH /refund-policy`
- `PUT /refund-policy/agent-refunds` — `{ "enabled": false, "reason": "..." }`

### Agent service

- `POST /auth/agent-token` — customer JWT plus `X-Agent-Exchange-Key`. Returns a 5-minute AGENT token
- `POST /agent-turns` — `AGENT_RECORDER` key only
- `GET /agent/refund-policy` — `AGENT` token only

## API catalog

Springdoc writes the OpenAPI document at http://localhost:8095/v3/api-docs. Scalar renders it at http://localhost:8095/scalar. Swagger UI is not included. Scalar documents only the Java API.

The catalog is open on this machine. A successful login, register, or refresh in Scalar fills the bearer field, and later calls send that access token.

## Tests

Java, from `backend/`:

```bash
mvn test
```

Agent, from `agent/` with the venv active:

```bash
pytest
```

## Postman

Import `postman/CartGenie.postman_collection.json` and run the folder in order with the API up. Use the collection variable `accessToken` (not `access-token`). The run registers a customer, checks out the mouse from the cart, places a second order directly, then checks 403 for a customer inventory patch and refund. The manager is refused for a short refund reason (400), fully refunds the first order (201), and is refused for the audit log, a role change, and the refund policy (403). The admin partially refunds the second order, reads and updates `autoRefundLimitPercent` (then sets it back to 0), reads balances and the audit log, changes the customer's role both ways, and gets 403 when changing their own role.

## Repo layout

```text
backend/     Spring Boot API, Flyway, docker-compose Postgres
frontend/    React + Vite shop
agent/       FastAPI + LangGraph shopping assistant
docs/        Phase plans and the shop graph picture
postman/     API collection
.env.example Key names only. Copy to .env locally
```
