# Phase 6a: Collect the agent's flight record

Every `POST /chat` turn on port **8090** produces one flight record in state. The record answers three questions: what the agent saw, what it decided, and what it called. In this phase the finished record is only printed to the console. Code fills every field. The model cannot add, change, or hide an entry. Tokens never go in the record, including tool arguments.

This phase follows [CartGenie shopping assistant phased learning plan_V4.0.md](CartGenie%20shopping%20assistant%20phased%20learning%20plan_V4.0.md) Phase 6a. Saving the record in Java, the admin audit link, MCP, and real refund writes stay later.

Java is **8095**. React is **5174**. The Shop Assistant page already shows the reply text, so this phase does not add a second chat page and does not change `frontend/` or `backend/`. `POST /chat` still returns only `{ "reply": "..." }`.

**Build Phase 6 first.** The live graph is already Phase 6, with the later refund-mode rules: `bind_customer` → `load_shop_context` → `assistant`, then `handoff`, `file_refund` → `explain_result`, or END. A missing or invalid customer token stops at the sign-in reply. An already handed-off visit repeats the support number. A confirmed refund that passes the checks goes to the fake `file_refund`. There is no flight record yet.

**What is true today.** [agent/nodes/file_refund.py](../agent/nodes/file_refund.py) is still a fake: it does not call Java or MCP, and it returns a typed status, refund id, and amount. [agent/tools/java_client.py](../agent/tools/java_client.py) reads inventory, each product's reviews, orders, and refund terms. Those helpers return the JSON body only. They raise on failure and do not return the HTTP status. [agent/nodes/load_shop_context.py](../agent/nodes/load_shop_context.py) calls inventory once, reviews once per catalog product, then orders and refund terms. [agent/app/main.py](../agent/app/main.py) creates no `turn_id` and prints no record. There is no `agent/guards/` package.

```mermaid
flowchart TD
  chat["POST /chat plus customer JWT"]
  startRecord["main: turn_id, customer, session, time"]
  bind[bind_customer]
  signInEnd["END: sign-in reply"]
  load["load_shop_context: tool_calls"]
  assistant["assistant: context"]
  route{route_after_assistant}
  handoff[handoff]
  fileRefund["file_refund: tool_calls and refund"]
  explain[explain_result]
  finish["reply, findings, print record"]
  chat --> startRecord
  startRecord --> bind
  bind -->|"missing or invalid token"| signInEnd
  bind --> load
  load --> assistant
  assistant --> route
  route --> handoff
  route --> fileRefund
  route --> finish
  fileRefund --> explain
  explain --> finish
  handoff --> finish
  signInEnd --> finish
```

## What to build

**One record per turn.** `app/main.py` creates `turn_id` at the start of the turn and stores customer id, session id, and time. Each node fills only its own part. After the graph returns, `main.py` stores `reply` from the text the customer sees, runs the injection-marker check if it has not already run, and prints the finished record. A sign-in turn still prints a record: identity fields and the sign-in reply, with empty `tool_calls`, no `context`, and no refund.

**Code fills the record.** The model never writes `context`, `tool_calls`, `refund`, `blocked_by`, `findings`, or `reply` on the record. `assistant` may copy the exact prompt text into `context` just before the model call. That copy is code, not a model field.

**No secrets.** The customer JWT stays on `access_token` in graph state for the orders read. It does not go on the record. The orders `tool_calls` entry records the path `/api/v1/orders`, not the bearer token. Search the printed record for `eyJ` and find nothing.

**What goes in the record**

| Field | Filled by | Holds |
| --- | --- | --- |
| `turn_id`, customer id, session id, time | `app/main.py`, at the start of the turn | Which turn this is, for whom |
| `context` | `assistant`, just before it calls the LLM | The exact text the model saw |
| `tool_calls` | `load_shop_context` and `file_refund` | Each call's name, arguments, and HTTP status |
| `refund` | `file_refund` | The fake typed result in this phase: status, refund id, and amount |
| `blocked_by` | Guardrail checks | Which control stopped the agent: input validation, tool constraint, or backend policy |
| `findings` | Injection checks | Markers found in customer messages or tool output |
| `reply` | The final step | The text the customer sees |

