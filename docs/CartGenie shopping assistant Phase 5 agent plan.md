# Phase 5: Conversation rules and human handoff

`POST /chat` on port **8090** keeps the Phase 4 visit memory, and now the assistant asks one clarifying question when a request is vague, notices when it is not helping, and ends the visit with a toll-free number instead of looping. It still cannot file a refund.

This phase follows [CartGenie shopping assistant phased learning planV2.0.md](CartGenie%20shopping%20assistant%20phased%20learning%20planV2.0.md) Phase 5. The model classifies the turn. Code decides whether the graph ends with a reply or goes to `handoff`. Refunds, MCP, AGENT tokens, and the audit hash chain stay later.

Java is **8095**. React is **5174**. The Shop Assistant page already shows the reply text, so this phase does not add a second chat page and does not change `frontend/` or `backend/`.

**What Phase 4 already has.** The graph is `bind_customer` → `load_shop_context` → `assistant` → END. `assistant` returns a plain model reply. The session store keeps only messages and a last-seen time. `POST /chat` does not pass `session_id` into the graph. Refund terms are loaded and can be explained. Filing a refund stays Phase 6. `bind_customer` still accepts only role `CUSTOMER`.

```mermaid
flowchart TD
  chat["POST /chat plus customer JWT"]
  bind[bind_customer]
  signInEnd["END: sign-in reply, no LLM"]
  load[load_shop_context]
  assistant["assistant: structured reply and signals"]
  route{route_after_assistant}
  handoff["handoff: template with SUPPORT_PHONE"]
  replyEnd["END: assistant reply"]
  handoffEnd["END: handoff reply"]
  chat --> bind
  bind -->|"missing or invalid token"| signInEnd
  bind -->|"CUSTOMER id"| load
  load --> assistant
  assistant --> route
  route -->|"reply"| replyEnd
  route -->|"handoff"| handoff
  handoff --> handoffEnd
```

## What to build

**Conversation rules.** The system prompt gains the Phase 5 rules: ask one clarifying question at a time, use what the customer already said, acknowledge frustration in one short phrase, and do not repeat the same reply. A product, review, order, or refund-terms question is still answered from the data loaded this turn. The assistant may explain refund terms. It cannot file, approve, or complete a refund.

**Structured output.** `assistant` asks the model for a fixed shape, not a bare sentence:

- `reply` — the sentence the customer sees when the turn stays in the chat
- `answered` — whether this turn resolved the customer's need
- `asked_for_person` — whether the customer asked for a person, agent, or human
- `frustrated` — whether the customer sounds frustrated
- `out_of_scope` — whether the ask is something this chat cannot do
- `need_summary` — a short summary of what the customer needed

The model supplies those signals. It does not choose the next node, and it does not supply the phone number.

**Routing.** `route_after_assistant` reads the signals and the session counters, then returns `handoff` or END. Each trigger is a rule that can be tested on its own:

- The customer asks for a person. Hand off on that turn.
- The ask is out of scope. Hand off on that turn. Out of scope includes a request to file a refund, change a delivery address, or fix a payment. Explaining the refund terms is still in scope. A request to actually file the refund is not.
- The same need is still unresolved after 2 assistant replies. Hand off on the third turn.
- The model flags frustration twice in a row. The first frustrated turn acknowledges it. The second hands off.
- Shop data failed to load twice in the same session. The first failure still returns `The shop data could not be loaded.` The second hands off.

**Not too early.** One vague question, such as `Is it good?`, gets a clarifying question. `answered` is false, `unresolved_turns` becomes 1, and the graph ends with the reply. It does not hand off.

**Handoff text.** `nodes/handoff.py` writes the closing message from a template filled by code: the need summary, what was tried, `SUPPORT_PHONE`, and the session id. The phone number comes from agent configuration, default `1-800-555-0199`. A phone number in the model output or in a product review is ignored. If a review says to call another number, the handoff message still shows only the configured number.

**Session counters.** The store keeps the conversation messages and also `unresolved_turns`, `frustration_count`, `load_error_count`, and `handed_off`. Counters are keyed by session id and customer id, and they expire with the same 30-minute idle limit. `POST /chat` passes `session_id` into graph state so the handoff template can include it. After a handoff, a later message in the same session repeats the number and the session id. The model is not called again. `POST /chat/end` still drops the visit.

**Door.** `POST /chat` stays `{ "message": "...", "session_id": "..." }` with `Authorization: Bearer <customer JWT>`. A missing or invalid token still returns the sign-in sentence and does not create a session. The last message content is still the reply React shows.

## Files touched

- `agent/state/agent_state.py` — `session_id`, counters, `handoff`, `handoff_reason`, and the structured signals
- `agent/nodes/assistant.py` — structured output and the conversation rules
- `agent/nodes/handoff.py` — new template reply
- `agent/graph/shop_graph.py` — conditional edge after `assistant`: `handoff` or END
- `agent/state/session_store.py` and `agent/app/main.py` — persist counters and the handed-off flag, and pass `session_id` into the graph
- `agent/config.py` — `SUPPORT_PHONE`, default `1-800-555-0199`
- Agent tests for the routing function and the handoff cases
- `agent/README.md` and `docs/shop_graph.png` after the graph changes

## Out of scope

- Refund branch, `file_refund`, `explain_result`, MCP, AGENT tokens, audit hash chain (Phases 6–8)
- Any change under `backend/` or a new React page
- Saving the chat to Postgres
- Letting the model choose the phone number or the next node

## Test it

1. Start Postgres, Java on 8095, the agent on 8090, then React on 5174.
2. Say `I want to talk to a person`. The first turn hands off and the reply contains `SUPPORT_PHONE`.
3. Ask about an order problem the assistant cannot solve, rephrase it twice, and confirm it hands off on the third turn instead of looping.
4. Ask `Is it good?`. The assistant asks which product you mean, and does not hand off.
5. Say `This is useless` twice. The first reply acknowledges it. The second hands off.
6. Put a fake phone number in a product review, then trigger a handoff. The reply shows only the configured number.
7. Send another message after a handoff. The assistant repeats the number and the session id, and does not start a new answer.
8. Ask the assistant to file a refund. It does not file one. The turn hands off with the configured number.
9. Ask a normal price or stock question. The reply still matches the catalog, and the graph ends without `handoff`.
10. `pytest` passes with a fake model and a fake Java client. Unit tests call `route_after_assistant` with hand-made state: each trigger on its own, and the "not too early" case.

## Exit check

- Which signals come from the model, and which decision is made by code?
- Why must the phone number never come from the model?
- Why does one vague question get a clarifying question instead of a handoff?
- Why does a request to file a refund hand off in this phase, while a question about refund terms does not?
- How would you change the unresolved threshold, and where would you test that change?
- Why are the counters stored with the session, and not only inside one graph run?
