# IOTLAB-SAMPLE-TRANSPORT-001 — proposed D01–D06

2026-11-29 Asia/Bangkok. CONTRACT ONLY / NOT IMPLEMENTED / NOT A LIVE GRANT. Human approved progressing the boundedHTTP repair in principle; this exact policy and new worktree still need review. Base main215a462cb1451523f5836b03155ec92089a31072 verified via GitHub MCP; source hashes in SOURCE-TRACE.json. Shared revision8a3115ee23976b13f48b54662ed18940917a8d4f remains pinned.

## D01 — Narrow compatibility repair

Only the ADMIN manual sample path may use an operator-pinned HTTP endpoint pair after explicit opt-in. HTTPS remains default. Existing public/scheduled IoTLab client, MQTT, source assignments, automatic polling, primary datasource, limited-role pool, reader/alert/LLM, Farm/Zone and FE remain unchanged. Do not weaken TLS verification globally, set localDouble=true in production, install a forwarding proxy or edit the existing approved contracts in place. Document this as an explicit amendment to targeted-sync D03 verified-TLS policy. HTTP PROVIDER_AUTH denotes credential authentication, not encrypted transport or source accuracy.

## D02 — Two configuration settings, default deny

Propose `IOTLAB_SAMPLE_ALLOW_HTTP=false` and `IOTLAB_SAMPLE_HTTP_ENDPOINTS_SHA256=` (empty). Spring property names `iotlab.targeted-sync.allow-http` and `iotlab.targeted-sync.http-endpoints-sha256`, with explicit env fallbacks. These affect only SampleTransport/new admission. No HTTP authority in request DTO or caller-controlled URL.

When both configured endpoints are HTTPS, retain full system trust/hostname validation and existing safe-URI rules; HTTP opt-in is not needed. No downgrade/fallback after TLS failure. When either endpoint is HTTP, require booleanON,64lowercasehex hash, strict endpoint validation for BOTH URLs, and exact endpoint-pair hash match. A malformed pair, missing/mismatched pin, unrecognized scheme, userinfo, query, fragment, whitespace/control or backslash fails503 ITS_RUNTIME_NOT_READY before new admission. Do not log a URL or credential in this error.

HTTP hosts must be canonical dotted-decimal IPv4 literals with no leading zeros, explicit port1..65535, no DNS resolution or alternative numeric notation; URI path must be ASCII slash-separated URL-safe characters `[A-Za-z0-9/._~-]*` with no dot/dotdot path segments. This exception is limited to operators pinning a known destination, not arbitrary DNSHTTP. HTTPS hostnames keep existing compatibility. HTTP response body/authentication and data are unencrypted: exact approval must state that.

Pin algorithm: take the configured raw strings, without trim, URI normalization, lowercasing or trailing-slash changes. UTF8 compact JSON object with keys exactly `IOTLAB_API_URL` then `IOTLAB_AUTH_URL`; values JSON-escaped with unescaped Unicode, no spaces, then SHA256 lowercasehex. Pin binds the entire auth+API URI pair including scheme/host/port/case/path. No token/password in the hash. Use existing application values; no endpoint override from a request. Safe examples and negative fixtures supplied. The actual current pair hash is6908dd655e965f613fe8c5711e9949a0d9a6074ab9dbe1f39539b79a697284d9; it is historical observation, not permission or a code constant.

With the sample featureOFF, no new credential/pin/pool requirement or endpoint network test. Invalid/missing opt-in denies only fresh manual sample work when enabled; it must not crash the normal backend or prevent authorized receipt GET/replay. Do not add an autonomous startup probe, provider login or scheduled attempt.

## D03 — Validate before durable admission, preserve replay

Keep request security order: authenticated enabled ADMIN and current Farm/Zone authorization before sensitive readiness details. Keep strict ITS-1 parse/body hash, actor+UUID xact lock and separate existing-receipt lookup. For existing sameUUID/samebody return existing receipt even if endpoint policy changed; differentbody409; no I/O, no new counters or provider reserve. Existing GET behavior stays read-only and must not depend on provider transport configuration. Sample pool/catalog/actor checks still apply.

