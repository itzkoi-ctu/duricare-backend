# Auth-B4 live evidence

Verified 2026-10-02 against localhost:6767 and the project's PostgreSQL database. See ../../AUTH_B4.md for exact curl commands, responses, cookie policy and implementation details.

- live-flow.json: HTTP statuses and redacted bodies for login, rotation, replay, family invalidation, independent login and missing-CSRF rejection.
- after-login.json / after-rotation.json / after-theft.json: actual family UUID and DB row states, without token hashes or raw values.
- fresh-family.json / after-fresh-rotation.json: independent login and working rotation after theft detection.
- concurrent-reuse.json: simultaneous requests return 200/401 and invalidate the replacement.
- schema.json: UUID family column, NOT NULL, default and zero null families after Hibernate update.
- cleanup.json: old revoked row deleted; recent revoked and old unrevoked rows retained. Temporary fixtures removed afterward.
- events.log: warning/cleanup log lines only, with no credentials or token values.
- tests.json: regression totals (2 optional live tests skipped).
