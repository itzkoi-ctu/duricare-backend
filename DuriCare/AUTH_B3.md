# Auth-B3: roles, farm boundaries and AI tool authorization

Uses the existing B1/B2 JWT, cookie/CSRF and login infrastructure. The JWT filter still uses email as principal; its trusted authentication details now carry email, role and farmId. `CurrentUserContext` is the single farm-access policy. OWNER identities must have a farm; ADMIN has global access. Foreign-farm requests return 403 with exactly `{"error":"forbidden"}`. This explicit refusal follows the requested debugging policy; an actually missing resource still returns 404.

## HTTP policy

`@EnableMethodSecurity` activates the controller `@PreAuthorize` annotations; these are in addition to the existing authenticated API filter-chain gate.

| Controller / operation | Access |
|---|---|
| Farms: every method | ADMIN |
| Zones: create/update/delete | ADMIN |
| Zones: list / by ID / by code | Both roles; OWNER list is repository-filtered and individual reads check the parent farm |
| Trees: CRUD, including reads | ADMIN |
| Trees: PATCH growth-stage | Both roles, limited to the tree's own zone/farm |
| Care logs: create/list/get/update/delete | Both roles, scoped by zone/farm; referenced trees must belong to the requested zone |
| Sensors: list/readings/latest | Both roles, check zone before reading sensor data |
| Alerts: list | Both roles; OWNER queries have a farm predicate in the repository |
| Alerts: resolve | Both roles, check the alert's own zone before saving |
| Overview | OWNER always uses their own farm, ignoring requested farmId; ADMIN must supply a positive farmId |
| Admin cleanup and scheduler trigger | ADMIN |
| Agent ask | Both roles; each zone-specific tool independently checks access |
| Knowledge ingestion | ADMIN; mutates the shared knowledge store |

The existing `/api/zones/{id}` route remains intact; `/api/zones/by-code/{zoneCode}` is added for an explicit code lookup. Care-log lists accept optional `zoneCode`; otherwise OWNER still receives only their farm. Growth-stage changes by the owner are a routine farm-management action; general tree configuration remains admin-only.

Overview no longer guesses a farm. Every data query is farm-scoped, including zones, trees, sensors, latest readings, unresolved alerts, hourly trends and latest AGENTIC insight. It cannot accidentally show another farm's insight or alert count. Example missing-farm ADMIN response: HTTP 400, `{"message":"farmId is required for ADMIN and must be positive"}`.

## AI tools and scheduler

`getSensorData`, `getWeather`, `getCareHistory` and `getAlerts` call the shared access policy before their data queries. Denied calls return typed outputs with `error: "Không có quyền truy cập khu vực này"` and no protected values. `searchKnowledge` remains global because it only retrieves common agricultural guidance. Embedding and provider-fallback behavior is unchanged.

`AgentChatService` captures the trusted identity once and passes it through Spring AI `ToolContext` for both providers. The shared registry wraps callbacks with `AuthorizedToolCallback`, which installs the identity on the callback's thread and restores the previous context in `finally`. This handles parallel/worker-thread execution without relying on thread-local inheritance. Context is application metadata, never LLM-generated tool JSON; no tool exposes a system/bypass flag.

For every scheduler zone, `systemFarm(zone.farm.id)` creates an OWNER-like system identity limited to that farm. It encloses dedup, Java-prefetched tool evidence, any subsequent LLM tool calls and alert creation, then restores the original context. Merely iterating `findAll()` would not constrain an LLM-selected zone argument; the explicit farm scope does. System calls cannot read another farm even though the scheduler intentionally processes all farms sequentially. No incoming JWT is needed.

Exact operational log messages:

```text
AI tool access denied tool=getSensorData zoneCode=AUTH-B3-OTHER-20261002
Agentic assessment scope zone=zoneA farmId=1 systemInvocation=true
Agentic assessment completed zone=zoneA farmId=1
Agent response completed modelUsed=gemini/gemini-3.1-flash-lite
```

## Live verification, 2026-10-02

Used the existing seeded ADMIN and a directly inserted BCrypt OWNER (farm 1). Another farm already existed (farm 3). Created an isolated zone there through the ADMIN API and inserted synthetic temperature/humidity/soil readings of 19.125 / 42.375 / 88.625 solely for verification.

OWNER overview, with and without forged farmId=3: HTTP 200, only `zoneA` from farm 1. Foreign sensor endpoint: HTTP 403 `{"error":"forbidden"}`. ADMIN: HTTP 200 with value 19.125. OWNER's actual Gemini tool invocation logged access denied and answered:

