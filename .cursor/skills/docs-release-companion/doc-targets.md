# Doc targets (CartGenie)

Verify every claim against code before editing.

## Always consider

| Doc | Must cover | Verify against |
| --- | ---------- | -------------- |
| Root `README.md` | What the shop is, how to start Postgres on port 5436, how to run the API, current phase | `backend/docker-compose.yml`, `application.yml`, Flyway scripts, controllers when they exist |

## When that surface exists

| Doc | Must cover | Verify against |
| --- | ---------- | -------------- |
| `frontend/readme.md` | Vite setup, API base URL, login and refresh, page list | `frontend/src/App.tsx`, `services/authApi.ts`, `services/tokenStorage.ts` |
| `postman/README.md` | Only if the user added one. Otherwise describe the collection from the root README | `postman/CartGenie.postman_collection.json` |

## Do not invent

- `backend/README.md` — run steps belong in the root README unless the user asks for a backend README
- Mobile or packages docs — those apps are not in this repo
- A Python agent guide

## Drift checklist

1. Read the README claims (ports, auth, tables, run steps, phase).
2. Confirm them against code.
3. List each stale claim and the smallest fix.
4. Do not add a tutorial the user did not ask for.
