# Development Practices

## What to follow now

- Small methods, constructor injection, meaningful names
- Conventional commits on feature branches. Semantic versions in `CHANGELOG.md` when a phase ships
- Test money, stock, and auth paths. Mock repositories in unit tests
- No secrets in source. Local defaults in `application.yml` and Compose are for this machine only
- Validate input on auth, order, payment, review, and inventory writes
- Customers cannot read or change another customer's orders, balance, or reviews
- Document run steps in the root `README.md` when behavior changes

## Aspirational (not review blockers)

These show up in the Digital Wallet practice notes. Missing them is not Critical or High:

- 85% coverage, Sonar, PR templates, Testcontainers, CI
- Vault, blue-green deploys, Redis, read replicas, distributed tracing

## Phase order

Build stops after each phase. Roadmap: `.cursor/plans/cartgenie_phased_build_df22e10d.plan.md`.

1. Database, entities, repositories
2. JWT APIs and Postman
3. React app

Python agent, cart, partial refunds, card networks, and mobile stay out until the user asks.
