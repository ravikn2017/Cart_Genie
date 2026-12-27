# Phase 7a: Save the flight record

This is the first build step from [CartGenie shopping assistant Phase 7 V_5.0.md](CartGenie%20shopping%20assistant%20Phase%207%20V_5.0.md), plus the admin view that V5.0 left for Phase 8a. After a signed-in `POST /chat` turn, the agent posts the flight record to Java. Java stores one row. An admin can list turns and open one record. Refunds stay the Phase 6 fake. There is no MCP, no real refund write, and no hash.

The Phase 6a record already exists. [agent/app/main.py](../agent/app/main.py) builds it in `_flight_record` and the print line is commented out. Remove that print. Save the record instead.

One correction from the V5.0 note: the next migration is **V015**, not V014. [V014__ledger_top_up.sql](../backend/src/main/resources/db/migration/V014__ledger_top_up.sql) already exists.

Java is **8095**. The agent is **8090**. React is **5174**.

```mermaid
sequenceDiagram
  participant Chat as POST /chat
  participant Main as main.py
  participant Java as POST /api/v1/agent-turns
  participant Db as agent_turns
  Chat->>Main: graph finished, reply known
  alt no signed-in customer
    Main-->>Chat: reply only
  else customer present
    Main->>Main: mask_data, own try, 2s timeout
    Main->>Java: X-Agent-Recorder-Key plus record JSON
    Java->>Db: insert one row
    Java-->>Main: 201 or error
    Main-->>Chat: reply even if save failed
  end
```

## Table

New script `backend/src/main/resources/db/migration/V015__agent_turns.sql`:

- `id` UUID, Java's own key
- `turn_id` UUID, unique. A second post of the same turn returns 409 and leaves the first row unchanged
- `customer_id` UUID, `session_id` text, `turn_time` timestamptz, copied from the record for lookup
- `record` text, the exact JSON body that was posted. Not JSONB, so key order stays the bytes Phase 8a will hash
- `created_at` timestamptz

No insert-only trigger. The record holds customer messages, so it must be deletable later.

## Service key

Store `AGENT_RECORDER_KEY` in the repo-root `.env`. Put the name in `.env.example` with no value. Java reads `AGENT_RECORDER_KEY` from the environment with no default. If it is missing or blank, every record post is refused.

The agent sends the key in header `X-Agent-Recorder-Key`. A new filter accepts that key only on `POST /api/v1/agent-turns` and grants authority `AGENT_RECORDER`. Compare with `MessageDigest.isEqual`. A customer, staff, or `AGENT` JWT on this path is refused. The key must not open any other address. Do not pass the key to `mcp-refund`.

[SecurityConfig.java](../backend/src/main/java/com/cartgenie/config/SecurityConfig.java) requires `AGENT_RECORDER` for this POST. The agent still cannot read, change, or delete records. There is no PATCH or DELETE for anyone.

## Java write

New entity, repository, service, and controller. The controller stores the raw request body as `record`, and reads `turn_id`, `customer_id`, `session_id`, and `time` from that JSON for the lookup columns. Reject a missing customer id, a missing turn id, or a body over 1 MiB. A duplicate `turn_id` returns 409. Java's generated `id` is the primary key, so a repeat cannot overwrite the first row through `save()`.

## Agent send

New small module, for example `agent/observability/record_client.py`. After the reply is known, `main.py` skips the save when there is no signed-in customer. Otherwise it runs the record through `mask_data` in `observability/tracing.py`, posts it with a 2 second timeout, and catches every save error. A failed save logs a short line with neither the record nor the key. `/chat` still returns only `{ "reply": "..." }`.

If the graph itself crashes, there is no record. That gap stays.

## Admin view

V5.0 left the admin view for Phase 8a because it was tied to the `AGENT_TURN` audit row and the hash. Bring only the view forward, so a saved record can be opened without SQL.

- `GET /api/v1/agent-turns` returns the newest turns: `turn_id`, `customer_id`, `session_id`, `turn_time`, `created_at`. No full `record` in the list.
- `GET /api/v1/agent-turns/{turnId}` returns that one row, including the stored `record` text.
- Both reads are `ADMIN` only. A customer, store manager, `AGENT` token, or the recorder key is refused.
- Add a **Turns** tab on [frontend/src/pages/Admin/AdminPage.tsx](../frontend/src/pages/Admin/AdminPage.tsx), next to Audit. The list shows time, customer id, and turn id. Opening a turn shows the record: context, tool calls, refund, `blocked_by`, findings, and reply.
- Do not add an `AGENT_TURN` audit row, a hash check, or a "record removed" state. Those stay in Phase 8a.

## Tests

- A signed-in product question creates one `agent_turns` row. A signed-out message creates none.
- A missing or wrong service key is refused. Customer, admin, and `AGENT` tokens on the same address are refused.
- The service key cannot file a refund, read orders, or read the audit log.
- The same `turn_id` twice returns 409, and the first record is unchanged.
- A wrong key in the agent, or Java down for this address, still returns the chat reply and logs an error.
- Search the saved `record` text for `eyJ`. Nothing is found.
- Ask a question, then open Admin, Turns, as an admin. The turn is listed, and opening it shows what the agent saw, decided, and called.
- A store manager, a customer, the recorder key, and an `AGENT` token cannot list or open a record.
- In the browser, confirm the Turns tab and one opened record.

## Out of scope

- MCP, the stand-in `AGENT` JWT, and real refund writes
- The hash chain, kill switch, `AGENT_TURN` audit row, `turn_id` on refunds, and a deletion rule
- Changing the fake refund or the chat reply
