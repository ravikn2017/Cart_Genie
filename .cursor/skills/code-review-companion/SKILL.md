---
name: code-review-companion
description: >-
  Runs a structured CartGenie code review across correctness, tests, style,
  architecture, and security using project conventions. Use when the user asks
  for a code review, PR review, review diff, review companion, review this
  branch, or Code Review Companion.
disable-model-invocation: true
---

# Code Review Companion

Project-specific shop review. Complementary to global Bugbot / Security Review — do not launch those subagents unless the user asks.

## Guardrails

- Read-only by default: do not commit, push, or rewrite code unless the user explicitly asks for fixes
- Prefer specific `[file:line]` findings over vague advice
- Treat aspirational policy in `.cursor/.rules/development-practices.md` (85% coverage, Sonar, PR templates, CI) as context, not automatic Critical/High blockers
- Missing CI is not a reason to withhold Approve
- This repo is one Spring Boot app plus a later React app. Do not ask for a gateway, extra services, or a mobile client

## Workflow

1. **Detect scope** (first match wins unless user overrides):
   - Uncommitted changes (`git status` / `git diff` / `git diff --cached`)
   - Else current branch vs `master` (`git diff master...HEAD`)
   - Else PR via `gh pr view` / `gh pr diff` if a PR number/URL is given
2. **Infer surfaces** from paths: `backend/**`, `frontend/**`, `postman/**`
3. **Load context** (read files; do not duplicate into the report):
   - This skill’s [review-checklist.md](review-checklist.md)
   - Matching convention docs under `.cursor/.rules/` (see mapping below)
   - Relevant slices of [phase-context.md](phase-context.md) when phase is mentioned or inferable
4. **Review** against the five pillars in the checklist
5. **Emit** the report template below

### Convention docs to load by surface

| Surface | Read |
| ------- | ---- |
| Any | `.cursor/.rules/development-practices.md` |
| `backend/**` | `backend.md`, `storage.md` |
| `frontend/**` | `frontend.md` |
| `postman/**` | `backend.md` (API contract) |

## Severity rubric

| Severity | Use when |
| -------- | -------- |
| **Critical** | Exploitable security issue, balance or stock corruption, auth bypass, secret leakage |
| **High** | Wrong API contract, broken refresh/logout, missing ownership or admin check, money or stock updated outside one transaction |
| **Medium** | Missing tests for non-trivial logic, architecture/style violations that will hurt later phases, weak error handling |
| **Low** | Naming, minor style, docs, optional polish; frontend missing lint/test scripts |

## Runnable tooling (cite; run when practical)

- Backend: `mvn test` in `backend/`
- Frontend: no test/lint scripts expected in early phases — flag as Medium/Low if new logic ships with zero tests, not Critical

## Report template

```markdown
## Verdict

Approve | Request changes | Needs discussion

## Summary

1–3 sentences

## Findings

### Critical

- [file:line] issue — why — suggested fix

### High

### Medium

### Low

## Test gaps

## Phase notes (if applicable)

## What’s good
```

Omit empty severity sections. Verdict guide:

- **Request changes** — any Critical or unresolved High
- **Needs discussion** — design trade-offs or unclear requirements
- **Approve** — no Critical/High, or only acknowledged Low/Medium gaps

## Examples

- "Run Code Review Companion on my branch vs master"
- "Review PR #12 with Code Review Companion"
- "Focus on Phase 2 payment changes" — still a full five-pillar review; apply Phase 2 notes from phase-context.md
