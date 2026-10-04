# Auth-B2: login, refresh, logout and current user

Historical B2 verification follows. Auth-B4 now rotates refresh cookies, revokes a complete family on replay/logout, and defaults cookie SameSite to Lax; see [AUTH_B4.md](AUTH_B4.md).

Reuses B1's JJWT signing/validation, BCrypt, entities, seed runner, stateless filter chain and cookie-based CSRF. No frontend authentication or refresh-token rotation is introduced in this part.

## Endpoint contract

| Endpoint | Authentication | Success |
|---|---|---|
| GET /api/auth/csrf | Public | `{token, headerName}`; materializes XSRF-TOKEN |
| POST /api/auth/login | Public, JSON email/password | `{accessToken, user:{email,role,farmId}}`; refresh cookie |
| POST /api/auth/refresh | Refresh cookie **and** CSRF; no Bearer required | `{accessToken}` |
| POST /api/auth/logout | Valid Bearer **and** CSRF | 204; revoke current user's matching refresh row and clear cookie |
| GET /api/auth/me | Valid Bearer | `{email,role,farmId}` from the database |

Other `/api/**` paths still require authentication. Unknown auth paths are no longer blanket-public. No role-specific authorization is added. Login failures (unknown email, wrong password, disabled account) return 401 with `{"message":"Sai email hoặc mật khẩu"}`. Invalid/missing/revoked/expired refresh tokens return 401 **after** CSRF validation; missing/invalid CSRF returns 403 first. `/me` and refresh check the enabled account in the DB; `/me` reflects current role/farm data rather than stale claims. Access tokens include a random `jti` so immediate refresh issues a distinct token.

Login uses a JSON request body and the explicit-origin CORS policy; Spring's existing CSRF matcher remains active for refresh/logout, including their subpaths. No blanket CSRF disable was added. Every token-bearing response is `Cache-Control: no-store`. Login appends its refresh Set-Cookie header directly to preserve Spring's independently generated CSRF Set-Cookie header.

## Cookies and cross-site deployment

`CookieCsrfTokenRepository.withHttpOnlyFalse()` persists the CSRF token in **XSRF-TOKEN**, path `/`, non-httpOnly; echo its value in **X-XSRF-TOKEN**. Plain `CsrfTokenRequestAttributeHandler` accepts the unmasked cookie token. No HttpSession or JSESSIONID is created.

The **refreshToken** cookie is httpOnly, path `/api/auth`, maxAge derived from the refresh record's expiry (default 30 days). Only its SHA-256 hex hash is stored in `refresh_token`. Logout performs a hash-and-user-ID scoped lookup; another user's cookie cannot revoke that user's row. Clearing uses the same path/security/SameSite attributes and Max-Age=0. Logout revokes refresh access, not already-issued short-lived JWTs; those expire normally.

Production defaults are **Secure; SameSite=None** for both cookies. An unrelated `*.vercel.app` frontend and VPS host are cross-site: Lax and Strict exclude cookies from cross-site fetch POSTs. For frontend/backend under the same site, set `AUTH_COOKIE_SAME_SITE=Lax`; explicit CORS origins and credentials are still required. None without Secure fails configuration. The explicit **local** profile uses non-Secure/Lax cookies for HTTP development; never deploy that profile to production.

JavaScript cannot read a backend host's cookie from a different frontend host even when httpOnly=false. Therefore use `fetch('/api/auth/csrf', {credentials:'include'})` against the backend URL, read its JSON `token`, and send X-XSRF-TOKEN plus `credentials:'include'` on refresh/logout. Login without a prior bootstrap also issues XSRF-TOKEN; bootstrap afterward supplies its value cross-host. Unrelated-domain deployments can still encounter browser third-party-cookie blocking; a same-site backend hostname or frontend proxy avoids that restriction.

References: [Spring Security CSRF](https://docs.spring.io/spring-security/reference/servlet/exploits/csrf.html), [MDN Set-Cookie](https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Headers/Set-Cookie), [MDN third-party cookies](https://developer.mozilla.org/en-US/docs/Web/Privacy/Guides/Third-party_cookies).

## Reproduce with curl.exe in PowerShell

Use the seeded account's credentials as environment variables, never literal secrets in source. This example writes token-bearing files in ignored `target/`; do not commit them.

```powershell
$base = 'http://localhost:6767'
@{email=$env:ADMIN_SEED_EMAIL;password=$env:ADMIN_SEED_PASSWORD} |
  ConvertTo-Json -Compress | Set-Content -Encoding utf8NoBOM target/login-request.json

# Bootstrap stores XSRF-TOKEN and exposes its value in JSON, without a session.
curl.exe -sS -c target/cookies.txt -o target/csrf.json "$base/api/auth/csrf"
$csrf = (Get-Content target/csrf.json -Raw | ConvertFrom-Json).token

# Login: inspect headers for refreshToken; XSRF-TOKEN already exists from bootstrap.
curl.exe -sS -b target/cookies.txt -c target/cookies.txt -D target/login.headers -o target/login.json -w '%{http_code}\n' -H 'Content-Type: application/json' --data-binary '@target/login-request.json' "$base/api/auth/login"
$access = (Get-Content target/login.json -Raw | ConvertFrom-Json).accessToken
Copy-Item target/cookies.txt target/old-cookies.txt

# No Bearer token on refresh: cookie plus matching CSRF is sufficient (200).
curl.exe -sS -X POST -b target/cookies.txt -H "X-XSRF-TOKEN: $csrf" -o target/refresh.json -w '%{http_code}\n' "$base/api/auth/refresh"
# Same cookies without the header must be rejected (403).
curl.exe -sS -X POST -b target/cookies.txt -o target/no-csrf.json -w '%{http_code}\n' "$base/api/auth/refresh"

# Safe GET only needs the Bearer token (200).
curl.exe -sS -H "Authorization: Bearer $access" "$base/api/auth/me"
# Logout with BOTH Bearer and CSRF (204), retaining the old jar for the replay test.
curl.exe -sS -X POST -b target/cookies.txt -c target/cookies.txt -H "Authorization: Bearer $access" -H "X-XSRF-TOKEN: $csrf" -D target/logout.headers -o target/logout.json -w '%{http_code}\n' "$base/api/auth/logout"
# Replay the original refresh cookie with VALID CSRF: 401, not a CSRF failure.
curl.exe -sS -X POST -b target/old-cookies.txt -H "X-XSRF-TOKEN: $csrf" -o target/revoked.json -w '%{http_code}\n' "$base/api/auth/refresh"
```

To verify login itself issues both cookies, start with a new jar and omit `-b` on login, then fetch `/csrf` using that jar for the token body. Production cookie flags are enforced in configuration tests; the live server uses the explicitly local HTTP profile.

## Verification

Sanitized results are in [verification/auth-b2](verification/auth-b2). Raw JWTs, passwords, hashes and cookie values are excluded. The end-to-end run uses actual curl and the existing seeded admin on the live backend. A JDBC query verifies a 64-character SHA-256 hash and `revoked=true` in the DB after logout. Regression tests include actual Spring CSRF cookie/header roundtrips, generic failures, disabled/expired/revoked token rejection, scoped revocation and no refresh rotation.
