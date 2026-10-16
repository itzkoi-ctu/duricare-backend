# Phase 1B-lite — implementation and verification

Verified 2026-10-16 (Asia/Bangkok). Implementation follows DuriCare/SKILL.md and the project owner's decision: IoT Lab is normal zone data for technical validation. No crop/profile concept was added. No client, parser, mapping model or locking changes.

## 1. Pre-edit exclusion list and changes

The list below was shown in chat before any code edit. The original source-filter lines are preserved in [exclusions-before.txt](exclusions-before.txt).

| Location | Before | Phase 1B-lite |
|---|---|---|
| SensorReadingRepository.findBySensorZoneCodeAndSensorTypeOrderByRecordAtAsc | Excluded IOTLAB | Includes all sources |
| ...AndRecordAtGreaterThanEqualOrderByRecordAtAsc | Excluded IOTLAB | Includes all sources |
| ...AndRecordAtLessThanEqualOrderByRecordAtAsc | Excluded IOTLAB | Includes all sources |
| ...AndRecordAtBetweenOrderByRecordAtAsc (List overload) | Excluded IOTLAB | Includes all sources |
| ...AndRecordAtBetweenOrderByRecordAtAsc (Pageable overload) | Excluded IOTLAB | Includes all sources |
| findFirstBySensorZoneCodeAndSensorTypeOrderByRecordAtDesc | Excluded IOTLAB | Includes all sources; recordAt then ID descending |
| findLatestReadingsPerSensor | Excluded IOTLAB; MAX(id) defined latest | Includes all sources; latest recordAt then ID |
| findLatestReadingsForFarm | Excluded IOTLAB; MAX(id) defined latest | Includes all sources; same farm scoping retained; latest recordAt then ID |
| findSoilMoistureHourlyAveragesForFarm | Native SQL excluded IOTLAB | Includes all sources; same farm filter |
| findSoilMoistureHourlyAveragesSince | Native SQL excluded IOTLAB | Includes all sources |
| HardAlertRuleEngine.check | Early return for IOTLAB | Normal shared check path with optional common debounce |

No independent source exclusions were found in these downstream paths:

- OverviewService uses findLatestReadingsForFarm and hourly aggregates; both now include IOTLAB.
- SensorReadingQueryService uses the six history/latest query methods; SensorDataTool.getSensorData delegates to getLatest. It now returns real IoT values and individual measurement timestamps.
- MoistureTrendService.load uses the pageable time-range query; both analyze/getMoistureTrend and backtest consume those rows.
- AssessmentEvidenceService.collect calls the registered getSensorData and getMoistureTrend tools; AgenticAlertScheduler consumes that evidence. These paths inherit the query changes without another source list or algorithm.

Additional previous barriers: IotLabReadingWriter only persisted rows, and evaluate-alerts only emitted a not-implemented warning. The writer remains persistence-only. A new IotLabAlertService is called from the poller after the mapping's complete pending window and progress are saved. It selects the newest successfully saved external ID returned by ingestion, verifies the saved zone/type and recorded-time freshness, and calls the existing hard-alert transaction. Duplicate rows use the same persisted reading and normal alert dedup. If a resumed window ends in a short empty segment, the evaluator reloads the persisted reading at that mapping checkpoint; the same age and zone/type checks apply.

Incomplete/error windows do not evaluate. Historical rows are never evaluated row by row. Default evaluate-alerts remains false. Disabled mappings stop feeding new data; existing saved history remains visible. Debounce N=1 preserves existing behavior; N>1 uses the chronological last N readings of that sensor from all sources. Recovery logic remains immediate.

Files: [file-manifest.txt](file-manifest.txt). Production diff against the local pre-phase snapshot: [important-methods.diff](important-methods.diff), with line-ending-only differences ignored. Configuration and ADMIN metadata instructions: [IOTLAB_PHASE1B_LITE.md](../../docs/IOTLAB_PHASE1B_LITE.md).

## 2. Named tests and full-suite result

One full project `mvn -o test` run finished at 17:24:26+07:00: **292 total, 286 passed, 6 skipped, 0 failed/errors**. Database integration tests ran on a separate PostgreSQL 17 Docker database (port 55432), never shared dev Supabase. [Totals](full-suite-totals.json), [summary](full-suite-summary.log), [all individual names/results](full-suite-test-names.csv).

Required checks passed:

