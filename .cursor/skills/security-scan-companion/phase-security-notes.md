# Phase security notes (CartGenie)

Security-only expectations. Roadmap: `.cursor/plans/cartgenie_phased_build_df22e10d.plan.md`.

## Phase 1 — Database

| Area | Expect |
| ---- | ------ |
| **JWT** | **N/A** — no auth endpoints yet |
| **Token storage** | **N/A** |
| **Secrets** | Compose and `application.yml` use local DB defaults only |
| **Money paths** | Schema uses cents. No service moves money yet. Seed float is data, not a runtime transfer |
| **Idempotency** | **N/A** |
| **CORS** | **N/A** until SecurityConfig exists |

## Phase 2 — APIs

| Area | Expect |
| ---- | ------ |
| **JWT** | Issue, validate, rotate, logout. Access token includes the role and is used until the next login or refresh |
| **Token storage** | Postman holds tokens in collection variables. No browser storage yet |
| **Secrets** | Local JWT secret, `admin123`, and `manager123` documented as local-only |
| **Money paths** | Seed, pay, and refund are transactional. A refund is a `refund_requests` row. Staff requests are approved in that same call. A partial refund moves only `amountCents` and does not change stock. One refund closes the order. `auto_refund_limit_percent` defaults to 0 and is not applied until an agent exists |
| **Idempotency** | Order status prevents double pay and double refund |
| **CORS** | Explicit origins for the later Vite app |

## Phase 3 — React

| Area | Expect |
| ---- | ------ |
| **JWT** | Bearer header. One refresh retry |
| **Token storage** | `localStorage` is a Medium known gap |
| **CORS** | Browser origin matches `app.cors.allowed-origins` |

## How to use

- Phase 1 diffs: mark JWT, CORS, and idempotency N/A when those classes do not exist
- Any diff that adds pay or refund code: apply money and idempotency probes immediately
- Full scan: judge current code. Use N/A for phases that are not built
