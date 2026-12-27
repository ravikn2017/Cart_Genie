# Frontend Development Rules

React + TypeScript + Vite app in `frontend/`. Phase 3 only. No React Native app and no shared theme package.

## Layout

```
src/
├── components/
├── pages/
├── services/
├── hooks/
├── types/
└── styles/
```

- Pages: login, register, catalog, orders (pay / cancel / refund), balance, product review, admin inventory, admin accounts, admin audit
- CSS Modules next to the component (`login.module.css`). Functional components and hooks
- API calls live in `services/`. Types live in `types/`
- Auth state in a context (`hooks/useAuth`). Protected pages use `ProtectedRoute`

## API client

- Axios. Send `Authorization: Bearer` on protected calls
- On 401, call refresh once and retry. Clear the session if refresh fails
- Token storage matches Digital Wallet web: `localStorage` in `services/tokenStorage.ts`. Security scans report this as a Medium known gap unless a change makes it worse

## Scope

- Talk to the CartGenie API on port 8095
- Do not add a cart, card form, or mobile client unless the user asks
