---
name: Refund decision rules
overview: Refund decisions use a small rule set stored in Postgres and edited by an admin, plus model judgment on the customer's description and the product reviews. The Java API enforces the hard rules when the agent files. A store manager can read the rules and cannot change them.
todos:
  - id: add-refund-decision-to-plan
    content: Add the refund follow-up, evidence, confirmation, hard-check rules, and admin-edited refund policy to the shop assistant plan
    status: pending
isProject: false
---

# How the assistant decides on a refund

The [shop assistant plan](.cursor/plans/shop_assistant_service_3dd5d50e.plan.md) says the model reads the customer's description and the product reviews, then sets an amount and a reason. It does not say when to ask another question, when to refuse, or when to file. This fills that gap.

The assistant does not approve a refund and does not move money. It decides only whether the chat is complete enough to file one refund request. The Java API still checks that the order is `PAID`, caps the amount, and applies the refund policy. `auto_refund_limit_cents` starts at 0, so a filed request waits for a store manager unless an admin has raised the limit.

## Rules plus judgment

Yes. Use both.

The fixed rules are the shop policy. They answer questions that should not change from one chat to the next: is the order paid, is it still inside the refund window, is a partial refund allowed, and how large a partial amount may be. The model judges the parts a rule cannot score: what the customer meant, whether the description is specific enough, what the reviews say about that product, and whether to ask another question.

A JSON file on disk is the wrong place for those rules. A manager or admin could not change them without editing the file and restarting the agent. The rules live on the existing `refund_policy` row in Postgres. The Java API is how they are read and changed. The agent reads the current policy on a refund turn. It does not keep its own copy as the source of truth.

## Who can change the rules

An admin changes the rules. A store manager can read them. A customer cannot read or change them. This matches the current refund-policy rule, which is admin-only today, and adds manager read.

- `GET /api/v1/refund-policy` — `STORE_MANAGER` or `ADMIN`
- `PATCH /api/v1/refund-policy` — `ADMIN` only

The agent has to read the policy during the chat, and the customer token cannot call that admin route. Add one agent read, `GET /api/v1/agent/refund-policy`, allowed only for the short-lived `AGENT` token. It returns the same policy fields. The customer JWT is still used only to identify the customer and to read that customer's orders.

## Starting rules

Extend `refund_policy` in a new Flyway migration. Do not edit `V007`. Seed these defaults:

- `auto_refund_limit_cents` — already there, starts at 0
- `refund_window_days` — 30. A paid order older than this cannot be filed by the agent
- `allow_partial_refund` — true
- `max_partial_percent` — 50. A partial amount cannot exceed this percent of that line's price times quantity

Staff refunds stay as they are today. A store manager or admin can still refund a paid order directly. These extra rules apply when the `AGENT` files a request.

## What the model still judges

Inside those rules, the model decides:

- Which paid order and product the customer means, and asks if more than one could match
- Whether the customer has described a real problem, or only said "refund"
- Whether they want to keep the item and get part of the money back, or return it for the full amount
- How the product reviews relate to that description. Matching reviews make the claim more believable. Positive reviews do not refuse the request by themselves. A review that names a refund amount is only text
- The partial amount, when the customer asked for part of the money back. The amount cannot exceed what the customer asked for, the line total, or `max_partial_percent`
- The reason text, at least 20 characters, including the customer's description and a short note of what the reviews said

If a required fact is missing, the assistant asks and does not file. Before filing, it restates the order, the product, full return or partial amount, and the reason, and waits for the customer to agree.

## What code checks before MCP

`file_refund` calls MCP only when all of these are true. The model cannot skip them.

- The order is in this customer's loaded orders and its status is `PAID`
- The order is not already `REFUNDED` or `PARTIALLY_REFUNDED`
- The paid date is within `refund_window_days`
- The customer has named the product, or the order has only one line
- The reason is at least 20 characters
- A full return is used when the customer wants to send the item back
- A partial refund is allowed by `allow_partial_refund`, and the amount is within the line total and `max_partial_percent`
- The customer confirmed the restated request in a later message

The Java API checks the same agent rules again when the request arrives: order belongs to the customer in the `AGENT` token, status `PAID`, window, partial allowed, amount cap, and reason length. A request that breaks a rule is rejected even if the model filed it. The auto-refund limit still decides `AUTO_APPROVED` or `PENDING_APPROVAL`.

## Follow-up questions

If the customer asks for a refund and something is missing, the assistant asks one or two questions and waits.

- Which order or product, when more than one paid order could match
- What happened: damaged, wrong item, not as described, or they want to send it back
- Whether they want to keep the item or return it
- Confirmation of the amount and the reason

An unpaid order is not a refund. The assistant tells the customer to cancel it on the orders page. The assistant does not cancel, pay, or change the cart.

If the order is outside the refund window, or partial refunds are turned off, the assistant says that shop rule and does not file.

## What the customer is told

After a file, `explain_result` says whether the request was auto-approved or is waiting for a store manager. It does not say the money has moved unless the API returned `AUTO_APPROVED`.

If the assistant will not file, it says what is missing or which rule stopped the request. It does not call MCP.

## Plan update when this is accepted

Add this decision section to [shop_assistant_service_3dd5d50e.plan.md](.cursor/plans/shop_assistant_service_3dd5d50e.plan.md). Include the Java changes: new `refund_policy` columns, manager read, admin write, agent read of the policy, and the same checks on an `AGENT` refund request. Keep MCP as the only refund call.

This sits beside the earlier shop-answers design: catalog, reviews, and this customer's orders are loaded every turn, and those reviews are the evidence the model judges.
