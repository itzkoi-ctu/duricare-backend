# Auth-B2 live verification — 2026-10-01

Backend: http://localhost:6767, explicit local profile, existing seeded ADMIN account.
Credentials, JWTs and cookie values are redacted; raw curl files remain in ignored target/.

| Check | Actual result |
|---|---|
| Overview without Bearer | 401 |
| CSRF bootstrap | 200; XSRF-TOKEN cookie and JSON token/headerName |
| Login | 200; access token, user summary and httpOnly refreshToken cookie |
| Login without bootstrap | 200; **both** XSRF-TOKEN and refreshToken Set-Cookie headers |
| Refresh without any Bearer, with cookie+CSRF | 200; new access token |
| Refresh with invalid Bearer, with cookie+CSRF | 200; new access token |
| Refresh with cookies but no CSRF header | 403 |
| Missing refresh cookie, valid CSRF | 401 |
| Me without/with valid Bearer | 401 / 200 |
| Logout with CSRF but no Bearer | 401 |
| Logout with Bearer+CSRF | 204; Max-Age=0 |
| Original refresh cookie after logout, valid CSRF | 401 |
| Incorrect password | 401; Sai email hoặc mật khẩu |
| Database persistence | SHA-256 hash only, 64 hex characters; revoked=true |
| HTTP session cookie | None |
| Regression suite | 96 passed, 2 optional live tests skipped; zero failures/errors |

Both test sessions were logged out. Refresh tokens were not rotated. The local cookie headers in
cookie-headers.txt intentionally use non-Secure/Lax for HTTP localhost; production defaults use Secure/None.
See [AUTH_B2.md](../../AUTH_B2.md) for exact reproducible PowerShell curl commands and deployment details.
