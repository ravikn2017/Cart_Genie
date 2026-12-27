---
name: docs-release-companion
description: >-
  Syncs CartGenie READMEs with code and drafts Keep a Changelog / release notes
  from the same git range. Use when the user asks for docs from code, sync docs,
  release notes, changelog, docs-release companion, or prepare release docs.
disable-model-invocation: true
---

# Docs-Release Companion

Combined docs sync and release notes for CartGenie. Complementary to Code Review Companion — do not invoke it unless the user asks.

## Guardrails

- **Draft first:** show the full preview in chat. Write files only after the user says `apply docs`, `apply changelog`, or `apply all`
- On apply: markdown edits only — no git commit, tag, or push unless the user explicitly asks
- Verify README claims against code before proposing edits
- Product changelog only. Omit Cursor skills and formatting-only chores unless the user asks
- Do not invent `backend/README.md`, a mobile README, or a packages README. The plan uses one root `README.md` until a frontend README exists

## Modes

| Mode | When | Output |
| ---- | ---- | ------ |
| `combined` (default) | User asks for docs and release, or does not specify | Docs drift + changelog draft |
| `docs-only` | "sync docs", "docs from code", "docs-only" | README sync only |
| `release-only` | "release notes", "changelog", "release-only" | CHANGELOG / GitHub blurb only |

## Workflow

1. **Resolve mode** from the user message (default `combined`).
2. **Resolve range** (first match wins):
   1. User-specified range or version
   2. Else since last git tag, if any
   3. Else since last `CHANGELOG.md` version heading
   4. Else `master...HEAD`
3. **Collect context:** `git log --oneline` and `git diff --stat` for the range. Read touched files under `backend/**`, `frontend/**`, and `postman/**`.
4. **Load** [doc-targets.md](doc-targets.md) and [changelog-format.md](changelog-format.md). For the current phase label, read slices of `../code-review-companion/phase-context.md`. Do not run Code Review Companion.
5. **Classify** product changes: Added / Changed / Fixed / Security / Breaking.
6. **Docs path:** compare each target README with code. Propose concrete edits.
7. **Release path:** propose a version from [changelog-format.md](changelog-format.md). Draft `## [x.y.z] - YYYY-MM-DD` and a short GitHub blurb.
8. **Present** the chat template below and wait.
9. **On approval:** apply only the requested markdown edits.

## Chat output template

```markdown
## Scope

range, proposed version, surfaces touched

## Docs drift

- file: stale claim → proposed fix

## Proposed doc edits

(summary per file)

## Proposed CHANGELOG entry

## [x.y.z] - date

### Added / Changed / Fixed / Security

## GitHub release blurb

(short paragraph + bullets)

## Apply?

Reply "apply docs", "apply changelog", or "apply all"
```

Omit docs sections in `release-only`. Omit changelog sections in `docs-only`. If there is no product change, say so and do not invent an entry.

## Examples

- "Run Docs-Release Companion combined vs master"
- "docs-only on my branch"
- "release-only for Phase 1 database as 0.1.0"
- "prepare release docs for this branch"