| Test name | Result / behavior |
|---|---|
| manualBackfillOf2000HistoricalRowsCreatesZeroAlertsAndZeroNotifications | PASS: 2000 committed historical violations, zero engine calls, alerts or notifications |
| freshNewestOutOfRangeRaisesOneRepeatDeduplicatesAndBackInRangeAutoResolves | PASS: only newest fresh row evaluated; one HARD/notification; repeat zero additional; recovery resolves |
| resumedWindowEndingWithEmptySegmentEvaluatesItsFreshPersistedCheckpoint | PASS: real isolated DB; completed resumed window evaluates its previously saved newest reading |
| flagFalsePersistsFreshViolationWithoutAnyEvaluation | PASS: reading saved; zero engine/notification/LLM calls |
| n2SingleViolationDoesNotRaiseAndTwoConsecutiveViolationsRaiseForEitherSource | PASS for MQTT/null source and IOTLAB |
| debounceN2NeedsTwoReadingsAndIncludesMixedMqttAndIoTProvenance | PASS with real DB and mixed provenance; immediate recovery |
| n2NormalReadingBreaksStreakAndStillResolvesImmediately | PASS |
| n1DefaultPreservesImmediateMqttBehaviorWithoutHistoryQuery | PASS |
| mqttRetainsThreeReadingsNullSourceAndHardAlertCalls | PASS |
| overviewSensorDataHistoryAndHourlyAggregatesIncludeIoTValuesAndRetainMqtt | PASS: all ten repository queries, overview/tool timestamps, older later-inserted backfill cannot become latest |
| moistureTrendToolAndBacktestUseIoTSoilReadings | PASS: real isolated DB, 145 IoT soil readings, real analyzer/tool/backtest path |
| alertEvaluationRunsOnlyAfterCompleteWindowAndCommittedProgress | PASS |
| incompleteWindowCannotEvaluateEvenItsFreshSavedReading | PASS |
| flagFalseMeansNoEvaluationOrLookup | PASS |
| disabledMappingMeansNoEvaluation | PASS |
| oldNewestReadingIsSkipped | PASS |
| freshnessBoundaryIsInclusiveAndUsesRecordedTime | PASS |
| noSavedReadingAndFutureReadingAreSkipped | PASS |
| remappedDuplicateDoesNotEvaluateThePreviousZone | PASS |
| directIotLabReadingUsesTheSameHardAlertPathAsMqtt | PASS: SENSOR_FAULT path retained |

Existing hard-alert dedup/recovery/SENSOR_FAULT, auth/farm scoping, scheduler evidence and Gemini/DeepSeek fallback unit suites passed. The six skipped cases are the existing explicit external/live opt-in tests: AgentToolDiagnosticsLiveTest (1), HardAlertRuleEngineLiveTest (1), IotLabLiveTest (1), IotLabRecoveryLiveTest (1), IotLabTimeWindowDiagnosticLiveTest (2). Real operational verification below is separate from these JUnit totals.

The first full run exposed one hourly scheduler fixture depending on the old global cadence default. That fixture now explicitly sets 60 minutes; the final full run above passed. Analyzer and scheduler business logic were not changed to satisfy the fixture. Earlier targeted run: 138 total, 134 passed, 4 skipped.

## 3. Running backend, overview and actual tool answer

A normal backend on localhost:8087 used the existing real mappings of zone 9 / TESTTH / farm 4. No zone names, stages or mapping flags were changed. Unrelated AI scheduling was delayed and MQTT subscribed only to a task-specific empty topic. Credentials and bearer tokens were held in process memory and omitted from evidence.

Requests:

```http
GET /api/admin/iotlab/status
Authorization: Bearer <ADMIN token>

GET /api/overview?farmId=4&trendHours=24
Authorization: Bearer <ADMIN token>

POST /api/agent/ask
Authorization: Bearer <ADMIN token>
Content-Type: application/json

{"question":"Chỉ đọc số đo cảm biến mới nhất của zone TESTTH bằng getSensorData, nêu giá trị và thời gian đo từng cảm biến; không tư vấn hoặc ước lượng.","zoneCode":"TESTTH"}
```

[Overview HTTP 200](overview-farm-4.json), [actual getSensorData output](sensor-data-tool-real.json), [independent read-only DB connection](database-independent-evidence.json), [automated reconciliation](reconciliation.json):

| Sensor | Value | recordedAt UTC | Provenance |
|---|---:|---|---|
| Temperature | 26.2 °C | 2026-10-16T09:48:52.767Z | IOTLAB |
| Air humidity | 90.4 % | 2026-10-16T09:48:52.767Z | IOTLAB |
| Soil moisture | 44.1 % | 2026-10-16T09:53:51.547Z | IOTLAB |

All values/timestamps match across DB, overview, tool and the successful answer. The soil timestamp is independent of temperature/humidity. Overview also exposes the real IoT soil hourly trend and the new HARD alert.

The first normal Gemini request returned HTTP 500 because its provider returned **503 high demand**; [original HTTP response](answer-zone-9.json). Fallback on 503 was not added. A second normal backend run used the existing **test-only simulated Gemini 429** flag and real DeepSeek service, with ingestion/alerts disabled. [Successful HTTP 200 answer](answer-fallback-429-zone-9.json) reports modelUsed=deepseek/deepseek-flash and toolsUsed=[getSensorData, outcome OK]. [Tool trace](fallback-tool-summary.log) records requestId a43cbb39-98e9-442f-b173-ca6df9f101f3 and the actual invocation. Its answer includes all three real values and exact recordedAt timestamps. The successful test conversation was deleted through its existing API (HTTP 204); the failed request transaction rolled back.

