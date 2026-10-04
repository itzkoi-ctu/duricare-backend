# Auth-B3 verification — 2026-10-02

Actual curl requests used ADMIN and OWNER (farmId 1) on http://localhost:6767.
Farm 3 already existed. An isolated ADMIN-created test zone held synthetic readings only.
All raw credentials, JWTs and cookie values remain outside this directory in ignored target/.

- `live-flow.json`: HTTP statuses, exact Gemini refusal/admin answer, cross-farm leak checks.
- `owner-overview.json`: full live farm-1 overview with its scoped latest insight/trends/counts.
- `agent.log`: actual blocked getSensorData invocation and provider provenance.
- `scheduler.json` / `scheduler.log`: all four zones completed, no failures; three dedup skips, one real tool/LLM assessment.
- `background-scheduler.json` / `background-scheduler.log`: after cleanup/restart, the real scheduling-1 thread completed all three remaining zones across farms 1 and 3 without any HTTP/JWT context or failures.
- `auth-regression.json`: owner own-zone stage PATCH and both roles' refresh/logout successes.
- `tests.json`: 111 tests, zero failures/errors, 2 optional skipped (109 passed).
- `fixture.json`: verification zone metadata; this synthetic zone has since been removed.
- `cleanup.json`: synthetic zone/readings/alerts removed; existing farms preserved; test OWNER retained.

Role/farm implementation and exact PowerShell curl commands are documented in [AUTH_B3.md](../../AUTH_B3.md).