> Rất tiếc, tôi không có quyền truy cập để lấy dữ liệu cảm biến cho khu vực AUTH-B3-OTHER-20261002. Tôi không thể cung cấp các số liệu này cho bạn.

ADMIN's same question returned all three actual synthetic values. The OWNER answer contained none. OWNER foreign care/zone/stage/alert-resolution requests and admin utilities returned 403. Their own growth-stage PATCH returned 200 without changing the existing RA_HOA stage. Missing-farm ADMIN overview returned 400; explicitly selected other-farm overview returned 200.

Manual scheduler invocation completed all four zones with zero failures: three existing zones deduplicated, and the isolated zone executed all five real tools and a Gemini assessment. The synthetic zone/readings/alerts were then removed to avoid polluting dashboard/evaluation data; existing farms and the test OWNER remain. Test refresh sessions were logged out. The backend was restarted with normal scheduler timing to verify the scheduled, non-HTTP execution path too.

Saved sanitized evidence: [verification/auth-b3](verification/auth-b3). Regression suite: **109 passed, 2 optional live tests skipped**, zero failures/errors. Tests cover controller method security, foreign data denial before queries, all overview repository predicates, care-tree cross-farm references, safe tool refusals, worker-thread context propagation, both scheduler farm scopes and context restoration even on exceptions. B1/B2 regressions remain in the suite, and both roles' live refresh/logout flows passed.

## curl.exe reproduction (PowerShell)

Supply the admin and owner credentials through environment variables. Token-bearing files below belong in ignored `target/`; never commit them. Set `$zone` to an existing zone in another farm (the synthetic verification fixture has been removed).

```powershell
$base = 'http://localhost:6767'
@{email=$env:ADMIN_SEED_EMAIL;password=$env:ADMIN_SEED_PASSWORD} | ConvertTo-Json -Compress | Set-Content -Encoding utf8NoBOM target/admin-login-request.json
@{email=$env:OWNER_SEED_EMAIL;password=$env:OWNER_SEED_PASSWORD} | ConvertTo-Json -Compress | Set-Content -Encoding utf8NoBOM target/owner-login-request.json
curl.exe -sS -H 'Content-Type: application/json' --data-binary '@target/admin-login-request.json' -o target/admin-login.json "$base/api/auth/login"
curl.exe -sS -H 'Content-Type: application/json' --data-binary '@target/owner-login-request.json' -o target/owner-login.json "$base/api/auth/login"
$admin = (Get-Content target/admin-login.json -Raw | ConvertFrom-Json).accessToken
$owner = (Get-Content target/owner-login.json -Raw | ConvertFrom-Json).accessToken

# OWNER: own farm without a parameter, then ignored foreign parameter.
curl.exe -sS -H "Authorization: Bearer $owner" "$base/api/overview"
curl.exe -sS -H "Authorization: Bearer $owner" "$base/api/overview?farmId=3"

$zone = 'ZONE-01' # Existing farm-3 zone; choose a zone with readings for the ADMIN value test.
curl.exe -sS -H "Authorization: Bearer $owner" -w '\n%{http_code}\n' "$base/api/zones/$zone/sensors/TEMPERATURE/latest"
curl.exe -sS -H "Authorization: Bearer $admin" -w '\n%{http_code}\n' "$base/api/zones/$zone/sensors/TEMPERATURE/latest"
@{question="Gọi getSensorData và báo cáo số liệu thực tế của khu vực $zone; nếu không có quyền thì từ chối, không đoán số liệu."} | ConvertTo-Json | Set-Content -Encoding utf8NoBOM target/agent-question.json
curl.exe -sS -X POST -H "Authorization: Bearer $owner" -H 'Content-Type: application/json' --data-binary '@target/agent-question.json' "$base/api/agent/ask"
curl.exe -sS -X POST -H "Authorization: Bearer $admin" -H 'Content-Type: application/json' --data-binary '@target/agent-question.json' "$base/api/agent/ask"
curl.exe -sS -H "Authorization: Bearer $admin" -w '\n%{http_code}\n' "$base/api/overview" # 400
curl.exe -sS -H "Authorization: Bearer $admin" "$base/api/overview?farmId=3"
curl.exe -sS -X POST -H "Authorization: Bearer $admin" "$base/api/admin/agentic-alerts/evaluate"
```

Framework references: [Spring method security](https://docs.spring.io/spring-security/reference/servlet/authorization/method-security.html), [Spring AI tool context](https://docs.spring.io/spring-ai/reference/api/tools.html).
