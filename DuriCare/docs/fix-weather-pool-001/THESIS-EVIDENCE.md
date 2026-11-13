# Proposed thesis evidence

## FIX-WEATHER-POOL-001 — optional weather versus JDBC pool

- Date/owner:2026-11-13 Asia/Bangkok; CODEX_BE; HUMAN exact implementation prompt.
- Motivation/source: Hikari total5/active5/idle0 and five HTTP worker TLS stacks
  inside Overview transactions; incident diagnosis is supplied historical runtime
  evidence, not a new production observation. Main baseline
  `ea5ef81fd9ef35776b7f8f47e3953abcd39ebd8d`; branch `be/FIX-WEATHER-POOL-001`.
- Implemented: fixed HTTP connect/read bounds, per-farm coalescing/global bounded
  fetch admission, isolated transactional DB DTO reader with explicit OSIV/outer
  transaction guards. API/schema/dependency/env/gate delta:None.
- Tested: local TLS/HTTP, concurrency, 2-connection PostgreSQL/JPA and authorization;
  focused 44PASS; broad 1250PASS/2SKIP (overlap not summed).
- Verified scope: transactions/connections released before blocked weather on the
  synthetic fixture, stale timestamp integrity and normal DTO regressions. Does
  not establish field accuracy, total network deadlines or production recovery.
- Challenges: initial compile name collision; OSIV still held connections after
  simple tx split, so reader now owns/closes a separate session; no global ORM
  change, preserving SensorDataTool repeatable-read requirements. Failed attempts
  remain in evidence. Provider's original TLS network cause remains unresolved.
- Evidence ID:EVD-FIX-WEATHER-POOL-001-01; full report/diff/XML/source/fixture hashes
  at `E:/CTU/LuanVan/verification/fix-weather-pool-001-2026-11-13/`.
- Human review pending; implementation commit/PR:Not created. Not staged/pushed,
  no migration/deploy/provider call. Canonical dirty docs unchanged; this append
  is a review proposal against approved shared packet3903e3a3, not docs-main sync.
