# Phase 8: Java-issued AGENT token, key pair and kill switch

Written against the CartGenie code on 2026-12-28, with Phase 7 built. Nothing in the CartGenie folder was changed.

**Goal:** only Java can create tokens, an admin can stop agent refunds in seconds while chat keeps working, and you can clear audit test rows on your own machine.

Ports: Java **8095**, agent **8090**, React **5174**, Postgres **5436**.

## The short version

1. **Java issues the `AGENT` token.** The agent stops signing it and asks Java for it just before each refund.
2. **Both tokens move to a key pair.** Java signs with a private key. The agent and `mcp-refund` hold only the public key, which can check a token but not create one. `JWT_SECRET` disappears.
3. **A kill switch** lets an admin turn agent refunds off. Java checks it twice.
4. **Audit hashing is not built.** It is described at the end as an optional extra, off by default. Instead, this phase adds a setting that lets you delete audit rows in development.

You also need one thing the earlier plans missed: **a service key that proves the agent is the one asking for the `AGENT` token**. The reason is in "Two proofs, not one" below.

## What the code does today

| Area | Today | What it means for Phase 8 |
| --- | --- | --- |
| Token creation | `agent/refund/stand_in_token.py` signs the `AGENT` token with `JWT_SECRET` | Delete this file. Java takes over |
| Shared secret | `JWT_SECRET` is held by Java, the agent and each `mcp-refund` child | Any of them could sign an `ADMIN` login |
| Default secret | `application.yml`, `agent/config.py` and `.env.example` all contain the same fallback value, which is also in git | Remove all three. Missing keys must stop startup |
| `AGENT` checks in Java | Audience `refund-mcp` and matching `userId`, in `JwtService.isAgentTokenAllowed` | Already right. Keep it |
| Refund path for the agent | `RefundRequestService.fileForAgent` | Add the switch check as its first line |
| Policy changes | `RefundPolicyService.update` writes **no audit row** | Raising the auto-refund limit to 100 leaves no trace. Fix it in this phase |
| Refusals from Java | `refund_client._error` keeps the message and drops the rest of the body | The agent cannot tell "switched off" from any other 403 |
| Handoff | A handoff marks the visit `handed_off`, and later messages never reach the model | Using it for the kill switch would end the chat. See "What the customer sees" |
| Audit rows | A trigger refuses `UPDATE` and `DELETE` on `audit_logs` | Turning hashing off is not enough to delete rows |
| Migrations | `V015` is the latest | New ones start at `V016` |

## Words you need

**Zero trust** means no step relies on the previous step having checked. The agent, `mcp-refund` and Java each check the token themselves, even though the same token was checked a moment ago. If one of them has a bug, the next still holds.

**Signing** proves who wrote a token and that nobody changed it. It does not hide the contents. Anyone can read a JWT.

**Symmetric signing (HS256)** uses one secret for both signing and checking. It is like a rubber stamp: to compare a stamp you need the same stamp, and then you can also stamp things yourself.

**Asymmetric signing (RS256)** uses two related keys. The private key signs. The public key can only confirm that the private key signed. You can hand the public key to anyone.

**Token exchange** means swapping one token for a narrower one. The customer's login token can do everything the customer can. The `AGENT` token can only file a refund, for that customer, for 5 minutes.

**Fail closed** means that when a safety check cannot run, the answer is no.

## Who holds what

| | Phase 7 | Phase 8 |
| --- | --- | --- |
| Java | `JWT_SECRET` | Private key and public key |
| Agent | `JWT_SECRET` | Public key, and the exchange key |
| `mcp-refund` | `JWT_SECRET` and one `AGENT` token | Public key and one `AGENT` token |
| Browser | The customer's login token | The same |
| Who can create an `ADMIN` login? | All three programs | Only Java |

The last row is the reason for the whole phase.

## The new flow

```mermaid
sequenceDiagram
  participant B as React
  participant A as Agent
  participant M as mcp-refund child
  participant J as Java
  participant D as Postgres
  B->>A: "yes" with customer JWT
  A->>A: Check JWT with public key, validate proposal
  A->>J: POST auth/agent-token with customer JWT and exchange key
  J->>D: Read the kill switch
  alt switch off
    J-->>A: 403 with code AGENT_REFUNDS_OFF
    A-->>B: Support number, chat stays open
  else switch on
    J-->>A: 5-minute AGENT token
    A->>M: Start process, token in its environment
    M->>M: Check token with public key
    M->>J: POST refund-requests with AGENT token
    J->>J: Check signature, audience, customer
    J->>D: Read the kill switch again
    J->>D: Refund row and audit row
    J-->>M: Status
    M-->>A: Result, process exits
    A-->>B: Reply
  end
```

