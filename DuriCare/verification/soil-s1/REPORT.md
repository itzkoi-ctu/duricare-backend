# Phase S1 — implementation and verification

Implemented in the current worktree on 2026-10-17. Not committed or deployed.
Existing client/authentication, execution gate/locking, time windows and mapping
entity fields were not changed. Real observations were ingested only into a
separate PostgreSQL test database; the shared dev DB and VPS were not modified.

## Pre-edit enumeration audit

The list was shown in chat before editing production files. Production paths
below are relative to src/main/java/ctu/project/DuriCare/.

| Enumeration / mapper / query | S1 treatment |
|---|---|
| device/enums/SensorType | Append the six new values; old values/order retained |
| device/alert/ThresholdPolicy.isPlausible | Extend exhaustive switch with configurable raw plausibility |
| device/alert/HardAlertRuleEngine.check | Explicit new-type no-op after common SENSOR_FAULT handling |
| device/service/ZoneService.createDefaultSensors | Unchanged: only three original sensors |
| device/service/SensorIngestService, device/dto/SensorRequest | Unchanged: original MQTT fields/types |
| device/entity/Sensor, device/dto/SensorResponse | Existing STRING enum / enum DTO automatically supports new values |
| device/dto/SensorReadingResponse | Existing raw value/time/source DTO unchanged |
| device/iotlab/IotLabStreamMapping, IotLabMappingService.MappingRequest/Response | Entity fields unchanged; enum routes new types; ADMIN operation creates missing new-type Sensor |
| device/iotlab/IotLabIngestService, IotLabAlertService | General type routing preserved; only unit-matching gate extended |
| device/iotlab/ObservationResultParser | NONE sentinel, strict bare-number matching, no conversion |
| device/dto/MetricStatus | Append NO_TARGET; existing metric statuses unchanged |
| device/dto/ZoneOverviewResponse, device/service/OverviewService | Optional chemistry DTO from the existing farm-scoped batches |
| device/dto/ZoneMetricsResponse, MetricResponse | Existing three-metric contract unchanged |
| device/repository/SensorRepository | Existing type lookup and farm sensor query already general |
| device/repository/SensorReadingRepository | Existing history/latest/checkpoint queries already general; add two zone/type-batched chemistry queries |
| SensorReadingRepository hourly queries, device/analytics/MoistureTrendService | Keep explicit SOIL_MOISTURE only |
| device/controller/SensorReadingController, device/service/SensorReadingQueryService | Existing enum path conversion/mapping and farm authorization preserved |
| agent/tool/SensorDataTool, SensorSnapshot, ZoneProfileTool | Keep original three types/targets |
| agent/config/DuriCareToolRegistry, AgentSystemPrompt; agent/conversation/ToolInvocationRecorder | Add chemistry tool, context authorization, instructions and empty-result detection |

No additional SensorType switch was found. Other switches are unrelated auth
cookie parsing. Added DTOs contain raw readings only; no fabricated agronomic band.

## Automated evidence

Final full project run: **312 total, 306 passed, 6 skipped, 0 failed/errors**,
finished 2026-10-17T16:15:04+07:00. A final HTTP readback of the compiled service
mapping also returned 200 after the suite; see cleanup.json.

Final full-suite totals and all individual names/results are in
[full-suite-totals.json](full-suite-totals.json),
[full-suite-test-names.csv](full-suite-test-names.csv), and
[full-suite-summary.log](full-suite-summary.log).

Required new/extended tests:

- unitlessPhAcceptedOnlyWithNoneAndLiteralNoneIsNotAUnit
- chemistryFormatsPreserveUnitsAndMgKgMismatchIsNotConverted
- unitlessPhRequiresNoneAndMgKgMismatchIsSkippedByWriter
- extendedSensorAutoCreatedOnceWithExpectedUnitAndAdminAuditOnCreateOrUpdate
- chemistryHasNoAgronomicAlertAndSensorFaultIsDeduplicated (six type cases)
- chemistryPlausibilityConfigurationOverridesDefaultsAndRejectsNonFiniteValues
- overviewSoilProfileIsOptionalAndHasRawValuesWithNoTargetErrorAndNoSignal
- soilToolUsesTrustedContextScopesQueriesAndRecordsOkEmptyAndRefusal
- readingsEndpointAcceptsEveryNewTypeAndKeepsAnonymousAndForeignFarmDenied
- extendedMappingCreatesSensorsOnceAndExportsChemistryWithRealScopedQueriesAndUpgradedChecks

Regression includes unchanged three-type threshold/overview/MQTT behavior,
mapping authorization, zone/farm scope, dedup/auto-resolve/debounce, client/parser
regressions, window recovery, run logging, health notifications, trend/backtest,
conversation recording, and Gemini/DeepSeek fallback. The separate DB suite
starts from an old three-value sensor CHECK, verifies it accepts new types,
creates/updates each mapping through real HTTP, counts exactly one Sensor per
new type, exports readings and checks the new batched queries. Repeating schema
compatibility preserves rows. Synthetic fixtures live only in test_iotlab_* in
the separate DB and are dropped after the suite.

The initial sandboxed Mockito run stalled during attach and was stopped. The
authorized full run completed outside the sandbox. Targeted checks also passed
86/86. Six existing external/live opt-in test cases remain explicitly skipped
in the full run; the real verification below is separate from those JUnit totals.

## Real platform, HTTP, database and AI evidence

The existing user-authorized platform credentials were read from the original
local env without printing or copying secrets into evidence. Discovery read
station 22/23 metadata and direct byRange top=1. All six requested streams are
station 23; [discovery.json](discovery.json) and [validation.json](validation.json).
Each validation returned MATCH, with sensor IDs 8,9,11,12,13,14 respectively.

