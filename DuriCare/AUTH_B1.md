# Auth-B1 infrastructure

No login, refresh, logout, registration or other auth controller exists in B1. Existing `/api/**` endpoints now require a valid bearer access token; auth routes are reserved and permitted by authorization rules. Role/farm authorization remains B3 work. JWT validity currently does not look up the user on each request; disabling a user does not invalidate an already-issued access token before its expiry.

## Dependencies and storage

Spring Security plus JJWT 0.13.0 (`jjwt-api`, runtime `jjwt-impl` and `jjwt-jackson`). JJWT provides typed Claims, signature/expiry checks and algorithm restriction without adding an OAuth2 resource-server configuration. Release checked against https://github.com/jwtk/jjwt/releases.

`app_user` avoids PostgreSQL's reserved `user` identifier. Email is unique and normalized on persistence. `farm_id` is a real FK to `farm`: ADMIN has no farm and OWNER has one, enforced by entity validation and a DB check. Password hashes use BCrypt. `refresh_token.user_id` is a FK; only a 64-character SHA-256 hex hash can be persisted. No raw refresh-token field exists.

Access JWTs: HS256, issuer `duricare`, subject=email, role, farmId for OWNER (absent/null for ADMIN), issuedAt and expiration. Defaults: 15 minutes. Opaque refresh tokens use 32 SecureRandom bytes, Base64URL without padding; default expiry 30 days. B2 must use `createRefreshTokenRecord` and send the raw value only as the httpOnly refresh cookie, never in logs or the DB.

## Configuration

Production must provide `JWT_SECRET`, Base64 encoding at least 32 cryptographically random bytes. Generate locally with `openssl rand -base64 32` and put the result in a secret store/environment; never commit it. Startup fails if absent outside the explicit `local` profile. With `SPRING_PROFILES_ACTIVE=local`, absence triggers a SecureRandom ephemeral 256-bit key in JwtService. application.yml deliberately contains no fallback secret; it enables this generator only in its local-profile document. Local tokens stop working across restarts.

`CORS_ALLOWED_ORIGINS` is an explicit comma-separated list, e.g. `http://localhost:5173,https://your-project.vercel.app`. Defaults to localhost:5173. Wildcards, paths and invalid origins fail configuration. Security owns CORS; the former wildcard MVC configuration is removed. Credentials and PATCH preflight are supported.

## CSRF contract for B2

This section records the B1 contract. Auth-B2 now materializes tokens at `GET /api/auth/csrf`,
makes XSRF-TOKEN JavaScript-readable with path `/`, and implements the endpoints described in [AUTH_B2.md](AUTH_B2.md).

Bearer-token endpoints ignore cookies for authentication, so CSRF is unnecessary for them. Refresh cookies are automatically attached by browsers; httpOnly prevents JavaScript reads, not CSRF. Unsafe requests to `/api/auth/refresh` and `/api/auth/logout` (including subpaths) therefore require a matching `XSRF-TOKEN` cookie and `X-XSRF-TOKEN` header, using Spring's CookieCsrfTokenRepository and a plain CsrfTokenRequestAttributeHandler. This is independent of authorization `permitAll` and also applies if a refresh request carries a bearer token.

The CSRF cookie is httpOnly, path `/api/auth`, Secure/SameSite=None outside local; local uses non-Secure/SameSite=Lax. It is a separate cookie from the future refresh token. There is no HTTP session. B2 must materialize the request's `CsrfToken` (call `getToken()`) and return that value in the login response body or an explicit CSRF bootstrap response, so a frontend on another domain can send the header without reading the backend cookie. Login CSRF/account-switch protection should be addressed with that bootstrap in B2. No such endpoint is added here.

## Admin bootstrap

Disabled by default. Set `ADMIN_SEED_ENABLED=true`, `ADMIN_SEED_EMAIL` and `ADMIN_SEED_PASSWORD`, start once, then disable seeding and remove the seed password from the deployment environment. Existing emails are never overwritten or elevated. BCrypt rejects passwords over 72 UTF-8 bytes. The runner logs only created user ID/role or that seeding was skipped, never credentials.

## Verification

Tests: JWT claims/expiry/tampering/wrong key, missing production secret, opaque refresh tokens and hash-only records, seed password hashing/idempotence, API gate, cookie-backed CSRF, no HTTP session, explicit-origin credentialed CORS.

Live evidence lives in `verification/auth-b1/`. Local helpers in ignored `target/` inspect the DB directly and mint a test access token for verification without creating auth endpoints. Frontend login is intentionally unavailable until B2, so its existing API requests now receive 401.