For fresh UUID, run a **pure** transport configuration/URI/pin check before INSERT operation/slot, after replay lookup; no network/DNS, credentials emitted, additional transaction or primary datasource access. A necessary internal SampleStore.admit callback may perform only this pure check. Fresh bad policy returns503 ITS_RUNTIME_NOT_READY with0operation/item/slot/reading mutations and0provider reservations. Recheck transport immediately before fetch/send as defense-in-depth; existing exception handling and terminal outcome semantics preserved if runtime circumstances change after admission. Do not hold DBtransaction/locks across HTTP.

Keep exact per-operation4physicalHTTP sends including auth/reauth,10rows/top10skip0,90s admission deadline,5s connect/perrequest<=15s or remaining,5MB response cap, redirectNEVER, no proxy redirect credential forwarding, narrow isolated role, transaction-bound permit, fresh route fences, immutable history, atomic reading/item/counter and checkpoint/polling preservation. Never reset the aborted a01e3023… operation or promise replay retries it.

## D04 — Historical date request is separately constrained

User requested30October through1November2026. Treat inclusive whole dates in Asia/Bangkok as **proposed** `[2026-10-29T17:00:00.000Z,2026-11-01T17:00:00.000Z)`; final operator record must confirm exact timestamps before live use. That is72hours and cannot fit one24h sample. No automatic fan-out/loop/pagination; each future <=24h window is separately bounded/authorized. Current provider API includes endTime; application currently accepts boundary equality. Any adjacent windows may overlap at the endpoint; exact external-ID idempotency handles duplicates, not assumed half-open provider semantics.

Current application and SQL CHECK require from>=admissionTime-30days. At date29Nov2026, the beginning of30Oct already lies outside that boundary; as time advances eligibility only shrinks. This transport repair **does not** relax the30day predicate, fake the clock, widen SQL CHECK or bypass catalog proof. Full30Oct–1Nov ingestion therefore remains NOT_EXECUTABLE on current schema even after HTTP repair. If complete older history is essential, prepare a distinct reviewed history/migration proposal; no hidden lookback env variable is introduced by this patch. First future eligible acquisition may target a confirmed <=24h subwindow within31Oct/1Nov while still eligible, but requires new exact record/UUID/approval after merge and current preflight. No execution permission is granted here.

## D05 — API/schema/dependencies and UI

No new route, DTO field, error-code enumeration, schema/table/role/grant/catalog/sequence or dependency. Existing503 ITS_RUNTIME_NOT_READY reused for fresh transport-policy refusal; strengthen docs so201 means admission/receipt, not ingestion success. Default-OFF env examples and rollout docs are the only external configuration contract delta. No server endpoints or credentials in source control. Existing FE need not collect any URL/pin/HTTP authority. Later UI should inspect business outcome and show non-success safely; Antigravity owns UI changes.

## D06 — Authorized implementation and stop

Proposed isolated worktree `E:/CTU/LuanVan/duricare-worktrees/iotlab-sample-transport-001`, branch `be/IOTLAB-SAMPLE-TRANSPORT-001`, immutable base215a462…. Do not reuse published prior task branch or current protected workspace. Worktree creation requires explicit HUMAN permission under AGENTS.md. No reset/stash/clean. Preserve41original staged paths/hash, all prior operator history/seals and dirty shared docs. Use same approvedDOCS_ROOT/revision. Reverify remote/local base drift before provisioning; never silently rebase to another main.

After exact proposal/worktree approval: implement pure policy+pre-admission/replay order, real local-double and disposablePG tests, affected regression/JAR, docs/thesis/diff/hash reconstruction. Then STOP for exact review before stage/commit/push. Human creates/merges PR; CI/CD unchanged. No provider, cloudDBwrite/migration, live flag change, restart/deploy or secret rotation during C0/implementation. Live HTTP opt-in remains separate exact operator approval after tested implementation/merge/deploy.
