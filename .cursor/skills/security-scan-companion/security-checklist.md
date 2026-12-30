# Security Scan Companion — Checklist

Deep probes for six shop-critical areas. Use with `.cursor/.rules/` and [phase-security-notes.md](phase-security-notes.md).

## JWT / auth tokens

### Hot paths

- `backend/src/main/java/com/cartgenie/security/` — `JwtService`, `JwtAuthenticationFilter`
- `backend/src/main/java/com/cartgenie/service/AuthService.java`
- `backend/src/main/java/com/cartgenie/config/SecurityConfig.java`
- `RefreshToken` entity and `RefreshTokenRepository`
- `frontend/src/services/authApi.ts`, `httpClient.ts`, `hooks/useAuth.tsx`

### Probes

- [ ] Access JWT algorithm is explicit. Expiry comes from config (15 minutes access, 7 days refresh)
- [ ] Refresh token stored as SHA-256 hash only. Lookup and delete use the hash
- [ ] Refresh deletes the old row before issuing a new pair. Logout deletes the row
- [ ] Public routes are register, login, refresh, and `GET /api/v1/inventory`
- [ ] Expired, malformed, or missing Bearer tokens are rejected
- [ ] Client refresh on 401 runs once, then clears the session

## Token storage

### Hot paths

- `frontend/src/services/tokenStorage.ts`
- Grep: `localStorage`, `sessionStorage`, password persistence

### Probes

- [ ] No mobile app — Keychain area is **N/A**
- [ ] Web tokens in `localStorage` → **Medium (known gap)** unless the change worsens exposure
- [ ] Passwords are not written to storage, logs, or error bodies
- [ ] Logout clears client tokens and the server hash

## Secrets

### Hot paths

- `backend/src/main/resources/application.yml`
- `backend/docker-compose.yml`
- `.gitignore`

### Probes

- [ ] JWT key paths and DB password come from env. Missing JWT keys must stop startup
- [ ] Compose password `cartgenie` and admin `admin123` are local demo values. Flag them if presented as production secrets
- [ ] Tokens and passwords are not logged
- [ ] `.env` is gitignored

## Money paths

### Hot paths

- Account, ledger, order, and inventory services
- Migrations for `accounts`, `ledger_entries`, `orders`, `order_items`

### Probes

- [ ] Amounts are `long` / `BIGINT` cents
- [ ] Pay, seed, and refund update both balances and insert one ledger row in one transaction
- [ ] A customer can read only their account and ledger. Account list is admin-only
- [ ] Pay rejects a low balance and a non-pending order. Refund restores stock. Cancel does not move money
- [ ] Sum of balances is unchanged by pay, refund, and seed after `OPENING_FLOAT` exists
- [ ] Audit and ledger repositories are not used to update or delete rows

## Idempotency

### Probes

- [ ] No Idempotency-Key header is required → **N/A** for that mechanism
- [ ] A second pay on a `PAID` order does not move money again
- [ ] A second refund on a `REFUNDED` order does not move money again

## CORS

### Hot paths

- `SecurityConfig` CORS source
- `app.cors.allowed-origins` in `application.yml`

### Probes

- [ ] Allowed origins are an explicit list. `*` is not combined with credentials
- [ ] Local default includes the Vite origin `http://localhost:5173`
