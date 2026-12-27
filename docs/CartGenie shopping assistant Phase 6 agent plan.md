# Phase 6: Refund branch with a fake refund

When the customer asks for a refund and the chat is complete enough, `POST /chat` on port **8090** routes through `file_refund` and `explain_result`. The refund itself is a fake function, so the routing can be learned without MCP. No Java write happens in this phase. The fake `AUTO_APPROVED` result is not a real money movement.

This phase follows [CartGenie shopping assistant phased learning planV2.0.md](CartGenie%20shopping%20assistant%20phased%20learning%20planV2.0.md) Phase 6, and the refund decision rules already agreed: the model proposes, code checks, and the customer confirms before anything is filed. MCP, AGENT tokens, and the audit hash chain stay later.

Java is **8095**. React is **5174**. The Shop Assistant page already shows the reply text, so this phase does not add a second chat page and does not change `frontend/` or `backend/`.

**Build Phase 5 first.** The live graph is still Phase 4: `bind_customer` → `load_shop_context` → `assistant` → END. `assistant` returns a plain reply. There is no `handoff` node yet. The Phase 5 plan exists, but Phase 5 code is not in the tree. Phase 6 needs that router, because Phase 5 already chooses handoff or reply, and Phase 6 adds a third route. In Phase 5, a request to file a refund hands off. In Phase 6, a complete confirmed refund request goes to `file_refund` instead. A person request still hands off. A refund-terms question still ends at the reply.

**What Java already exposes.** Public `GET /api/v1/refund-terms` returns `refundWindowDays`, `allowPartialRefund`, `maxPartialPercent`, and `customerTerms`. The auto-refund limit is not on that public response. Orders loaded for the customer include `id`, `status`, `createdAt`, and line ids. There is no `paidAt` on the order response, so the window check uses `createdAt`.

```mermaid
flowchart TD
  chat["POST /chat plus customer JWT"]
  bind[bind_customer]
  signInEnd["END: sign-in reply, no LLM"]
  load[load_shop_context]
  assistant["assistant: reply, signals, or refund proposal"]
  route{route_after_assistant}
  handoff[handoff]
  fileRefund["file_refund: fake typed result"]
  explain[explain_result]
  replyEnd["END: assistant reply"]
  handoffEnd["END: handoff reply"]
  refundEnd["END: explain_result reply"]
  chat --> bind
  bind -->|"missing or invalid token"| signInEnd
  bind -->|"CUSTOMER id"| load
  load --> assistant
  assistant --> route
  route -->|"reply"| replyEnd
  route -->|"handoff"| handoff
  route -->|"file_refund"| fileRefund
  fileRefund --> explain
  handoff --> handoffEnd
  explain --> refundEnd
```

## What to build

**Proposal.** `assistant` keeps the Phase 5 signals and may also return a refund proposal: `order_id`, optional `order_item_id`, optional `amount_cents`, and `reason`. No amount means a full return. An amount with a line means a partial refund. The model proposes. Code decides. `file_refund` never changes the amount.

**Follow-up and confirmation.** A refund question with a missing fact gets a follow-up, not a filing. The assistant asks which order or product, what happened, and whether the customer wants to keep the item or return it. It restates the order, product, full return or partial amount, and reason, and waits for the customer to agree on a later turn. The first refund message does not call `file_refund`.

**Reviews.** Reviews for that product are evidence in the reason. Matching reviews make the claim more believable. Positive reviews do not refuse the request by themselves. A review that names a refund amount is only text. The reason is at least 20 characters and includes the customer's description plus a short note of what the reviews said.

**Routing.** `route_after_assistant` returns `handoff`, `file_refund`, or END.

- A policy question, such as `What is your return policy?`, ends at the reply. The refund nodes never run.
- A person request still hands off.
- A confirmed proposal that passes the checks below goes to `file_refund`.
- A proposal that fails a check becomes a reply. `file_refund` does not run.

**Checks before `file_refund`.** Code checks all of these. The model cannot skip them.

- The order is in this customer's loaded orders. An order that belongs to someone else is not in state, so validation stops it.
- Status is `PAID`. The order is not already `REFUNDED` or `PARTIALLY_REFUNDED`.
- `createdAt` is within `refundWindowDays`.
- The customer has named the product, or the order has only one line.
- The reason is at least 20 characters.
- A partial refund is allowed by `allowPartialRefund`, and the amount is greater than 0 and within the line total and `maxPartialPercent`.
- The customer confirmed the restated request in a later message.

**Fake refund.** `file_refund` does not call Java or MCP. It returns a typed result: status, refund id, and amount, not a sentence. Under a test limit it returns `AUTO_APPROVED`. Over the limit it returns `PENDING_APPROVAL`. The test limit stands in for the auto-refund percent until Phase 7, because that percent is not on the public refund-terms response.

**Explain.** `explain_result` turns that status into the sentence the customer sees. It says the request is waiting for a store manager when the status is `PENDING_APPROVAL`. It says money moved only when the fake status is `AUTO_APPROVED`, and that sentence must make clear this phase did not move real money.

**Module boundary.** Keep the refund nodes and their helpers in their own module. Phase 6 does not build a subgraph. The typed result is what Phase 10 can move later.

## Files touched

- `agent/state/agent_state.py` — refund proposal fields and the fake result
- `agent/nodes/assistant.py` — proposal, follow-up, and confirmation
- `agent/nodes/file_refund.py` and `agent/nodes/explain_result.py`
- `agent/graph/shop_graph.py` — third route after `assistant`: `handoff`, `file_refund`, or END
- Agent tests for routing, validation, and the fake status
- `agent/README.md` and `docs/shop_graph.png` after the graph changes

## Out of scope

- MCP, `mcp-refund`, tool pinning, AGENT tokens, audit hash chain (Phases 7–8)
- Any Java write, including `POST /api/v1/orders/{id}/refund-requests`
- Changing `backend/` or adding a new React page
- Treating the fake `AUTO_APPROVED` result as a real money movement
- Building the Phase 10 refund subgraph

## Test it

1. Build Phase 5 first. Then start Postgres, Java on 8095, the agent on 8090, then React on 5174.
2. Ask `What is your return policy?`. The reply ends the turn. The refund nodes never run.
3. Ask for a refund with the order, the problem, and a reason of at least 20 characters. The first turn restates the request and asks the customer to confirm. `file_refund` does not run yet.
4. Confirm on the next turn. The graph goes through `file_refund` and `explain_result`.
5. Ask for a refund on an order that is not in this customer's loaded orders. Validation stops it before `file_refund`.
6. A reason shorter than 20 characters, an unpaid order, or an amount over the line cap or `maxPartialPercent` becomes a reply. The fake refund does not run.
7. A confirmed amount under the test limit returns the fake `AUTO_APPROVED` explanation. A confirmed amount over the test limit returns `PENDING_APPROVAL`.
8. Say `I want to talk to a person`. The turn still hands off.
9. `pytest` passes with a fake model and a fake Java client. Unit tests call the routing function and the validation function with hand-made state. They need no LLM.

## Exit check

- Where exactly does the graph fork?
- What stops the model from refunding an order it was never shown?
- Why does the first refund message ask for confirmation instead of calling `file_refund`?
- Why does `file_refund` return a typed result instead of a sentence?
- Why is the Phase 6 `AUTO_APPROVED` result not a real money movement?
- Why must Phase 5 be built before this refund branch?