The tool, its description and its schema do not change, so **`tool_pin.json` must not change either**. If the pin test fails during this phase, you changed something you did not mean to.

## Part 1: Java issues the AGENT token

Add `POST /api/v1/auth/agent-token`. It has no request body. Everything it needs comes from the caller's token, so there is no customer id for anyone to tamper with.

The token keeps the claims you already use: `sub` (email), `userId`, `role` `AGENT`, `aud` `refund-mcp`, `iat`, and `exp` 5 minutes later. The response holds the token and its expiry.

### Two proofs, not one

In Phase 7 only a program holding `JWT_SECRET` could make an `AGENT` token. If Java now gives one to anyone with a customer JWT, a customer could copy their own login token from the browser, call the new address, and file refunds directly. That skips the conversation, the confirmation and the flight record. Java's money rules would still hold, but the agent would no longer be the only way in.

So Java needs two answers:

| Question | Proof |
| --- | --- |
| Who is the refund for? | The customer's JWT |
| Who is asking? | A service key that only the agent has |

This is a known rule, not something special to CartGenie. The [token exchange standard, RFC 8693](https://www.rfc-editor.org/rfc/rfc8693), warns in section 2.1 that without authenticating the calling program, a stolen token can be turned into other tokens.

You already built this pattern for the flight recorder. Do the same again:

- A new long random value, for example `AGENT_EXCHANGE_KEY`, sent in its own header.
- Compare it with the constant-time `keysMatch` that `AgentRecorderFilter` already has. Move that method somewhere both can use it.
- No default. A missing key means no tokens are issued.
- Do **not** reuse `AGENT_RECORDER_KEY`. That key can only add records, and should stay that weak.
- Do not pass it to `mcp-refund`.
- Add its names to `SECRET_KEYS` in `observability/tracing.py`.

Unlike the recorder, the key must not replace the login. The customer from the JWT stays the current user, and the key is an extra condition on this one address.

### Checks, in order

1. The JWT is valid. Otherwise 401.
2. The role **in the token is exactly `CUSTOMER`**. Otherwise 403.
3. The exchange key matches. Otherwise 403.
4. The kill switch is on. Otherwise 403 with the code described in Part 3.
5. Issue the token.

**The trap in check 2.** `hasRole('CUSTOMER')` is not enough. Your role hierarchy says an admin is also a manager, and a manager is also a customer, so an admin's token would pass. Compare the role itself in the service, as `UserService` does for `ADMIN`. This also refuses an `AGENT` token, which matters: otherwise a stolen one could renew itself forever.

**The trap in `SecurityConfig`.** Only the listed `/auth` addresses have rules. A new one falls through to "any signed-in user". Add an explicit rule for it.

### The agent side

Replace `stand_in_token.py` with a small client, for example `refund/agent_token.py`. It should return a typed result rather than raise:

| Result | What `file_refund` does |
| --- | --- |
| Token | Starts `mcp-refund`, as today |
| Refused, switched off | No child process. Reply with the support number |
| Refused, any other reason | No child process. "The refund could not be filed" |
| Java unreachable or timed out | No child process. "The refund could not be filed" |

Compare the last row with Phase 7. A timeout **after** the refund was sent means "I could not confirm". A timeout while asking for a token is different: nothing has been sent, so it is safe to say it was not filed.

Ask for the token inside `file_refund`, right before starting the child, so its 5 minutes start as late as possible. Keep it in a local variable, never in graph state, because state is traced to Langfuse.

## Part 2: The key pair

### Create the keys

Do this from the repo root. **Add `*.pem` to `.gitignore` first.** It is not there today.

```bash
mkdir -p backend/keys keys
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out backend/keys/jwt-private.pem
openssl pkey -in backend/keys/jwt-private.pem -pubout -out keys/jwt-public.pem
chmod 600 backend/keys/jwt-private.pem
```

The first line of the private file should read `BEGIN PRIVATE KEY`. If it says `BEGIN RSA PRIVATE KEY`, it is an older format that the Java reader suggested below does not accept.

### Settings

| Setting | Read by | Value |
| --- | --- | --- |
| `JWT_PRIVATE_KEY_PATH` | Java | Full path to the private file |
| `JWT_PUBLIC_KEY_PATH` | Java and agent, then passed to `mcp-refund` | Full path to the public file |

- **Store paths, not the keys themselves.** A key file has many lines, and your `DotEnvLoader` reads `.env` one line at a time.
- **Use full paths.** Java starts in `backend/`, the agent in `agent/`, and the child in `mcp-refund/`, so a relative path points to three different places.
- **Your folder path contains spaces.** Read the file with plain `Path.of(...)` in Java, not a `file:` address, which would need the spaces encoded.
- **No fallback.** Java and the agent should refuse to start without their key. Otherwise a missing public key looks like "every customer is signed out", which is hard to diagnose.

### Java

- Spring Security already on your classpath has `RsaKeyConverters`, which reads both files.
- Sign with the private key and **name the algorithm**: `signWith(privateKey, Jwts.SIG.RS256)`. Without it, JJWT picks by key size. In a test with your version (0.12.5), a 3072-bit key produced `RS384`, which Python would then refuse.
- Check with `verifyWith(publicKey)`. In the same test, an old `HS256` token was refused with a `JwtException`, which your filter already treats as "not signed in".
- `JwtProperties` changes shape, so `JwtServiceTest` and `JwtAuthenticationFilterTest` need a test key pair. Generate one in the test. Do not read your real files.

### Python

- In `bind_customer.py` and `token_check.py`, pass the public key and `algorithms=["RS256"]`. **Only** `RS256`.
- Never build that list from the token's own header, and never put `HS256` beside `RS256`. The token would then help choose how it is checked. The [PyJWT documentation](https://pyjwt.readthedocs.io/en/stable/algorithms.html) warns against both.
- RS256 needs the `cryptography` package. Your venv already has 51.0.1, but `requirements.txt` does not list it. Add it, so a fresh install works.
- In `refund_client.py`, replace `JWT_SECRET` in the child's environment with `JWT_PUBLIC_KEY_PATH`.
- `make_token` in `conftest.py` signs with the default secret, and most tests use it. Give the tests their own key pair there, and most of them need no other change.

### The switch-over

Java, the agent and `mcp-refund` must change together. Restart Java first, then the agent. Login tokens issued before the restart stop working, but customers should not notice: refresh tokens are not JWTs, `httpClient.ts` refreshes on a 401, and `assistantApi.ts` refreshes when the agent replies "Please sign in".

### What the key pair does not solve

On your laptop, the agent and Java run as the same user and read the same `.env`. A fully hacked agent could still open the private key file. The key pair means the agent is never **given** the power to sign. Real separation needs different users, containers or a key service. That is a deployment step, not part of this phase, but you should be able to explain it.

## Part 3: The kill switch

**What it is.** One true or false column, `agent_refunds_enabled`, on the existing single-row `refund_policy` table.

**Why the levers you have are not enough:**

| Lever | Why it falls short |
| --- | --- |
| Stop the agent | All chat stops too |
| Set the auto-refund limit to 0 | The agent still files requests, and managers must handle each one |
| **Kill switch** | Only new agent refunds stop |

**Migration `V017`.** Add the column as `NOT NULL DEFAULT FALSE`. Off is the safe starting point, like the auto-refund limit starting at 0. After this migration **agent refunds stop until you turn them on**. That is expected, and it gives you your first test.

### Its own address

Use a separate address such as `PUT /api/v1/refund-policy/agent-refunds`, with `enabled` and a required `reason`. Do not add the field to the existing policy update, for two reasons:

- The Policy tab's **Save rules** button sends every field. If an admin had that tab open since before the switch was turned off, saving a new refund window would silently turn agent refunds back on.
- An emergency control should be one deliberate action with a reason, not one field in a form.

Three places must say admin only: the `SecurityConfig` rule, `@PreAuthorize`, and the service. The existing `PATCH /refund-policy` rule does not cover the new address.

### Checked twice

1. **When Java issues the token.** Off means no token and no child process.
2. **At the start of `fileForAgent`.** A token issued at 10:00 still works at 10:04. If the switch went off at 10:01, only this second check stops it.

The first check saves work. The second is the real control. Staff refunds must not look at the switch at all.

**If the setting cannot be read,** `RefundPolicyService.load()` already throws when the row is missing, so nothing is issued or filed. That is failing closed. Never write something like "if missing, assume on".

### Tell the agent which refusal it was

Java's error body has a status and a message. The agent would have to search the message for words, and that breaks when someone rewrites it. Add an optional `code` field to `ErrorResponse`, filled here with `AGENT_REFUNDS_OFF`, and use a dedicated exception so other 403s are unaffected.

Then carry it through the agent. `refund_client._error` drops the response body today, so pass the code along explicitly. Without that, the second check works but the customer gets the generic reply.

### What the customer sees

The learning plan sends this case to the `handoff` node. **I recommend against it.** In your code a handoff marks the visit as finished, and every later message only repeats the phone number. So one refund request while the switch is off would end the chat, which is what the switch is meant to avoid.

Instead, let `file_refund` set the reply and let `explain_result` show it, as it does for other refusals. The graph does not change. The text comes from code and uses `support_phone()` and the session id, for example: "I can't file refunds in chat right now. Please call 1-800-555-0199 and mention session …". Do not mention a switch. Record `backend_policy` in `blocked_by`.

### Audit rows

| Event | Action | Detail |
| --- | --- | --- |
| Switch changed | `AGENT_REFUNDS_SWITCHED` (new) | On or off, and the reason |
| Any refund rule changed | `REFUND_POLICY_CHANGED` (new) | Which fields, old and new value |

The second row closes the gap found in review. The auto-refund limit is as powerful as the switch, so a change to it should leave a trace too. The policy row's id is a number and `entity_id` holds a UUID, so leave `entity_id` empty. It may be null. Write each audit row in the same transaction as the change.

**What the switch does not do.** It does not undo refunds, and managers can still approve or reject waiting requests. A refund already past the second check when you flip the switch will finish.

## Part 4: Deleting audit rows in development

### What blocks you today

`V001` creates a trigger, `audit_logs_insert_only`, that refuses every `UPDATE` and `DELETE`. This has nothing to do with hashing. I tried the following on a scratch Postgres 16 with your audit migrations.

### You can clear space right now

Open a database prompt:

```bash
docker exec -it cartgenie-postgres psql -U cartgenie -d cartgenie
```

**See what is large first.** The flight records may be the bigger table:

```sql
SELECT pg_size_pretty(pg_total_relation_size('audit_logs'))  AS audit,
       pg_size_pretty(pg_total_relation_size('agent_turns')) AS turns;
```

**Remove every audit row.** `TRUNCATE` works today, because a row trigger does not fire for it. It also [returns the disk space immediately](https://www.postgresql.org/docs/current/static/sql-truncate.html):

```sql
TRUNCATE audit_logs;
```

**Remove some rows.** Turn the trigger off inside one transaction, as your own `V004` does:

```sql
BEGIN;
ALTER TABLE audit_logs DISABLE TRIGGER audit_logs_insert_only;
DELETE FROM audit_logs WHERE created_at < now() - interval '7 days';
ALTER TABLE audit_logs ENABLE TRIGGER audit_logs_insert_only;
COMMIT;
VACUUM FULL audit_logs;
```

A plain `DELETE` leaves the file the same size. `VACUUM FULL` is what shrinks it. `agent_turns` has no trigger, so an ordinary `DELETE` works there. Orders, refunds and balances are not affected by either. All of this is permanent, so check the `WHERE` with a `SELECT count(*)` first.

### The setting you asked for

To avoid the `ALTER` lines each time, add `AUDIT_DELETE_ALLOWED`, **false by default**. You set it to `true` in your own `.env`.

1. **Migration `V016`:** replace the one trigger with two, `audit_logs_no_update` and `audit_logs_no_delete`, both using the existing `reject_row_mutation()` function. Do not edit `V001`. Flyway refuses to start if an applied migration changes.
2. **At startup,** after Flyway, Java turns `audit_logs_no_delete` off when the setting is true, and **on** when it is false or missing. Setting it both ways matters: the trigger's state lives in the database, so if Java only ever turned it off, removing the setting would not restore protection.
3. Log a clear warning when deletes are allowed.

Splitting the trigger means you can delete test rows but still not edit one. After step 1, use the new trigger name in the SQL above.

Do not add a delete button or address. Deleting stays something you do in the database.

## Build it in this order

Each step changes one thing, so a failure has one likely cause.

**Before you start:** commit your current work. At least ten files have uncommitted changes. Also finish the five Phase 7 checks if any are left, because steps 2 to 5 change the same code.

1. **Audit deletes.** `V016` and the startup setting. It is independent of everything else.
2. **Kill switch in Java.** `V017`, the column, address, audit rows, and the check in `fileForAgent`. The agent still signs its own token, so you can test the second check alone.
3. **Kill switch in the agent.** The `code` field, carried through `refund_client`, and the customer reply.
4. **Java issues the token, still with the old secret.** The new address, the exchange key and the first switch check. The agent asks instead of signing. Delete `stand_in_token.py`.
5. **Key pair.** Java, the agent, `mcp-refund` and the test helpers together.
6. **Remove `JWT_SECRET`.** From `application.yml`, `config.py`, `.env`, `.env.example` and the README. Search the repo until only old plan documents mention it.
7. **Admin page.** A switch with a reason box on the Policy tab, separate from **Save rules**. That tab also still says "These rules are for a later agent", which is no longer true.

Step 4 comes before step 5 on purpose. If you change who signs and how it is signed at once, a "token refused" could mean either.

## Files touched

**New**

- Two Flyway migrations: `V016` for the split audit trigger, and `V017` for the switch column
- Java: agent token address and service method, switch request type, "agent refunds off" exception, exchange key setting, audit trigger startup step
- `agent/refund/agent_token.py`
- `backend/keys/jwt-private.pem` and `keys/jwt-public.pem`, neither committed

**Changed in Java**

- `JwtService`, `JwtProperties`, `application.yml`
- `SecurityConfig`, `AuthController` or a small new controller
- `RefundPolicy`, `RefundPolicyService`, `RefundPolicyController`, `RefundPolicyResponse`
- `RefundRequestService`, `AuditService`, `ErrorResponse`, `GlobalExceptionHandler`
- `AgentRecorderFilter`, only to share `keysMatch`

**Changed in Python**

- `config.py`, `nodes/bind_customer.py`, `nodes/file_refund.py`, `mcp_client/refund_client.py`, `observability/tracing.py`, `requirements.txt`
- `mcp-refund/app/token_check.py`
- `tests/conftest.py`, `test_token_check.py`, `test_refund_client.py`, which today asserts that `JWT_SECRET` **is** passed to the child, and `test_stand_in_token.py`, which goes away

**Changed elsewhere**

- `AdminPage.tsx`, `refundApi.ts`, `types/shop.ts` (admin page)
- `.gitignore`, `.env.example`, `README.md`

**Deleted:** `agent/refund/stand_in_token.py`

## Test it

**Audit deletes**

1. With the setting missing, `DELETE FROM audit_logs` is refused.
2. With it `true` and Java restarted, the delete works and an `UPDATE` is still refused.
3. Remove the setting and restart. The delete is refused again.

**Kill switch**

4. Right after the migration, an agent refund is refused and no refund row appears.
5. A manager, a customer and an `AGENT` token cannot change the switch. An admin can, and one audit row appears with the reason.
6. A change with no reason is refused.
7. **The main test:** get an `AGENT` token, turn the switch off, then send the refund with that token. Java refuses.
8. With the switch off, ask for a refund in chat and confirm it. You get the phone number, no `mcp-refund` process starts, and the flight record shows `backend_policy`. **In the same visit,** ask a product question. It is answered normally.
9. With the switch off, a manager can file a refund and approve one that is waiting.
10. Open the Policy tab, turn the switch off from a second window, then press **Save rules** in the first. The switch stays off.
11. In a test database, delete the `refund_policy` row. Agent refunds are refused.
12. Change the auto-refund limit. An audit row shows the old and new value.

**Issuing the token**

13. A customer JWT without the exchange key, or with a wrong one, gets no token.
14. The exchange key with no JWT gets no token.
15. Admin, manager and `AGENT` tokens with a correct exchange key get no token.
16. The new token has audience `refund-mcp`, role `AGENT`, the right customer, and expires in 5 minutes.
17. Stop Java before confirming a refund. The reply says it could not be filed, and no child process starts.

**Key pair**

18. Login, refresh, chat and a refund all work after the switch-over.
19. A token signed with the old secret is refused by Java, by `bind_customer` and by `token_check`.
20. A token signed with a **different** private key is refused by all three.
21. Edit the role inside a real token without signing it again. All three refuse it.
22. An `AGENT` token sent to `/chat` is refused, and so is a customer token placed in the `mcp-refund` environment.
23. The child's environment holds no `JWT_SECRET`, no private key path and no exchange key.
24. Start the agent without the public key. It stops with a clear message.
25. Run `git status`. No `.pem` file is listed.
26. Search logs and flight records for `eyJ`. Nothing is found.

**Still true from Phase 7**

27. The tool pin is unchanged, another customer's order returns 404, and an amount over the cap is refused.

## Two small wording fixes

These came from tracing your second-session test. They are optional and separate from Phase 8.

- **An order already refunded.** The agent stops this itself with "Only a paid order can be refunded." A customer who did pay may find that confusing. "That order already has a refund" is clearer.
- **"An order can have only one refund."** If a manager rejects the request, the customer may ask again. "Only one refund request can be open at a time" fits the waiting case better.

The customer also hears about a waiting request only after answering every question and confirming, because the order data sent to the agent does not say a request is waiting. Adding a `refundPending` flag to `OrderResponse` would let the agent say so at the start. Java's check stays as the final word.

## Optional extra: audit hashing, off by default

**Do not build this now.** You asked for it to be configurable and off, and the simplest way to have it off is not to write it yet. When you want it, add it behind `AUDIT_HASH_ENABLED`, false by default. I left the setting out of the steps above, because a setting that does nothing is misleading.

**The idea.** Each audit row stores a hash of its own contents plus the hash of the row before it. Changing or removing a row in the middle breaks the link to the next one. An admin-only `GET /api/v1/audit-logs/verify` walks the chain and reports the first break.

**How it works with deleting rows**

- The two settings contradict each other: any deleted row looks like tampering. Java should **refuse to start if both are true**.
- **Turning it on after you deleted rows is safe if the chain starts fresh.** Older rows keep empty hashes and are not covered. The first new row starts from a fixed value, and verify begins there.
- If it is turned off and on again, the rows written in between have no hash. Start a new chain each time, with its own chain id, rather than joining across the gap. The simplest choice in development is to `TRUNCATE` first.

**Four traps to know before you build it**

- **Two rows at once.** Two transactions could read the same "last row" and both link to it. Take a database lock around the insert.
- **Order.** `created_at` is not a safe order, because two rows can share a time. Use a sequence number.
- **Time precision.** Java's clock can carry more digits than Postgres stores. Round before hashing, or an untouched row fails verification after being read back.
- **The end of the chain.** Removing the newest rows leaves a shorter chain that still verifies. Catching that needs the latest hash or row count kept somewhere else.

**Phase 8a without hashing.** The `AGENT_TURN` audit row, the link from audit to turn, and `turn_id` on refunds all work without a chain. Storing the record's own hash is optional too. Without a protected audit row, someone who edits a record could edit its hash as well.

## Out of scope

- Audit hashing and the verify address, as above
- `turn_id` on refunds, the `AGENT_TURN` audit row and record clean-up (Phase 8a)
- Rate limits (decide in Phase 9) and the payments switch (Phase 10)
- Replacing keys on a schedule, which needs a key id in each token so old and new keys can overlap
- Limiting the `AGENT` token to one order. Today a stolen one could file refunds on any of that customer's paid orders for 5 minutes, within Java's rules. Adding an order id claim would narrow that

## Exit check

- Why can the agent check a token but no longer create one? Which file would an attacker need?
- Why would a key pair for only the `AGENT` token have left the main problem in place?
- What does the exchange key prove that the customer's JWT does not? What could a customer do without it?
- Why is `hasRole('CUSTOMER')` the wrong check for issuing the token?
- If someone steals an `AGENT` token, what can they do, what can't they do, and for how long?
- Why does Java check the switch twice, and which check is the real control?
- What happens if Java cannot read the switch, and why is that the right answer?
- Why does the switch have its own address instead of being a field in **Save rules**?
- Why does the customer get a reply and not a handoff when the switch is off?
- Why is a timeout while getting the token worded differently from a timeout while filing?
- Why does turning hashing off not let you delete audit rows? What does?
- If hashing is turned on later, which rows does it protect?

## What was checked

- **Read:** the Java, agent, `mcp-refund` and admin page code, and migrations `V001` to `V015`.
- **Tried on a scratch machine:** JJWT 0.12.5 and PyJWT 2.15.1 with a key pair and with old tokens, and the audit trigger, `TRUNCATE` and split-trigger behaviour on Postgres 16.
- **Not checked:** your live database, and the finished Phase 8 flow, which does not exist yet.
