# FIX-WEATHER-WRITE-001 — local review candidate

Base/main: 09f77cf22a3e67be2adec26c11445acbc23b0578. HUMAN authorized the fix and new isolated worktree in this chat on 2026-11-15 Asia/Bangkok. Approved WEATHER C0-v2 remains 5c9f680599d66c050e4eeda69c7ee92c662710b5d19bc7b743894b322856c0e5; postgres compatibility approval is inherited. Normative packet, API fields/error codes, migrations, timeouts, flags and provider policies are unchanged.

## Problem / implementation

A real diagnostic response passed offline parsing. Separate offline probes proved TransactionTimedOutException was mislabeled terminal INVALID_PAYLOAD. The original writer issued three JDBC statements per value, so a seven-day response could exceed a short transaction budget over a hosted connection. This is a reproduced latency sensitivity, not proof of the original production exception.

WeatherAcquisitionRepository now writes groups of at most 250 points using parameterized jsonb_to_recordset. Each group inserts immutable values, resolves existing IDs in a separate statement, then inserts capture membership. Keeping lookup separate avoids the single-statement ON CONFLICT snapshot trap. Hashes, nulls, numbers, time support, acquisition IDs and existing reading identity are preserved. All groups remain inside the original fenced transaction; a later failure rolls back earlier groups and checkpoint together. No schema/function/ACL changes.

WeatherWorker records safe job/stage/exception-class metadata for transaction, data access and unexpected runtime failures. It preserves reserved attempts for existing bounded lease recovery rather than mislabeling these exceptions INVALID_PAYLOAD. No raw SQL, exception message, token or provider body is logged. Parse validation failures retain their original terminal handling. No new public error enum or changed retry budget is introduced.

## Validation / evidence

Named XML results, baseline comparison, actual response replay, source/JAR hashes, full patch and preservation checks are retained under E:/CTU/LuanVan/verification/fix-weather-write-001-2026-11-15. The same 672-point / 20 ms-per-statement PostgreSQL fixture makes the baseline writer time out, while the bounded writer succeeds. Tests cover all-or-nothing rollback across batches, reused value IDs, replay, concurrency, stale leases, location changes, missing boundaries, budget limits, history, HTTP pool behavior and consumers.

Final counts and exact timings are in the external REPORT.md and TEST-RESULTS.json. Earlier runs and harness failures are retained. Broad offline DB/Qdrant tests are explicitly SKIP when no target is supplied, separate from focused PostgreSQL tests. No real provider or production DB call is used. Real Supabase latency and deployed behavior remain NOT VERIFIED.

## Operator release and rollback

No new env variable or migration is required. Keep the existing four-file Compose/binding/Import setup and approved postgres compatibility configuration. Do not re-run expansion, rewrite failed jobs, refund budgets, delete observations, or change their status by SQL. After HUMAN review and a separately authorized release, inspect current queue/leases and use a bounded operator acceptance window on farm 4. Existing terminal FAILED jobs remain history. Future scheduled acquisitions use normal dedup keys; manual backfills require a separately deliberate request.

For rollback, stop new collection/backfill through operator flags and account for in-flight leases before returning to the old artifact. The database shape is unchanged; retain history/volumes. Old writer latency limitations and coarse failure codes return with the old artifact. No deployment, commit/push, PR or canonical-doc change is authorized by this report.

Thesis evidence ID: EVD-FIX-WEATHER-WRITE-001-20261115. Motivation: bridge loopback correctness and hosted-DB latency. Implemented in isolated uncommitted source; tested with controlled fixture latency; production root cause and real throughput remain unresolved. Existing source/model semantics and FE independence are unchanged.
