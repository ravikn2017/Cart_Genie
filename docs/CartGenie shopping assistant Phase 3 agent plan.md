# Phase 3: Customer identity and grounded answers

`POST /chat` on port **8090** now binds the signed-in customer and answers from live Java data. The model still writes the reply, but it no longer invents prices, stock, reviews, or orders.

This phase follows [CartGenie shopping assistant phased learning plan.md](CartGenie%20shopping%20assistant%20phased%20learning%20plan.md) Phase 3. Sessions, the React page, refunds, MCP, the Java `AGENT` role, and audit-hash work stay later. Phase 3 does not change `backend/` or `frontend/`.

```mermaid
flowchart TD
  chat["POST /chat plus customer JWT"]
  bind[bind_customer]
  signInEnd["END: fixed sign-in reply, no LLM"]
  load[load_shop_context]
  assistant["assistant: only node that may call the LLM"]
  replyEnd["END: return the assistant reply"]
  chat --> bind
  bind -->|"missing or invalid token"| signInEnd
  bind -->|"CUSTOMER id"| load
  load --> assistant
  assistant --> replyEnd
```

## What to build

**Identity.** The browser, or curl in this phase, sends the customer's 15-minute JWT as `Authorization: Bearer ...`. `bind_customer` verifies the signature, expiry, `userId`, and role `CUSTOMER` with the same `JWT_SECRET` as the Java API. A customer id in the request body is ignored. A missing, expired, forged, or non-customer token stops the graph before any Java read or model call. The reply is `Please sign in to use the shop assistant.`

**Reads.** `load_shop_context` always makes the same three reads through `tools/java_client.py`:

- `GET /api/v1/inventory`
- `GET /api/v1/inventory/{id}/product-reviews` for each catalog row
- `GET /api/v1/orders` with the customer token

The model gets no HTTP tools and never picks a URL. Java still re-checks the token on `/orders` and returns only that customer's orders.

**Grounding.** `assistant` puts the loaded catalog, reviews, and orders into the prompt. The LLM writes one or two short sentences from those facts. If a product is not in the catalog, the reply says the shop does not carry it. If a Java read fails, the node returns `The shop data could not be loaded.` and skips the model.

**Secrets.** `JWT_SECRET` and `JAVA_API_BASE_URL` come from the repo-root `.env`. Tokens are not logged and are not placed in the prompt.

## Out of scope

- Java `AGENT` role, AGENT token exchange, MCP, refunds
- Audit rows for chat reads, hash chain
- Session memory and the React assistant page
- Changing `frontend/` or `backend/`

## Test it

1. Start Postgres, Java on 8095, then the agent on 8090.
2. Log in as a customer. In agent Swagger, click **Authorize**, paste that `accessToken`, then `POST /chat` with `What is the price of the blue mug?` The answer matches `GET /api/v1/inventory`.
3. Ask about a product the shop does not carry. The reply says so.
4. Ask for reviews. Count and average match `GET .../product-reviews`.
5. Two customers ask `show my orders`. Each sees only their own.
6. `/chat` with no token, an expired token, or a wrong signature returns the sign-in sentence. The model is not called.
7. Stop the Java API and ask a question. The reply says the shop data could not be loaded.
8. `pytest` passes with a fake model and a fake Java client.

## Exit check

- Who decides which customer's orders are loaded, the model or the code?
- Why does the agent verify the JWT signature, even though Java checks it again?
- What would go wrong if the model had a generic HTTP tool?
