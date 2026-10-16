# Phase 1A.2 — verification and handoff

Implementation and live recovery verified on **2026-10-13**, final live status at approximately **15:50Z / 22:50 UTC+7**. Report finalized after continuation on 2026-10-14. The timestamps below describe that verification run, not a fresh check of the deployed service on October 14.

## Result

The time precision hypothesis was confirmed before production edits (first successful diagnostic at 2026-10-13T15:23:35Z). The final source uses a single UTC millisecond formatter, floor/ceil inclusive boundaries, persistent failure diagnostics and blocking, ADMIN reset-progress, freshness, empty-window reporting, and reconciled per-stream statistics.

Real mappings were reset and synced through a local running Spring Boot HTTP server using the real public database and IoT Lab credentials. All three source counts, per-stream fetched counts, and DB counts matched. The second sync inserted zero. All requested mappings had null pending/error/block fields and fresh measurements at verification time. The packaged application built successfully. No commit or VPS deployment was performed.

## Diagnostic output

Same historical stream-104 window: October 11 to October 12, 09:24:27.595Z. The zero-digit control loses 595ms; 3/6/9 digit variants encode the same instants.

| Fraction digits | HTTP | Count | Minimum resultTime (UTC) | Maximum resultTime (UTC) |
|---|---:|---:|---|---|
| 0 | 404 | unavailable | — | — |
| 3 (`.595`) | 200 | 89 | Oct 11 09:34:15.931 | Oct 12 09:16:50.314 |
| 6 (`.595000`) | 200 | 89 | Oct 11 09:51:10.690 | Oct 12 09:33:45.634 |
| 9 (`.595000000`) | 200 | 0 | — | — |

The 6-digit response IDs exactly matched a canonical 3-digit window shifted by **594.405 seconds**. The 9-digit response matched the canonical window shifted by **594999.405 seconds** (October 18–19, empty). Equal counts alone would have missed the 6-digit error; ID comparison and min/max confirmed it. The read-only repeat also passed. Full output: [time-window-diagnostic.json](time-window-diagnostic.json).

An additional real-source check found that requesting `[95,104,105]` together returned count 501 with **45 null results in the first 90 rows**, whereas single-stream requests returned 82/85/85 with no null results. The poller therefore requests each stream independently, preserving its page-budget rotation and existing lock. Authentication and parser rules are unchanged. Evidence: [batch-shape-diagnostic.json](batch-shape-diagnostic.json). The earlier recovery attempt that exposed the mismatch is retained as [live-recovery-batched-before-fix.json](live-recovery-batched-before-fix.json); it is not the final acceptance result.

## Real HTTP recovery evidence

Requests used a JWT signed by the configured backend JwtService for existing enabled ADMIN ID 3. This tests the authenticated HTTP route and service boundary, not the login/password flow. No token or credential is saved in evidence.

```http
POST /api/admin/iotlab/mappings/3/reset-progress  # stream 95
POST /api/admin/iotlab/mappings/1/reset-progress  # stream 104
POST /api/admin/iotlab/mappings/2/reset-progress  # stream 105
Content-Type: application/json
Authorization: Bearer <redacted>

{"from":"2026-10-12T15:49:03.416Z"}

POST /api/admin/iotlab/sync?days=1
GET /api/admin/iotlab/status
POST /api/admin/iotlab/sync?days=1
GET /api/admin/iotlab/status
```

All reset/sync/status requests returned HTTP 200. Reset with no authentication returned 401; OWNER returned 403. The audit logged exactly one line for each successful reset, containing admin ID, mapping ID and the normalized `from`.

First normalized window: **[2026-10-12T15:49:03.416Z, 2026-10-13T15:49:05.295Z]**. Each direct platform check used POST `/observations/dataStreamIds/byRange` with these exact bounds, `top=1&skip=0&count=true`, and a one-element stream ID array.

