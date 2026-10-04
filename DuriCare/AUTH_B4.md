# Auth-B4: refresh rotation and replay detection

Login creates a UUID family and stores only a SHA-256 refresh-token hash. Successful refresh atomically revokes the old row, creates a new hash row in the same family, and replaces the refreshToken cookie. Rotation preserves the original login session's absolute expiry (30 days by default).

Reusing any revoked token revokes every row of its family, including expired/already-revoked rows. The caller receives the ordinary 401 `{"message":"Phiên đăng nhập không hợp lệ"}`. Logs include userId and familyId, never token values. Independent login families remain usable. Logout also revokes the matching user's family.

Refresh/logout acquire a pessimistic user-row lock; refresh reads token state only after acquiring that lock. This serializes concurrent rotation/replay and logout requests. `@Transactional(noRollbackFor = AuthFailure.class)` commits theft-response revocations before returning the generic failure; otherwise Spring's default runtime-exception rollback would undo them. See [Spring transaction rules](https://docs.spring.io/spring-framework/docs/current/javadoc-api/org/springframework/transaction/annotation/Transactional.html).

The project uses `spring.jpa.hibernate.ddl-auto=update`. `family_id` is a non-null UUID with `gen_random_uuid()` as its PostgreSQL column default; Hibernate schema update assigns each existing B2 row an independent family. B2 did not rotate tokens, so each legacy row represents one login session. Live schema inspection confirmed UUID / NOT NULL / zero missing family IDs. PostgreSQL evaluates a volatile default for each existing row when adding a column: [ALTER TABLE](https://www.postgresql.org/docs/current/ddl-alter.html), [UUID generation](https://www.postgresql.org/docs/current/functions-uuid.html).

## Cookies and CSRF

Production defaults: refreshToken is HttpOnly, Secure, SameSite=Lax, Path=/api/auth. Rotation uses the same cookie builder as login. Local profile intentionally uses non-Secure Lax cookies for HTTP development, including this live test. Unrelated Vercel/VPS domains need the explicit `AUTH_COOKIE_SAME_SITE=None` HTTPS override, because Lax cookies are not sent on cross-site fetch POSTs. The example environment defaults to local Lax; the [deployment checklist](README.md#production-deployment-checklist-vercel-frontend--vps-backend) gives the required production override. All profiles now honor the SameSite environment setting; None with insecure local cookies is rejected at startup.

The existing stateless CookieCsrfTokenRepository remains enabled: cookie `XSRF-TOKEN`, header `X-XSRF-TOKEN`. GET /api/auth/csrf returns the token and sets the cookie. Refresh requires cookie + CSRF, with no Bearer requirement. Logout requires Bearer + CSRF. CORS remains restricted to configured origins with credentials enabled.

No optional user security-notice flag was added. The frontend currently receives generic 401 and must request login again. Existing access JWTs remain valid until their short expiry; family revocation invalidates refresh credentials, not already-issued Bearer tokens. A frontend refresh coordinator must serialize refresh requests: concurrent use of one single-use token intentionally invalidates its family.

## Daily cleanup

RefreshTokenCleanup uses the established @Scheduled pattern and deletes only rows satisfying BOTH `revoked=true` and `expires_at < now - retentionDays`.

| Property | Environment | Default |
|---|---|---|
| refresh-token-cleanup.retention-days | REFRESH_TOKEN_CLEANUP_RETENTION_DAYS | 7 |
| refresh-token-cleanup.interval-ms | REFRESH_TOKEN_CLEANUP_INTERVAL_MS | 86400000 |
| refresh-token-cleanup.initial-delay-ms | REFRESH_TOKEN_CLEANUP_INITIAL_DELAY_MS | 60000 |

## Exact curl verification (PowerShell)

Run from the DuriCare directory against the local backend. Supply the seeded credentials in process environment; do not paste passwords into source files. Request bodies, cookie jars, and access-token responses are written only under ignored target/. Preserve jar A when writing B, so A can be replayed.

```powershell
$base = 'http://localhost:6767'
@{email=$env:ADMIN_SEED_EMAIL;password=$env:ADMIN_SEED_PASSWORD} |
    ConvertTo-Json -Compress | Set-Content -Encoding utf8NoBOM target/b4-login.json

# Login A: HTTP 200; body {accessToken, user}; Set-Cookie refreshToken.
curl.exe -sS -D target/b4-login.headers -o target/b4-login-response.json -w '%{http_code}' -c target/b4-A.cookies -H 'Content-Type: application/json' --data-binary '@target/b4-login.json' "$base/api/auth/login"
# Bootstrap CSRF and keep the refresh cookie in A.
curl.exe -sS -b target/b4-A.cookies -c target/b4-A.cookies -o target/b4-csrf.json "$base/api/auth/csrf"
$csrf = (Get-Content target/b4-csrf.json -Raw | ConvertFrom-Json).token

# Rotate A -> B: HTTP 200; body {accessToken}; Set-Cookie new refreshToken.
curl.exe -sS -D target/b4-rotation.headers -o target/b4-rotation.json -w '%{http_code}' -X POST -b target/b4-A.cookies -c target/b4-B.cookies -H "X-XSRF-TOKEN: $csrf" "$base/api/auth/refresh"
# Replay old A: HTTP 401; generic invalid-session body.
curl.exe -sS -w '\n%{http_code}\n' -X POST -b target/b4-A.cookies -H "X-XSRF-TOKEN: $csrf" "$base/api/auth/refresh"
# B is now also revoked: HTTP 401; same generic body.
curl.exe -sS -w '\n%{http_code}\n' -X POST -b target/b4-B.cookies -H "X-XSRF-TOKEN: $csrf" "$base/api/auth/refresh"

# Fresh login C: HTTP 200, independent family.
curl.exe -sS -o target/b4-fresh-login.json -w '%{http_code}' -c target/b4-C.cookies -H 'Content-Type: application/json' --data-binary '@target/b4-login.json' "$base/api/auth/login"
curl.exe -sS -b target/b4-C.cookies -c target/b4-C.cookies -o target/b4-fresh-csrf.json "$base/api/auth/csrf"
$csrf2 = (Get-Content target/b4-fresh-csrf.json -Raw | ConvertFrom-Json).token
# C -> D: HTTP 200; body {accessToken}.
curl.exe -sS -o target/b4-fresh-refresh.json -w '%{http_code}' -X POST -b target/b4-C.cookies -c target/b4-D.cookies -H "X-XSRF-TOKEN: $csrf2" "$base/api/auth/refresh"
# Missing CSRF: HTTP 403 (does not consume D).
curl.exe -sS -o target/b4-no-csrf.json -w '%{http_code}' -X POST -b target/b4-D.cookies "$base/api/auth/refresh"
```

For DB confirmation (do not query raw credentials or print token hashes):

```sql
SELECT id, user_id, family_id, revoked, expires_at
FROM refresh_token
WHERE family_id = 'ec377382-bf31-444c-96a4-a47655c9bd84'
ORDER BY id;
```

## Recorded live results, 2026-10-02

Family F = ec377382-bf31-444c-96a4-a47655c9bd84. A row id=10, B row id=11. Both store hashes only; both retain expiry 2026-11-01T04:41:00.209664Z.

| Operation | HTTP | Database result |
|---|---|---|
| Login A | 200 | A revoked=false, family F |
| Refresh A -> B | 200 | A revoked=true; B revoked=false; same F |
| Replay A | 401 | A AND B revoked=true (committed) |
| Refresh B | 401 | Family remains revoked |
| Fresh login C | 200 | New family b7dfc0c6-762a-4466-97c3-3a1234e513b1 |
| Refresh C -> D | 200 | C revoked=true; D revoked=false; new family unchanged |
| Refresh without CSRF | 403 | D remains valid |

Successful login body, with access token redacted:
```json
{"accessToken":"<redacted>","user":{"email":"auth-b1-admin-20261001@example.invalid","role":"ADMIN","farmId":null}}
```
Successful refresh body: `{"accessToken":"<redacted>"}`.
Replay A and use B body: `{"message":"Phiên đăng nhập không hợp lệ"}`.

Exact warning message:
```text
Refresh token reuse detected userId=1 familyId=ec377382-bf31-444c-96a4-a47655c9bd84; revoked entire family
```

Additional live concurrent refresh test: two requests using one token returned 200 and 401; both the old row and replacement row were revoked in the same family. Daily scheduled cleanup deleted one revoked/8-days-expired fixture, retained the revoked/6-days-expired fixture and unrevoked/8-days-expired fixture; temporary fixtures were then removed.

Regression command: `mvn test '-Dtest=*,!DuriCareApplicationTests' -q`. Results: 114 tests, 112 passed, 2 optional live tests skipped, 0 failures/errors. The external-services application bootstrap test was excluded; real running-backend + PostgreSQL verification above covers this change's integration path. `mvn package -DskipTests -q` succeeded. Redacted proof files are under verification/auth-b4/; no tokens, credentials, or token hashes are stored there.
