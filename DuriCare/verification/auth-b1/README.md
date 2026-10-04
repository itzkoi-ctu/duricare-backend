# Auth-B1 live verification — 2026-10-01

`unauthenticated.json`: twelve existing API requests (GET and POST) returned HTTP 401 with `{"error":"unauthorized"}` and no Authorization header. The agent/admin requests were rejected before their controllers or LLM calls executed.

`live-checks.json`: valid bearer token -> overview 200; invalid bearer -> 401; future refresh without CSRF -> 403; reserved auth path -> 404 (no B1 endpoints). Trusted credentialed CORS preflight -> 200 with explicit localhost origin, untrusted origin -> 403. No JSESSIONID was created.

`seed-row.json`: actual database row ID 1, `auth-b1-admin-20261001@example.invalid`, ADMIN, farmId null, enabled true, created 2026-10-01T05:55:57.398972Z. Exactly one row for that email and BCrypt password verification succeeded. Table is `app_user` because PostgreSQL reserves `user`.

The live test used generated cryptographically random signing/seed credentials in ignored local `target/` files. No secrets, passwords, password hashes, or bearer token values are included in this evidence. Default application configuration keeps seeding disabled. No public auth endpoints or role-specific rules were added.

See `AUTH_B1.md` for the CSRF contract required by B2 and the explicit local-profile key fallback.