| Stream | Mapping ID | Platform count (top=1) | perStream fetched | DB rows in window | Inserted | Duplicates | Skipped |
|---|---:|---:|---:|---:|---:|---:|---:|
| 95 | 3 | 81 | 81 | 81 | 0 | 81 | 0 |
| 104 | 1 | 85 | 85 | 85 | 1 | 84 | 0 |
| 105 | 2 | 85 | 85 | 85 | 1 | 84 | 0 |
| Total | | 251 | 251 | 251 | 2 | 249 | 0 |

The earlier recovery attempt had already inserted 170 valid readings. They were retained; the final run above added two newer readings. Stream 95 already had recent readings when this task's live recovery began, unlike the older evidence in the prompt.

Second run, 15:49:50Z–15:50:28Z: **COMPLETED, fetched=251, inserted=0, duplicates=251, skipped=0, pages=3, errors=0**. Per-stream fetched/duplicates were 81/85/85; inserted was zero for every stream.

Final status:

| Stream | lastResultTime | Approximate age at verification | State | stale |
|---|---|---|---|---|
| 95 | 2026-10-13T15:33:54.435Z | 17 minutes | READY | false |
| 104 | 2026-10-13T15:45:40.557Z | 5 minutes | READY | false |
| 105 | 2026-10-13T15:45:40.557Z | 5 minutes | READY | false |

For each mapping: `pendingFrom`, `pendingTo`, `pendingEnd`, `lastError`, `lastErrorDetail`, `blockedSince`, and `restartFrom` were null; `consecutiveFailures=0`. The 7,089 readings at or below the pre-run max ID 7,111 remained present after recovery. No readings were deleted.

The new progress table's real DB security check returned `relrowsecurity=true`, `anon_select=false`, `authenticated_select=false`.

Complete request/response, status and DB evidence: [live-recovery.json](live-recovery.json). Its `assertionFailures` is empty.

## Tests and build

Final command: `mvn -o "-Dtest=IotLab*Test,ObservationResultParserTest" test`, with DB and recovery opt-ins enabled and the separate diagnostic opt-in disabled. Result: **106 cases, 103 PASS, 0 failures, 0 errors, 3 SKIP**. Two skipped cases are live diagnostics that passed in a separate explicit run; the older generic `IotLabLiveTest` remains skipped. Method-level results, including all existing regression tests: [test-results.json](test-results.json).

Required named cases, all PASS:

| Test method | Evidence |
|---|---|
| `formatterEmitsExactlyThreeDigitsForZeroThreeSixAndNineFractionalDigits` | Four parameter cases |
| `boundsFloorStartAndCeilEndIncludingSecondRolloverAndAlignedInstants` | Floor/ceil, rollover, aligned end, inclusivity |
| `mockServerReadingFractionsAsMillisecondsRejectsOldWindowAndAcceptsNewFormat` | Two mock HTTP cases: 6 and 9 digits |
| `outsideWindowCheckUsesInclusiveNormalizedBounds` | Both normalized boundary rows accepted |
| `blockedAfterThreeIdenticalFailuresOnSameWindowSurvivesPollerRestart` | Fourth attempt makes no HTTP call |
| `persistedBlockedWindowSurvivesReloadAndHttpResetPreservesReadingsAndEnforces401403` | Actual PostgreSQL persistence, HTTP reset, RLS/grants |
| `resetProgressClearsPendingAndBlockPreservesReadingsCheckpointAndAuditsAdminId` | Clear fields, preserve checkpoint, one post-commit audit |
| `resetProgressRejectsAnonymous401AndOwner403AndMalformedInput400` | HTTP authorization and malformed input |
| `resetProgressValidatesFutureTooOldAndBusyAndOwner` | Future/older-than-30-days, 409 and service role check |
| `resetWithoutFromUsesDefaultBackfillAndStatusShowsStaleOnlyWhenEnabled` | Default range and freshness boundary |
| `resetStartOverridesManualDaysOnceWithoutDiscardingExistingMeasurementCheckpoint` | Explicit restart takes precedence once |
| `perStreamSumsEqualTotalsIncludingUnknownStreamsAndRejectedResponses` | Counters reconcile, including rejected pages |
| `sameWindowStreamsAreFetchedIndividuallyToAvoidPlatformNullPadding` | Individual source requests |
| `emptyWindowLogsOneWarnIncrementsEmptyRunsAndIsNotHealthy` | One WARN, counter, pending range retained |
| `emptyWindowWithUnknownCadenceIsVisibleWithoutInventingCadenceOrBlockingBackfill` | Visible unverified empty window |
| `recoversRealStreamsAndReconcilesPlatformCountsThroughAuthenticatedHttp` | Real source + real public DB + real local HTTP |
| `comparesFractionPrecisionAndMillisecondShiftControls` | Separate live diagnostic PASS |
| `comparesBatchAndSingleStreamResponseShapeWithoutChangingParser` | Separate live diagnostic PASS |

