---
name: security-scan-companion
description: >-
  Runs a deep CartGenie security scan focused on JWT, token storage, secrets,
  money paths, idempotency, and CORS. Use when the user asks for a security
  scan, security scan companion, JWT security review, token storage scan,
  secrets scan, money path security, idempotency review, CORS scan, or deep
  security pass.
disable-model-invocation: true
---

# Security Scan Companion

Project-specific **deep** security pass on six areas only. Deeper than Code Review Companion’s security pillar. Complementary to global Bugbot / Security Review — do not launch those subagents or Code Review Companion unless the user asks.

## Guardrails

- Read-only by default: do not commit, push, or rewrite code unless the user explicitly asks for fixes
- Prefer specific `[file:line]` findings over vague advice
- Six areas only — do not expand into full OWASP, dependency CVEs, or five-pillar style review
- There is no mobile app. Keychain / secure-storage findings are **N/A** unless a mobile client appears
- Web `localStorage` for tokens is a **Medium (known gap)**, same as Digital Wallet. Escalate only if a change worsens exposure
- Idempotency-Key headers are not required. Order status is the guard. Missing status checks on pay/refund are in scope

## Modes

| Mode | When | Behavior |
| ---- | ---- | -------- |
| `diff` (default) | No override | Uncommitted → `master...HEAD` → PR if given |
| `full` | "full scan", "whole repo", "full-repo" | Walk checklist hot paths across `backend/` and `frontend/` |

In `diff` mode: if the change set does not touch an area, report **Out of scope (no touch)** for that area. In `full` mode: evaluate every area against current code.

## Workflow

1. **Resolve mode** (`diff` | `full`) from the user message (default `diff`).
2. **Detect scope** (first match wins unless user overrides):
   - Uncommitted changes (`git status` / `git diff` / `git diff --cached`)
   - Else current branch vs `master` (`git diff master...HEAD`)
   - Else PR via `gh pr view` / `gh pr diff` if a PR number/URL is given
3. **Infer surfaces** from paths: `backend/**`, `frontend/**`
4. **Load context** (read files; do not duplicate into the report):
   - This skill’s [security-checklist.md](security-checklist.md)
   - [phase-security-notes.md](phase-security-notes.md)
   - `.cursor/.rules/backend.md`, `storage.md`, and `frontend.md` when those surfaces are in scope
5. **Scan** each of the six areas
6. **Emit** the report template below

## Six areas

1. JWT / auth tokens
2. Token storage (web). Keychain is N/A
3. Secrets
4. Money paths (balances, ledger, stock tied to pay/refund)
5. Idempotency (order-status guards)
6. CORS

## Severity rubric

| Severity | Use when |
| -------- | -------- |
| **Critical** | Auth bypass, secret that is not a local demo default, balance or stock corruption, plaintext refresh token in the database |
| **High** | Refresh or logout does not delete the hash, missing ownership or admin check, pay/refund outside one transaction, CORS `*` with credentials |
| **Medium** | Known `localStorage` gap, missing tests on auth or money changes, local demo password documented in README |
| **Low** | Docs and config clarity |

## Report template

```markdown
## Verdict

Pass | Request changes | Needs discussion

## Scope

mode, range/surfaces, areas touched vs skipped

## Findings by area

### JWT

### Token storage

### Secrets

### Money paths

### Idempotency

### CORS

## What’s solid

## Suggested next fixes
```

Keep all six area headings. Use "Out of scope" or "N/A" when an area does not apply. Verdict guide:

- **Request changes** — any Critical or unresolved High
- **Needs discussion** — design trade-offs
- **Pass** — no Critical/High, or only acknowledged Low/Medium gaps

## Examples

- "Run Security Scan Companion on my branch"
- "Security scan companion full scan"
- "JWT security review on this diff"
- "Money path security on the pay endpoint"
