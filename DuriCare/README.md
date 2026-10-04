# DuriCare backend

Spring Boot API for DuriCare. Authentication implementation and verification: [Auth-B1](AUTH_B1.md), [Auth-B2](AUTH_B2.md), [Auth-B3](AUTH_B3.md), [Auth-B4](AUTH_B4.md).

## Production deployment checklist: Vercel frontend + VPS backend

- Serve the VPS API over HTTPS with a valid certificate before enabling cross-site auth cookies.
- Set the following variables in the backend process environment. Replace the Vercel placeholder with the actual production origin:

  ```dotenv
  SPRING_PROFILES_ACTIVE=prod
  AUTH_COOKIE_SAME_SITE=None
  CORS_ALLOWED_ORIGINS=https://<real-vercel-domain>
  ```

  `prod` uses the base production settings; no separate profile file is required. Do not activate `local` in production: it permits ephemeral JWT keys and disables Secure cookies for HTTP development. Supply a strong `JWT_SECRET` and the other deployment credentials as described in `.env.example`.

- Confirm the variables are exported/injected into the JVM by the deployment launcher. Merely placing a `.env` file beside the JAR does not make Spring Boot load it automatically.
- Confirm login and rotation both emit `refreshToken` with `HttpOnly; Secure; SameSite=None; Path=/api/auth`. The CSRF cookie `XSRF-TOKEN` must also have `Secure; SameSite=None; Path=/` and remains JavaScript-readable by design on its own origin. Both cookies use the same env-driven SameSite setting. Configuring None with Secure=false is rejected at startup rather than issuing an invalid cookie.
- Set `CORS_ALLOWED_ORIGINS` to the exact Vercel HTTPS origin, with no trailing slash/path or wildcard. The existing parser accepts a comma-separated list, so additional explicitly trusted origins can be included. Credentials are enabled and `Authorization`, `Content-Type`, and `X-XSRF-TOKEN` are already allowed. The development default is `http://localhost:5173`; no Vercel domain is assumed until known.
- Frontend login, CSRF bootstrap, refresh and logout fetches must use `credentials: 'include'`. Bootstrap CSRF through `GET /api/auth/csrf` and read its JSON `token`; JavaScript on the Vercel origin cannot read the backend origin's cookies directly. Echo that token as `X-XSRF-TOKEN` for refresh/logout. Keep the existing CSRF protection enabled.
- Smoke-test login, rotation and logout from the real Vercel deployment; confirm cookies are stored/sent and CORS returns the exact allowed origin plus credentials permission. Browser third-party-cookie restrictions can still affect unrelated-domain deployments even with SameSite=None; if encountered, use same-site frontend/API domains or a same-origin proxy.

For local HTTP development, `.env.example` selects `SPRING_PROFILES_ACTIVE=local` and `AUTH_COOKIE_SAME_SITE=Lax`. The SameSite value defaults to Lax in every profile and honors the environment override; choosing None under the insecure local profile intentionally fails validation.