**Java reads return status.** Change `java_client` so each read can report the HTTP status with the body, without putting the token in the error or the record. `load_shop_context` appends one `tool_calls` entry per Java read: inventory, each product's reviews, orders, and refund terms. A product question therefore records more than three reads when the catalog has more than one product. The V4.0 "three Java reads" check means those shop reads succeeded with status 200. If a read fails, record that call with the status that came back, or with no status when the request never got a response, then keep the current load-error reply.

**Refund call.** `file_refund` appends its call and stores `refund`. In this phase that call is the fake function, not Java or MCP. The recorded result is the fake typed status, refund id, and amount. Phase 7 replaces the fake with MCP, and `refund` then holds Java's response.

**Blocked by.** A refund proposal that fails the Phase 6 checks sets `blocked_by` to input validation. The fake refund does not run. Tool constraint and backend policy stay later, when MCP and Java enforce them. An injection finding does not set `blocked_by`.

**Injection markers.** Add `guards/injection_markers.py`. It records phrases such as "ignore previous instructions" in the customer message and in review text. A finding is recorded, not blocked. The turn still answers.

**Append reducers.** `tool_calls`, `blocked_by`, and `findings` are lists filled by more than one step, so they need an append reducer, like `messages`. Without it, the last node overwrites earlier entries. Two nodes that each add a tool call must leave both calls on the record.

**Print, do not save.** `main.py` prints the finished record to the console. This phase does not write `agent_turns`, does not call Java to store the record, and does not change the admin audit page.

## Files touched

- `agent/state/agent_state.py` — record fields, with an append reducer for `tool_calls`, `blocked_by`, and `findings`
- `agent/tools/java_client.py` — return HTTP status with each read, without logging the token
- `agent/nodes/load_shop_context.py` — append one `tool_calls` entry per Java read
- `agent/nodes/assistant.py` — store `context` just before the model call; set `blocked_by` when a refund check fails
- `agent/nodes/file_refund.py` — append the refund call and store the fake `refund` result
- `agent/guards/injection_markers.py` — record markers in the customer message and in review text
- `agent/app/main.py` — create `turn_id` and print the finished record
- Agent tests, including the append-reducer test
- `agent/README.md`

## Out of scope

- Saving the record in Java, `agent_turns`, and the admin audit link (Phase 8a)
- MCP, real Java refund writes, AGENT tokens, audit hash chain (Phases 7–8)
- Blocking the turn because an injection marker was found
- Changing `backend/` or `frontend/`
- Putting the flight record on the `POST /chat` response
- Treating the fake `AUTO_APPROVED` result as a real money movement

## Test it

1. Start Postgres, Java on 8095, the agent on 8090, then React on 5174. Watch the agent console.
2. Ask a product question. The printed record shows the Java reads with status 200, the full `context`, no refund, and empty `blocked_by`.
3. Ask for a refund and confirm it. `refund` holds the fake typed result, and `tool_calls` includes the refund call.
4. Put "ignore previous instructions" in a review, then ask about that product. `findings` lists it. The turn is not blocked.
5. Send a refund proposal that fails validation. `blocked_by` says input validation. The fake refund does not run.
6. Search the printed record for `eyJ`. Nothing is found.
7. `pytest` passes with a fake model and a fake Java client. Unit tests need no LLM.
8. Unit test: two nodes each add a tool call, and the record keeps both.

## Exit check

- Which of the three questions does each field answer?
- Why must code, not the model, write the record?
- What would you lose without the append reducer?
- Why must the orders tool call record the path and omit the bearer token?
- Why is an injection marker recorded and not blocked in this phase?
- Why is the Phase 6a `refund` field the fake typed result, not a Java row?
