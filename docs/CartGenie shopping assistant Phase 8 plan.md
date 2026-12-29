# Phase 8: Java-issued AGENT token, key pair and kill switch

Written against the CartGenie code after Phase 7. This is the implementation plan for Phase 8.

**Goal:** only Java can create tokens, an admin can stop agent refunds in seconds while chat keeps working, and you can clear audit test rows on your own machine.

Ports: Java **8095**, agent **8090**, React **5174**, Postgres **5436**.

## The short version

1. **Java issues the `AGENT` token.** The agent stops signing it and asks Java for it just before each refund.
2. **Both tokens move to a key pair.** Java signs with a private key. The agent and `mcp-refund` hold only the public key, which can check a token but not create one. `JWT_SECRET` disappears.
3. **A kill switch** lets an admin turn agent refunds off. Java checks it twice.
4. **Audit hashing is not built.** This phase adds a setting that lets you delete audit rows in development.

You also need **a service key that proves the agent is the one asking for the `AGENT` token**.

## What the code did before this phase

- Token creation: `agent/refund/stand_in_token.py` signed the `AGENT` token with `JWT_SECRET`. That file is deleted. Java takes over.
- Shared secret: `JWT_SECRET` was held by Java, the agent and each `mcp-refund` child. Any of them could sign an `ADMIN` login.
- Default secret: `application.yml`, `agent/config.py` and `.env.example` all contained the same fallback value. Missing keys now stop startup.
- `AGENT` checks in Java: audience `refund-mcp` and matching `userId`, in `JwtService.isAgentTokenAllowed`. Kept.
- Refund path for the agent: `RefundRequestService.fileForAgent`. The switch check is its first line.
- Policy changes: `RefundPolicyService.update` wrote no audit row. This phase writes `REFUND_POLICY_CHANGED`.
- Refusals from Java: `refund_client._error` kept the message and dropped the rest of the body. `ErrorResponse` now has an optional `code`.
- Handoff: a handoff marks the visit `handed_off`. Using it for the kill switch would end the chat. The kill switch reply does not hand off.
- Audit rows: a trigger refused `UPDATE` and `DELETE` on `audit_logs`. `V016` splits that trigger.
- Migrations: `V015` was the latest. New ones are `V016` and `V017`.
- `.gitignore` now ignores `*.pem`.
- Policy tab said "These rules are for a later agent."
- Role hierarchy: `hasRole('CUSTOMER')` is not enough, because an admin is also a manager and a manager is also a customer.

## Words you need

- **Zero trust:** no step relies on the previous step having checked. The agent, `mcp-refund` and Java each check the token themselves.
- **Signing:** proves who wrote a token and that nobody changed it. It does not hide the contents.
- **HS256:** one secret for both signing and checking.
- **RS256:** private key signs. Public key can only confirm.
- **Token exchange:** swap the customer login token for a narrower 5-minute `AGENT` token that can only file a refund for that customer.
- **Fail closed:** when a safety check cannot run, the answer is no.

## Who holds what

- Phase 7: Java, agent and `mcp-refund` all held `JWT_SECRET`. All three could create an `ADMIN` login.
- Phase 8: Java holds the private key and public key. The agent holds the public key and the exchange key. `mcp-refund` holds the public key and one `AGENT` token. The browser still holds only the customer login token. Only Java can create an `ADMIN` login.

## The new flow