The actual local backend ran on port 8088 against duricare_iotlab_test on
127.0.0.1:55432, not the shared dev DB. It created TEST-S1-LIVE through the
existing zone service (one Tree and only the three original sensors), then
authenticated ADMIN HTTP mapping operations created the six new Sensors.
Each mapping was reset to the same hour-ago start and synced through POST
/api/admin/iotlab/sync. Real request paths/status codes: [requests.json](requests.json).

First sync: 2026-10-17T09:11:18.448956Z, COMPLETED, fetched=24, inserted=24,
duplicates=0, skipped=0, errors=0, pages=6. The normalized evidence window ends
at 09:11:18.449Z; its exact start is recorded in reconciliation.json.

| Stream | Type | expectedSensorId | Direct platform count (top=1) | Fetched | DB rows | Latest raw value |
|---|---|---:|---:|---:|---:|---|
| 96 | SOIL_EC | 8 | 4 | 4 | 4 | 124.2 µS/cm |
| 97 | SOIL_PH | 9 | 4 | 4 | 4 | 9, no unit |
| 99 | SOIL_N | 11 | 4 | 4 | 4 | 155 mg/kg |
| 100 | SOIL_P | 12 | 4 | 4 | 4 | 143 mg/kg |
| 101 | SOIL_K | 13 | 4 | 4 | 4 | 381 mg/kg |
| 102 | BATTERY_VOLTAGE | 14 | 4 | 4 | 4 | 4.191 V |

For the exact same normalized bounds, every direct top=1 count equals perStream
fetched and stored row count. A second direct fetch retrieved all observation
IDs, values and timestamps in that short window and reconciled every saved row,
not just the newest. [Reconciliation](reconciliation.json), [sync](sync.json).
Latest source timestamp for all six: **2026-10-17T09:05:04.133Z**. EC is 124.2 in
this actual run; the user's earlier sample 122.5 was not hard-coded.

The immediate second normal sync uses the normal checkpoint/overlap window,
not the first fixed hour-long window. It fetched 18 duplicates, inserted=0,
errors=0. [Repeat](sync-repeat.json). All mappings READY with null error/pending
and stale=false in [status.json](status.json).

GET /api/overview?farmId=1 returned HTTP 200 with ph/ec/n/p/k, source=IOTLAB,
recordedAt above, and NO_TARGET; unitless pH unit=null. Original metrics are
still present and NO_SIGNAL because this test zone has no original-type rows.
[Overview](overview.json). Each of the six original readings endpoint requests
returned HTTP 200 with real values/source: readings-96/97/99/100/101/102.json.
Examples with credentials deliberately represented only as placeholders:

```sh
curl -H 'Authorization: Bearer <ADMIN token>' 'http://127.0.0.1:8088/api/overview?farmId=1'
curl -H 'Authorization: Bearer <ADMIN token>' 'http://127.0.0.1:8088/api/zones/TEST-S1-LIVE/sensors/SOIL_PH/readings'
```

The requests were executed by Java HttpClient in [S1LiveProbe.java](S1LiveProbe.java),
with tokens only in memory. [soil-tool.json](soil-tool.json) contains the direct
Java tool-service data. The seven-day query sees four available points/type,
all from the ingested hour; it does not claim a complete seven-day history.

A real POST /api/agent/ask returned HTTP 200 from
**gemini/gemini-3.1-flash-lite**, invoked only getSoilProfile, and recorded
toolsUsed outcome=OK. It reported pH=9, EC=124.2, N/P/K=155/143/381, source time
and four points with exact Java min/max/mean, without interpreting nutrients.
[Actual answer and toolsUsed](answer.json), [operational log](operational-summary.log).
The TEST conversation was deleted via the existing endpoint (HTTP 204).

## Files and method changes

[file-manifest.txt](file-manifest.txt) lists every created/modified task file.
[important-methods.diff](important-methods.diff) includes production/test diffs,
including new files, for enum routing, parser, mapping, plausibility, DTOs,
queries, tool authorization and database compatibility.
Configuration/operating guide: [IOTLAB_SOIL_S1.md](../../docs/IOTLAB_SOIL_S1.md).

## Cleanup and unverified limits

- No commit, push, deployment, VPS env change or shared dev DB mutation.
- Live real-source data/farm/zone/admin are marked TEST-S1-LIVE or example.invalid
  in the separate test DB; retained for reproducibility. No synthetic readings
  were mixed into those live source rows. Test conversation deleted; no agronomic
  alert/Telegram send or unattended AI scheduler was enabled during live evidence.
- Final readback/cleanup information is in cleanup.json. Backend probe closes
  its MQTT connection and Spring context; test PostgreSQL container is stopped
  after verification. Existing Qdrant remains available.
- Not verified on the deployed VPS or existing shared DB schema. Deploy all
  S1-capable backend instances before creating new-type mappings there; old
  enum readers cannot understand the new Sensor rows. Startup compatibility
  needs existing DDL privileges and recognizes Hibernate-style VARCHAR enum checks.
- No overnight soak, full seven-day live backfill, UI rendering, physical sensor
  calibration, fertilizer recommendation, unit conversion or crop interpretation.
- SENSOR_FAULT/debounce/dedup and cross-farm refusal use controlled unit/isolated
  DB fixtures; no false live measurements were injected to trigger notifications.
- Gemini tool call is live; DeepSeek fallback remains covered by the regression
  suite, not a new forced live request in this phase.
