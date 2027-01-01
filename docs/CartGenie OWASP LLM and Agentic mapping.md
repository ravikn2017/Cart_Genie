# CartGenie: OWASP LLM and Agentic Top 10 mapping

How each OWASP item maps to a CartGenie feature, how that feature works, and what is still open.

- **Reviewed:** 30 Dec 2026, against the V5.0 phased learning plan, the Phase 9 agent plan and the code.
- **Updated:** 30 Dec 2026, after the refund confirmation moved to a Yes or No click. The agent tests pass, including `agent/tests/test_refund_confirmation.py`.
- **Lists used:** OWASP Top 10 for LLM Applications (2025) and OWASP Agentic Top 10 (2026).

## Summary

| Status | Meaning | Count | Items |
| --- | --- | --- | --- |
| Addressed | A control in code or Java enforces it | 1 | ASI03 |
| Indirect | Covered by a feature built for another reason | 2 | LLM07, ASI08 |
| Partial | Some controls exist, with a known gap | 14 | LLM01, LLM02, LLM03, LLM04, LLM05, LLM06, LLM09, LLM10, ASI01, ASI02, ASI04, ASI06, ASI09, ASI10 |
| N/A | Does not apply to the current design | 3 | LLM08, ASI05, ASI07 |

Java's refund limits are strong. The most serious gap, the model's `refund_confirmed` flag counting as the customer's "yes", is closed: only a click on the refund card files a refund.

The biggest gap now is what the card says. The model still proposes the amount, keep or return, and the reason, so a poisoned review can influence them, and a customer may click Yes without reading. Phase 9 covers this and most of the other gaps. The counts above did not change, because each item the click helps still has another gap.

## LLM Top 10 (2025)

| Item | Feature mapped | Implementation flow | Status |
| --- | --- | --- | --- |
| **LLM01** Prompt Injection | Refund proposal checks, injection markers | Model only proposes → code validates → Java rechecks owner, amount and policy. Marker phrases are recorded, not blocked. | **Partial:** reviews still sit in the system prompt |
| **LLM02** Sensitive Information Disclosure | Customer-scoped data, masking | JWT → only that customer's orders → UUIDs removed from replies → tokens masked in Langfuse and flight records | **Partial:** emails, phones and cards are not masked |
| **LLM03** Supply Chain | Pinned packages, tool pin | Exact Python versions and npm lockfile → MCP tool hash checked before use | **Partial:** no dependency scanning |
| **LLM04** Data and Model Poisoning | Live reviews, review curation (Phase 9) | Today: no training or fine-tuning → one review per customer per product → admins can delete reviews. Phase 9: buyers only → Java screens each review → reject, hold for an admin, or show → held reviews never reach the agent or the clean-record rule. | **Partial, planned for Phase 9:** anyone signed in can post a review, and one low rating can break a clean record |
| **LLM05** Improper Output Handling | Structured output | `AssistantTurn` schema → refund checks → strict MCP arguments → Java validation. React shows replies as plain text. | **Partial:** reply text is not checked for false promises, links or phone numbers |
| **LLM06** Excessive Agency | One-tool agent, manager approval | Code shows a refund card → customer clicks Yes → the stored refund is filed without calling the model → one refund tool → Java decides. The default 0% limit sends every agent refund to a manager. | **Partial:** the click is enforced, but the model still proposes the amount, keep or return, and the reason on the card |
| **LLM07** System Prompt Leakage | Secrets kept out of the prompt | Keys and tokens stay in env and code → rules are enforced in code and Java, so a leaked prompt grants no access | **Indirect** |
| **LLM08** Vector and Embedding Weaknesses | None | No RAG or vector database. Facts come from live Java APIs. | **N/A** |
| **LLM09** Misinformation | Grounded answers | Fresh Java data each turn → "answer only from this data" → if loading fails, the model is skipped | **Partial:** relies on the prompt, with no reply check |
| **LLM10** Unbounded Consumption | Model limits | Last 20 messages → 20s timeout → no retries | **Partial:** no rate limit or message length cap |

## Agentic Top 10 (2026)

| Item | Feature mapped | Implementation flow | Status |
| --- | --- | --- | --- |
| **ASI01** Agent Goal Hijack | Code-routed graph | Model sets flags → code picks reply or handoff → only a click reaches the refund step → Java has the final say | **Partial:** same gap as LLM01 |
| **ASI02** Tool Misuse and Exploitation | MCP allowlist and pin | Exactly one tool → hash matches → extra arguments refused → Java caps the amount and allows one refund per order | **Partial:** the tool is locked down and needs a click, but a review can still influence the arguments shown on the card (see LLM06) |
| **ASI03** Identity and Privilege Abuse | Java-issued AGENT token | Customer JWT and exchange key → 5-minute RS256 token → checked by MCP and Java → cannot approve refunds | **Addressed** |
| **ASI04** Agentic Supply Chain Vulnerabilities | Local `mcp-refund`, tool pin | Child process runs from our repo → gets only 3 env values → pin checked on each start | **Partial:** the pin covers the tool definition, not the server code |
| **ASI05** Unexpected Code Execution (RCE) | None | No `eval`, shell or code tool. The MCP start command is fixed. | **N/A** |
| **ASI06** Memory and Context Poisoning | Session memory | Keyed by customer and session → expires after 30 idle minutes → shop data reloaded each turn → each refund card id works once | **Partial:** injected chat text can persist within a visit |
| **ASI07** Insecure Inter-Agent Communication | Phase 10 supervisor | Only one agent today. The agent → MCP → Java path already checks tokens at each hop. | **N/A until Phase 10** |
| **ASI08** Cascading Failures | Fail-safe handling | Load failure skips the model → second failure hands off → refund calls time out and never retry | **Indirect** |
| **ASI09** Human-Agent Trust Exploitation | Confirmation, handoff | Card shows item, amount, return, reason and terms → customer clicks Yes or No → code writes the result from Java's answer | **Partial:** a customer can click Yes without reading, and the model can still make a false promise in normal chat |
| **ASI10** Rogue Agents | Kill switch, flight record, audit | Admin switches refunds off → Java checks at token issue and at filing → turns, clicks and refunds are recorded | **Partial:** refunds are not linked to chat turns, and there are no alerts |

