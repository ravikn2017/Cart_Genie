---
name: Assistant shop answers
overview: The shop assistant answers product, review, and order questions from the live Java APIs on every chat turn, then writes a short reply. Refunds stay on the MCP path.
todos:
  - id: update-assistant-plan
    content: Add catalog, review, and order reads plus the reply rules to the shop assistant plan
    status: pending
isProject: false
---

# How the assistant answers shop questions

The current [shop assistant plan](.cursor/plans/shop_assistant_service_3dd5d50e.plan.md) loads only that customer's orders and reviews, and it does not say how a product question is answered. The catalog is not in state today. That is not enough for a conversation.

The assistant does not answer from the model's memory. On every `POST /chat`, `load_shop_context` reads the shop through `tools/java_client.py`, stores the results in state, and the assistant node writes a short reply from that data. The model does not get HTTP tools and does not choose a URL. Refunds stay the only MCP call.

## What is loaded each turn

The catalog is small, so the same reads run on every turn. Stock and reviews can change between messages, so the previous turn's copy is not reused.

- `GET /api/v1/inventory` — public. Name, description, price in cents, and stock quantity for each product.
- `GET /api/v1/inventory/{id}/product-reviews` — public. Reviews for each product in that catalog. This is the existing list endpoint. There is no separate "my reviews" API.
- `GET /api/v1/orders` — the customer JWT. Only this customer's orders, lines, and status.

These calls use the customer's 15-minute token only to identify the customer and to read their orders. Catalog and review reads are public and do not need a staff role. The agent still cannot create or change inventory, write a review, add to the cart, pay, or cancel.

## What the customer hears

The assistant node sends the customer's words, the session messages, and the loaded catalog, reviews, and orders to the model. The reply is a short sentence or two, not the raw JSON.

- A product question uses the catalog row. Example: price and whether stock is left. If the name is not in the catalog, the assistant says the shop does not have that product.
- A review question uses that product's reviews. The assistant gives the count, the average rating, and a short summary of the comments. It may quote one review. It does not invent a rating or a comment that the API did not return.
- An order question uses only the orders loaded for this customer. It does not describe another customer's order.
- A refund still follows the existing path. The model may propose an amount and a reason from the customer's words and the reviews in state. `file_refund` sends that through MCP. A review is only text.

If a read fails, the assistant says it could not load the shop data. It does not guess a price, a stock count, or a review.

## Plan updates when this is accepted

Update [shop_assistant_service_3dd5d50e.plan.md](.cursor/plans/shop_assistant_service_3dd5d50e.plan.md):

- Change the diagram label from "read orders and reviews" to "read catalog, reviews, and this customer's orders".
- Extend `state/agent_state.py` with the catalog and the reviews for those products.
- Change `load_shop_context` so it calls the three reads above on every turn.
- Add the reply rules in this plan: summarize from the API data, and say so when the product is missing or the read failed.
- Keep MCP only for `file_refund_request`. Catalog, review, and order reads stay plain HTTP.

No new Java endpoint is required. `GET /api/v1/inventory` and `GET /api/v1/inventory/{id}/product-reviews` already exist.