## 4. Scheduled sync with alerts enabled on Telegram test chat

The existing Telegram chat was explicitly authorized by the user as test. A genuine Spring scheduled run used evaluate-alerts=true, alert-max-age-minutes=60 and N=1. [Status](status-after-scheduled.json), [per-mapping decision and notification log](operational-summary.log), [database evidence](database-real-evidence.json).

Run: 2026-10-16T10:03:45.598249Z–10:08:20.868163Z; SCHEDULED, COMPLETED, errors=0. It caught up a backlog: 739 fetched, 730 inserted, 9 duplicates, 11 pages; duration 275269ms, fetchMs=710, dbCheckMs=88783, dbInsertMs=175733. No batching/ingestion optimization was introduced.

| Stream | Mapping | Fetched | Inserted | Duplicates | Decision |
|---|---:|---:|---:|---:|---|
| 95 | 3 | 197 | 194 | 3 | evaluated |
| 104 | 1 | 271 | 268 | 3 | evaluated |
| 105 | 2 | 271 | 268 | 3 | evaluated |

Exactly three newest-reading evaluations occurred across the mapping windows; no historical per-row alert evaluation. Before the run, zone 9 had no alerts. After: one unresolved HARD alert ID **472**, type **AIR_HUMIDITY**, severity INFO, for **90.4% outside [75,85]**. Telegram acknowledged exactly one notification, message ID **470**. Temperature 26.2 and soil 44.1 in the existing DAU_TRAI stage did not create alerts. All pending fields and lastError were null; all mappings READY. The real alert and real readings were preserved.

## 5. Cadence and configuration report

Independent last-three-day DB medians: station 22 streams 104/105 = **1015.5985s (~16m55.6s)**; station 23 stream 95 = **1056.4625s (~17m36.5s)**. Short ~12-second intervals exist; station 23 also has a maximum gap **7397.267s (~123m17s)**. These are observed distributions, not a guarantee of fixed sampling.

- overview stale remains 60min (~3.4–3.5 cycles); IoT freshness remains 120min (~6.8–7.1 cycles). They fit nominal cadence but are lenient. The observed station-23 gap can exceed the freshness warning threshold.
- Trend expected interval changes **60 → 17.6min**, in YAML/properties defaults and .env.example. Actual verification runtime used 17.6.
- minCoverage stays 0.25 and minPoints stays 6. At a 48h window, 164 points are expected and 41 usable points satisfy the minimum overall coverage. Existing minSpan=6h, segment coverage, R², stuck, age and gap gates still apply. Six adjacent platform samples alone span only ~85–88min and fail the 6h span gate.
- No analyzer/backtest algorithm changed. No cross-station synchronization or resampling added. The guide lists every current value and tradeoff, including the global cadence override for other source cadences.

## 6. ADMIN metadata instructions and cleanup

[Operating guide](../../docs/IOTLAB_PHASE1B_LITE.md) documents GET/PUT zone metadata, preserving all existing fields/code, then PATCH /api/trees/{treeId}/growth-stage through existing endpoints. These metadata mutations were not executed.

All synthetic fixtures used TEST prefixes in the separate DB. Test schemas were dropped (remaining count=0). Dev also had zero test_iotlab schemas. The test DB container was stopped. Both task Java probes were terminated after context closure because the existing MQTT lifecycle leaves a connected client thread. Qdrant remains available for local development. No commit, deployment or .env mutation was performed. Temporary simulated429/evaluation settings belonged only to stopped probe processes.

## 7. Not verified / limits

- Successful normal Gemini answer is unverified because the real provider returned 503. The real DeepSeek answer and existing 429 fallback path are verified; no fallback-on-503 behavior is claimed.
- No overnight soak, production deployment or real-time agronomic accuracy validation. The project owner's technical validation decision is applied as requested.
- N=2, repeat-run dedup and auto-resolve were exercised with controlled isolated-DB/unit fixtures; the live run used N=1 and produced one real humidity alert, without changing real readings to induce recovery.
- No live LLM agentic assessment/scheduler alert was invoked; its evidence uses the same tools and is covered by existing full-suite tests. The live scheduled evidence is the IoT ingestion scheduler.
- Cadence configuration cannot repair source gaps, flat/stuck sensors or missing data. A single global expected interval approximates the two independent feeds.
- The real backlog run took about 4m35s. Performance optimization is outside this phase and was not implemented.
- Existing MQTT shutdown behavior was not changed. Real alert ID 472 and all real readings are intentionally retained for review.


