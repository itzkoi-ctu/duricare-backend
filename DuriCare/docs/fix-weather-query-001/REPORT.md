# FIX-WEATHER-QUERY-001 — isolated review candidate

Base/main: fcd116be2fd9506745f306d9da605f7ceaac49f2; branch be/FIX-WEATHER-QUERY-001. HUMAN approved the fix and isolated worktree in this chat on2026-11-15 Asia/Bangkok. Frozen WEATHER C0-v2 remains5c9f680599d66c050e4eeda69c7ee92c662710b5d19bc7b743894b322856c0e5; shared docs remain3903e3a3adc3e5a7dd74583012bdda32c618b995. No API, schema, migration, quota, timeout, role or provider-policy change.

## Defect and narrow fix

WeatherJobRepository.claim previously acquired wx_worker_slot id0 FOR UPDATE before discovering an empty/not-due queue. Two worker tasks poll each second. History/forecasts create snapshots under that same control row with a250ms lock wait, so an unrelated idle claim could cause weather_store_unavailable under hosted latency. Summary does not create that snapshot. A controlled actual-service/PostgreSQL probe reproduced the503, and the same query succeeded after release. This establishes a source mechanism, not the independently captured SQLSTATE behind every production503.

The candidate adds a non-locking SELECT EXISTS hint for claimable jobs before acquiring control. The predicate matches the existing under-control queue selection, including job types, next_attempt_at and expired RUNNING leases. A false hint returns without acquiring control or reserving an attempt. A true hint authorizes nothing: all original slot/budget/lease/farm/attempt and queue rechecks still run under the unchanged control lock. If an enqueue races after the empty read, the next polling tick sees it; no durable job or reservation is lost. No retry loop, priority or altered backoff is introduced.

Snapshot creation and the pinned cleanup function remain byte-for-byte baseline after line-ending normalization. The approved API addendum normatively requires worker-control row0 and bounded cleanup on first-page admission. Those requirements are retained. Actual acquisition writes or other snapshot admissions can still cause bounded contention/503; this fix removes idle polling as an unnecessary lock holder, not all possible DB unavailability.

## Validation and limits

WeatherSnapshotConcurrencyIntegrationTest covers populated OWNER history (real cursor) and populated forecast reads while idle precheck is delayed, concurrent final-slot snapshot quota admission, rollback lock release, inline expiry cleanup and an enqueue-after-empty-hint race with exact budget reservation count. Existing Weather tests cover cross-farm scoping, pagination/late commits, quota/expiry, idempotency, lease fencing, acquisition batching/latency, bounded retries and consumers. Exact named results and baseline comparison are under E:/CTU/LuanVan/verification/fix-weather-query-001-2026-11-15. Local fixtures contain synthetic data and do not contact real providers/models.

Final counts, initial attempts and SKIP/NOT RUN classifications are recorded in that external REPORT.md and TEST-RESULTS.json. A discarded snapshot-lock prototype is retained only as historical diagnostic evidence there; it is not this candidate and is not counted as validation of this source. Runtime source/SQLSTATE attribution, deployed OWNER retest and full production Weather acceptance remain NOT VERIFIED. Prior cross-farm8PASS/2FAIL is not retroactively relabeled PASS.

## Release and rollback

No migration, new env setting, SQL unlock, credential/role change, timeout increase, job reset or snapshot deletion is required. After separate Git/release authorization, retain the four-file Compose/binding/Import setup. Retest OWNER4 history/forecasts and cursor continuation together with foreign-owner and anonymous denial; preserve snapshot quotas and reuse cursors rather than creating repeated first pages to evade capacity.

Rollback returns to the previous artifact through the normal operator-controlled process; no schema rollback or manual lock cleanup. The idle-claim contention returns with old code. Any deployment during the separate48-hour observation must be recorded as an image/restart segment, not silently treated as continuous stability of one artifact or used to extend its deadline.

Evidence ID EVD-FIX-WEATHER-QUERY-001-20261115. Motivation: remove a reproduced hosted-latency sensitivity while preserving the approved serialization contract. Implemented only in the uncommitted isolated task workspace; no canonical/shared docs, frontend, CI/CD, frozen packet or existing task source edited. Original41 staged entries and pending live-acceptance docs in the prior fix worktree remain protected. No stage/commit/push/deploy or production mutation performed for this fix.