## Open work that closes the most gaps

| # | Work | Closes gaps in | Plan phase |
| --- | --- | --- | --- |
| 1 | Take the amount, keep or return, and reason from the customer's words or the code's offer, not from the model | LLM01, LLM06, ASI01, ASI02, ASI09 | Phase 9, Part 1 |
| 2 | Buyers-only reviews, screening, held list, stricter clean-record rule | LLM04, LLM01 | Phase 9, Parts 1 and 2 |
| 3 | No review comments on refund turns, and a separate untrusted block on other turns | LLM01, ASI01 | Phase 9, Part 3 |
| 4 | Check each reply before sending it, and save only the safe reply | LLM05, LLM09, ASI06, ASI09 | Phase 9, Part 4 |
| 5 | Message length cap and rate limit per customer | LLM10 | Phase 9, Part 5 |
| 6 | Mask emails, phones and card numbers in stored copies | LLM02 | Phase 9, Part 5 |
| 7 | Link each refund to its chat turn | ASI10 | Phase 8a |

**Done:** only the customer's own Yes click files a refund (Phase 9, Part 1, "The yes").

These lower the risk but do not remove it. Gaps with no planned work yet: dependency scanning (LLM03), a check on the MCP server code (ASI04), and alerts (ASI10).

## Where the controls live

| Control | OWASP item | File |
| --- | --- | --- |
| Customer identity from the JWT | **ASI03** Identity and Privilege Abuse<br>**LLM02** Sensitive Information Disclosure | `agent/nodes/bind_customer.py` |
| Live shop data | **LLM09** Misinformation<br>**ASI08** Cascading Failures | `agent/nodes/load_shop_context.py` |
| Prompt, structured output, UUID removal | **LLM05** Improper Output Handling<br>**LLM09** Misinformation<br>**LLM02** Sensitive Information Disclosure | `agent/nodes/assistant.py` |
| Routing decided by code | **ASI01** Agent Goal Hijack | `agent/graph/shop_graph.py` |
| Refund confirmation by click, with a one-time card id | **LLM06** Excessive Agency<br>**ASI01** Agent Goal Hijack<br>**ASI02** Tool Misuse and Exploitation<br>**ASI09** Human-Agent Trust Exploitation | `agent/app/main.py`, `agent/refund/confirmation.py`, `agent/state/session_store.py`, `frontend/src/components/RefundConfirmCard.tsx` |
| Refund validation before filing | **LLM01** Prompt Injection<br>**LLM06** Excessive Agency<br>**ASI09** Human-Agent Trust Exploitation | `agent/refund/checks.py`, `agent/nodes/file_refund.py` |
| Tool allowlist and pin | **ASI02** Tool Misuse and Exploitation<br>**ASI04** Agentic Supply Chain Vulnerabilities<br>**LLM03** Supply Chain | `agent/mcp_client/refund_client.py`, `agent/mcp_client/tool_pin.json` |
| Strict tool arguments and AGENT token check | **ASI02** Tool Misuse and Exploitation<br>**ASI03** Identity and Privilege Abuse<br>**LLM05** Improper Output Handling | `mcp-refund/app/server.py`, `mcp-refund/app/token_check.py` |
| Refund ownership, amount and approval rules | **LLM06** Excessive Agency<br>**LLM01** Prompt Injection<br>**ASI02** Tool Misuse and Exploitation | `backend/src/main/java/com/cartgenie/service/RefundRequestService.java` |
| Refund policy, clean-record rule and kill switch | **ASI10** Rogue Agents<br>**LLM06** Excessive Agency<br>**LLM04** Data and Model Poisoning | `backend/src/main/java/com/cartgenie/service/RefundPolicyService.java` |
| Review rules (one per customer per product; curation in Phase 9) | **LLM04** Data and Model Poisoning | `backend/src/main/java/com/cartgenie/service/ProductReviewService.java` |
| Route and role rules | **ASI03** Identity and Privilege Abuse<br>**LLM06** Excessive Agency | `backend/src/main/java/com/cartgenie/config/SecurityConfig.java` |
| Injection markers (record only) | **LLM01** Prompt Injection<br>**ASI01** Agent Goal Hijack | `agent/guards/injection_markers.py` |
| Token masking | **LLM02** Sensitive Information Disclosure | `agent/observability/tracing.py` |
| Flight record | **ASI10** Rogue Agents | `agent/app/main.py`, `agent/observability/record_client.py` |
| Session memory | **ASI06** Memory and Context Poisoning<br>**LLM02** Sensitive Information Disclosure | `agent/state/session_store.py` |
| Model timeout and retries | **LLM10** Unbounded Consumption<br>**ASI08** Cascading Failures | `agent/llms/chat_model.py` |
| Keys read from env, never put in the prompt | **LLM07** System Prompt Leakage | `agent/config.py` |

LLM08, ASI05 and ASI07 have no row because they do not apply to the current design.

Update this file when a Phase 8a, 9 or 10 item is finished.
