# Changelog format (CartGenie)

Keep a Changelog style for root `CHANGELOG.md`. Propose the version in chat. The user confirms before any file write.

## Heading shape

```markdown
## [x.y.z] - YYYY-MM-DD

### Added
### Changed
### Fixed
### Security
```

Include only sections that have bullets. Use `### Breaking` when clients must change.

## Phase → semver map

| Version | Phase |
| ------- | ----- |
| `0.1.0` | Phase 1 — Database, entities, repositories |
| `0.2.0` | Phase 2 — JWT APIs, payments, Postman |
| `0.3.0` | Phase 3 — React app |

Patch bumps (`0.2.1`) for fixes inside a phase. The next phase uses the next minor version unless the user names a version.

## What belongs

- APIs, schema, the React app, and run steps a person needs to start the shop
- Security fixes and breaking API changes

## What to omit

- Cursor rules and skills, unless the user asks
- Formatting-only edits
- Refactors with no visible behavior change

## GitHub release blurb

```markdown
### Summary
1–2 sentences

### Highlights
- bullet

### Upgrade notes
- bullet (or "None")
```

Prefer concrete names: ports, tables, routes. Mention Postman when the collection changes.