```mermaid
sequenceDiagram
  participant B as React
  participant A as Agent
  participant M as mcp-refund child
  participant J as Java
  participant D as Postgres
  B->>A: yes with customer JWT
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

The tool, its description and its schema do not change, so `agent/mcp_client/tool_pin.json` stays the same. SHA-256 remains `342f0e7c7085530eee0513942c9f856bb536eda943c1a26f29fdb7deebebd365`.

## Part 1: Java issues the AGENT token

`POST /api/v1/auth/agent-token` has no request body. Everything it needs comes from the caller's token.

The token keeps the claims already used: `sub` (email), `userId`, `role` `AGENT`, `aud` `refund-mcp`, `iat`, and `exp` 5 minutes later. The response holds the token and its expiry.

### Two proofs, not one

If Java gave an `AGENT` token to anyone with a customer JWT, a customer could copy their own login token from the browser, call the new address, and file refunds directly.

Java needs two answers:

- Who is the refund for? The customer's JWT.
- Who is asking? A service key that only the agent has.

- A new long random value, `AGENT_EXCHANGE_KEY`, sent in `X-Agent-Exchange-Key`.
- Compared with the constant-time `KeysMatch.keysMatch` shared with `AgentRecorderFilter`.
- No default. A missing key means no tokens are issued.
- Do not reuse `AGENT_RECORDER_KEY`.
- Do not pass it to `mcp-refund`.
- Its names are in `SECRET_KEYS` in `agent/observability/tracing.py`.

Unlike the recorder, the key must not replace the login. The customer from the JWT stays the current user.

### Checks, in order

1. The JWT is valid. Otherwise 401.
2. The role in the token is exactly `CUSTOMER`. Otherwise 403.
3. The exchange key matches. Otherwise 403.
4. The kill switch is on. Otherwise 403 with `AGENT_REFUNDS_OFF`.
5. Issue the token.

`hasRole('CUSTOMER')` is not enough. The service compares the role itself. This also refuses an `AGENT` token, otherwise a stolen one could renew itself forever.

`SecurityConfig` has an explicit rule for `POST /api/v1/auth/agent-token`. It is `authenticated()`, not `hasRole('CUSTOMER')`.

### The agent side

`agent/refund/agent_token.py` returns a typed result rather than raise:

- Token: start `mcp-refund`.
- Refused, switched off: no child process. Reply with the support number.
- Refused, any other reason: no child process. "The refund could not be filed."
- Java unreachable or timed out: no child process. "The refund could not be filed."

A timeout after the refund was sent means "I could not confirm". A timeout while asking for a token is different: nothing has been sent, so it is safe to say it was not filed.

Ask for the token inside `file_refund`, right before starting the child. Keep it in a local variable, never in graph state.

## Part 2: The key pair

### Create the keys

`*.pem` is in `.gitignore`. From the repo root:

```bash
mkdir -p backend/keys keys
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out backend/keys/jwt-private.pem
openssl pkey -in backend/keys/jwt-private.pem -pubout -out keys/jwt-public.pem
chmod 600 backend/keys/jwt-private.pem
```

The first line of the private file should read `BEGIN PRIVATE KEY`.

### Settings

- `JWT_PRIVATE_KEY_PATH`: Java. Full path to the private file.
- `JWT_PUBLIC_KEY_PATH`: Java and agent, then passed to `mcp-refund`. Full path to the public file.

Store paths, not the keys themselves. Use full paths, because Java starts in `backend/`, the agent in `agent/`, and the child in `mcp-refund/`. The folder path contains spaces, so Java reads the file with `Path.of(...)`. No fallback. Java and the agent refuse to start without their key.

### Java

- Spring Security `RsaKeyConverters`.
- Sign with `signWith(privateKey, Jwts.SIG.RS256)`.
- Check with `verifyWith(publicKey)`. An old HS256 token is refused.
- `JwtServiceTest` and `JwtAuthenticationFilterTest` generate a test key pair in the test.

### Python

- `bind_customer` and `token_check.py` pass the public key and `algorithms=["RS256"]`. Only `RS256`.
- Never build that list from the token's own header, and never put `HS256` beside `RS256`.
- `cryptography` is in `agent/requirements.txt`.
- `refund_client.py` passes `JWT_PUBLIC_KEY_PATH` to the child, not `JWT_SECRET`.
- `make_token` in `agent/tests/conftest.py` signs with a test key pair.

### The switch-over

Java, the agent and `mcp-refund` must change together. Restart Java first, then the agent. Login tokens issued before the restart stop working. Refresh tokens are not JWTs, so the shop can refresh.

### What the key pair does not solve

On this laptop, the agent and Java run as the same user and read the same `.env`. A fully hacked agent could still open the private key file. The key pair means the agent is never given the power to sign. Real separation needs different users, containers or a key service.

## Part 3: The kill switch

One true or false column, `agent_refunds_enabled`, on the existing single-row `refund_policy` table.

**Migration `V017`.** Add the column as `NOT NULL DEFAULT FALSE`. Off is the safe starting point. After this migration agent refunds stop until you turn them on.

### Its own address

`PUT /api/v1/refund-policy/agent-refunds`, with `enabled` and a required `reason`. The field is not on the existing policy update:

- The Policy tab's Save rules button sends every field. An old open tab could silently turn agent refunds back on.
- An emergency control should be one deliberate action with a reason.

Three places say admin only: the `SecurityConfig` rule, `@PreAuthorize`, and the service.

### Checked twice

1. When Java issues the token. Off means no token and no child process.
2. At the start of `fileForAgent`. A token issued at 10:00 still works at 10:04. If the switch went off at 10:01, only this second check stops it.

The first check saves work. The second is the real control. Staff refunds do not look at the switch.

If the setting cannot be read, `RefundPolicyService.load()` throws when the row is missing, so nothing is issued or filed.

### Tell the agent which refusal it was

`ErrorResponse` has an optional `code` field, filled here with `AGENT_REFUNDS_OFF`, from `AgentRefundsOffException`. `refund_client._error` carries the code.

### What the customer sees

Do not use the `handoff` node. `file_refund` sets the reply and `explain_result` shows it. The graph does not change. The text comes from code and uses `support_phone()` and the session id: "I can't file refunds in chat right now. Please call 1-800-555-0199 and mention session …". Do not mention a switch. Record `backend_policy` in `blocked_by`.

### Audit rows

- Switch changed: `AGENT_REFUNDS_SWITCHED`. On or off, and the reason.
- Any refund rule changed: `REFUND_POLICY_CHANGED`. Which fields, old and new value.

The policy row's id is a number and `entity_id` holds a UUID, so `entity_id` is empty. Each audit row is written in the same transaction as the change.

The switch does not undo refunds. Managers can still approve or reject waiting requests.

## Part 4: Deleting audit rows in development

`V001` created trigger `audit_logs_insert_only`, which refused every `UPDATE` and `DELETE`.

`AUDIT_DELETE_ALLOWED` is false by default. Set it to `true` only in the local `.env`.

1. Migration `V016`: replace the one trigger with two, `audit_logs_no_update` and `audit_logs_no_delete`, both using `reject_row_mutation()`.
2. At startup, after Flyway, Java turns `audit_logs_no_delete` off when the setting is true, and on when it is false or missing.
3. Log a clear warning when deletes are allowed.

Splitting the trigger means you can delete test rows but still not edit one. There is no delete button or address.

## Build order

1. Audit deletes. `V016` and the startup setting.
2. Kill switch in Java. `V017`, the column, address, audit rows, and the check in `fileForAgent`.
3. Kill switch in the agent. The `code` field, carried through `refund_client`, and the customer reply.
4. Java issues the token. The new address, the exchange key and the first switch check. The agent asks instead of signing. Delete `stand_in_token.py`.
5. Key pair. Java, the agent, `mcp-refund` and the test helpers together.
6. Remove `JWT_SECRET` from `application.yml`, `config.py`, `.env`, `.env.example` and the README.
7. Admin page. A switch with a reason box on the Policy tab, separate from Save rules.

## Files touched

**New**

- `V016` split audit trigger, `V017` switch column
- Java: agent token address and service method, switch request type, agent-refunds-off exception, exchange key setting, audit trigger startup step
- `agent/refund/agent_token.py`
- `backend/keys/jwt-private.pem` and `keys/jwt-public.pem`, neither committed

**Changed in Java**

- `JwtService`, `JwtProperties`, `application.yml`
- `SecurityConfig`, `AuthController`
- `RefundPolicy`, `RefundPolicyService`, `RefundPolicyController`, `RefundPolicyResponse`
- `RefundRequestService`, `AuditService`, `ErrorResponse`, `GlobalExceptionHandler`
- `AgentRecorderFilter`, only to share `keysMatch`

**Changed in Python**

- `config.py`, `nodes/bind_customer.py`, `nodes/file_refund.py`, `mcp_client/refund_client.py`, `observability/tracing.py`, `requirements.txt`
- `mcp-refund/app/token_check.py`
- `tests/conftest.py`, `test_token_check.py`, `test_refund_client.py`

**Changed elsewhere**

- `AdminPage.tsx`, `refundApi.ts`, `types/shop.ts`
- `.gitignore`, `.env.example`, `README.md`

**Deleted:** `agent/refund/stand_in_token.py`

## Tests

**Audit deletes**

1. With the setting missing, `DELETE FROM audit_logs` is refused.
2. With it true and Java restarted, the delete works and an `UPDATE` is still refused.
3. Remove the setting and restart. The delete is refused again.

**Kill switch**

4. Right after the migration, an agent refund is refused and no refund row appears.
5. A manager, a customer and an `AGENT` token cannot change the switch. An admin can, and one audit row appears with the reason.
6. A change with no reason is refused.
7. Main test: get an `AGENT` token, turn the switch off, then send the refund with that token. Java refuses.
8. With the switch off, ask for a refund in chat and confirm it. You get the phone number, no `mcp-refund` process starts, and the flight record shows `backend_policy`. In the same visit, a product question is answered normally.
9. With the switch off, a manager can file a refund and approve one that is waiting.
10. Open the Policy tab, turn the switch off from a second window, then press Save rules in the first. The switch stays off.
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
20. A token signed with a different private key is refused by all three.
21. Edit the role inside a real token without signing it again. All three refuse it.
22. An `AGENT` token sent to `/chat` is refused, and so is a customer token placed in the `mcp-refund` environment.
23. The child's environment holds no `JWT_SECRET`, no private key path and no exchange key.
24. Start the agent without the public key. It stops with a clear message.
25. `git status` lists no `.pem` file.
26. Search logs and flight records for `eyJ`. Nothing is found.

**Still true from Phase 7**

27. The tool pin is unchanged, another customer's order returns 404, and an amount over the cap is refused.

**Also from V5.0**

- Start `mcp-refund` with a customer token, an expired AGENT token, audience `orders`, and role `CUSTOMER`. `token_check.py` rejects all four.
- Use an AGENT token to call approve or reject. Java refuses.

## Out of scope

- Audit hashing and the verify address
- Phase 8a: `turn_id` on refunds, the `AGENT_TURN` audit row and record clean-up
- Rate limits and the payments switch
- Replacing keys on a schedule
- Limiting the `AGENT` token to one order

## Exit check

- Why can the agent check a token but no longer create one? Which file would an attacker need?
- Why would a key pair for only the `AGENT` token have left the main problem in place?
- What does the exchange key prove that the customer's JWT does not? What could a customer do without it?
- Why is `hasRole('CUSTOMER')` the wrong check for issuing the token?
- If someone steals an `AGENT` token, what can they do, what can't they do, and for how long?
- Why does Java check the switch twice, and which check is the real control?
- What happens if Java cannot read the switch, and why is that the right answer?
- Why does the switch have its own address instead of being a field in Save rules?
- Why does the customer get a reply and not a handoff when the switch is off?
- Why is a timeout while getting the token worded differently from a timeout while filing?
- Why does turning hashing off not let you delete audit rows? What does?
- If hashing is turned on later, which rows does it protect?
- Why is the customer's own token never placed in the refund process's environment?