Eight DB integration cases passed. The disposable `test_iotlab_<uuid>` schema was dropped by successful teardown; no synthetic readings were placed in public. Real recovered observations intentionally remain. An earlier fixture-only JDBC error (`prepared statement S_1 already exists`) was corrected by matching production's `prepareThreshold=0` on direct test connections; production DB/auth configuration was not altered for this error.

Packaging: `mvn -o -DskipTests package` **BUILD SUCCESS**, 2026-10-13 22:51:34 UTC+7, after the test run. Artifact: `target/DuriCare-0.0.1-SNAPSHOT.jar`. The packaging command skips tests because the separately recorded suite already ran.

## Files created/changed in this phase

Paths relative to `DuriCare/`:

- New production files under `src/main/java/ctu/project/DuriCare/device/iotlab/`: `IotLabTimeWindow.java`, `IotLabMappingProgress.java`, `IotLabMappingProgressRepository.java`.
- Changed in that package: `IotLabClient.java`, `IotLabPoller.java`, `IotLabStats.java`, `IotLabProperties.java`, `IotLabMappingService.java`, `IIotLabMappingService.java`, `IotLabAdminController.java`, `IotLabDatabaseSafety.java`.
- Configuration: `src/main/resources/application.yml`, `.env.example` — freshness warning setting.
- New tests under `src/test/java/ctu/project/DuriCare/device/iotlab/`: `IotLabTimeWindowDiagnosticLiveTest.java`, `IotLabTimeWindowTest.java`, `IotLabRecoveryLiveTest.java`.
- Updated tests in that package: `IotLabTestSupport.java`, `IotLabClientTest.java`, `IotLabPollerTest.java`, `IotLabMappingServiceTest.java`, `IotLabSecurityTest.java`, `IotLabDatabaseIntegrationTest.java`.
- Documentation: `docs/IOTLAB_PHASE1A2.md`; this report and the JSON/diff evidence files in `verification/iotlab-phase1a2/`.
- Local ignored execution helper: `target/Run-Phase1A2Tests.ps1`; build/test logs under `target/`.

Important method changes: [important-methods.diff](important-methods.diff). The Phase 1A IoT Lab files were already untracked before this task; this is a review excerpt relative to the inspected Phase 1A working tree, not a claim that all current repository changes belong to Phase 1A.2. Other existing edits were left intact.

## Unverified / limits

- The patched source/JAR has **not** been deployed to or restarted on the user's VPS/IntelliJ long-running backend. The verification server was local and stopped after testing. Running old code can reproduce the old bug; restart the intended backend with this build to make the fix persistent there.
- No new October 14 live freshness check was run; freshness is proven only at the timestamp above. Long-term scheduled operation and distributed/multi-instance locking were not tested. The original JVM-local lock is unchanged.
- The live test mocked unrelated MQTT, hard-alert, notification and LLM components and delayed schedulers. It verified no calls to these mocks; existing SAVE-ONLY regression tests also passed. It did not exercise live Telegram, LLM or MQTT services.
- Login/password and refresh-token flows were not retested; client authentication and application auth code were not changed. Reset HTTP authorization was verified.
- Unknown cadence is reported explicitly; it cannot prove a source outage by itself. Freshness for a never-ingested enabled stream is true. Reset `from` is restricted to the existing 30-day maximum backfill.
- Recovery state is persisted separately from the unchanged routing entity. Read [operating details](../../docs/IOTLAB_PHASE1A2.md) for counter semantics and reset behavior.
