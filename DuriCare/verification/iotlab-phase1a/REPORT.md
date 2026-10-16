# DuriCare Phase 1A — IoT Lab SAVE-ONLY verification report

**2026-10-12 update:** The operator has now supplied live mapping-validation, persisted-reading and repeat-sync evidence: stream 104 / station 22 / Zone 9; MATCH; repeated sync fetched 1686, inserted 0, duplicates 1686, pages 19, errors 0, COMPLETED. See [operator-reported live verification](E:/CTU/LuanVan/duricare-backend/DuriCare/verification/iotlab-phase1a/live-operator-verification-2026-10-12.md). Statements below about unavailable live verification describe the original implementation/test session; the linked update records the new evidence and remaining limits. The agent has not independently fetched these live responses.

## A. Implementation summary

Implemented an isolated IoT Lab observation client, dynamic persisted mappings, numeric/unit/time parsing, idempotent save-only ingestion, scheduled/manual synchronization, durable backfill windows, ADMIN management and safe status reporting. The integration defaults to disabled. No mappings or credentials are seeded. MQTT listener and SensorIngestService code were not modified.

IoT Lab rice-field data is excluded at both write-path and existing business-read boundaries. Source timestamps use the existing `recordAt` field. Single-row transactions isolate duplicate races/partial persistence failures. Window groups share a bounded page budget and rotate to avoid starvation. Incomplete windows survive loss of the poller's in-memory state.

Implementation and automated/database verification are provided. Live IoT Lab verification remains unavailable because no IoT Lab environment credentials were configured. Phase 1B has not been implemented.

Read the [operating guide](E:/CTU/LuanVan/duricare-backend/DuriCare/docs/IOTLAB_PHASE1A.md) for all property limits, endpoint bodies, checkpoint semantics and recovery behavior.

## B. Changed files

Modified existing files:

| File | Purpose |
|---|---|
| [.env.example](E:/CTU/LuanVan/duricare-backend/DuriCare/.env.example) | Empty credential names and disabled integration/live-test defaults |
| [SecurityConfig.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/auth/SecurityConfig.java) | Require ADMIN for the entire IoT Lab route namespace |
| [SensorReading.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/entity/SensorReading.java) | Nullable provenance fields and composite database uniqueness |
| [SensorReadingRepository.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/repository/SensorReadingRepository.java) | External-ID existence check; source exclusion in all current business queries; schema-aware native aggregates |
| [HardAlertRuleEngine.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/alert/HardAlertRuleEngine.java) | Reject IOTLAB before any agricultural processing |
| [application.yml](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/resources/application.yml) | Isolated environment-backed properties and suppression of Hibernate's credential-bearing connection banner |

Created implementation files:

| File | Purpose |
|---|---|
| [IotLabProperties.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabProperties.java) | Defaults, sanitized validation, HTTP and ignored-alert warnings |
| [IotLabConfig.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabConfig.java) | Qualified UTC clock/HTTP client and property registration |
| [IotLabException.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabException.java) | Controlled fixed error codes without sensitive causes |
| [IotLabClient.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabClient.java) | Form authentication, synchronized token cache, one 401 retry, POST observations and verified station shape |
| [ObservationResultParser.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/ObservationResultParser.java) | Pure numeric/unit/classification/time parsing |
| [IotLabStreamMapping.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabStreamMapping.java) | Mapping, independent checkpoint, unit diagnostic and durable recovery state |
| [IotLabStreamMappingRepository.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabStreamMappingRepository.java) | Eager zone loading for lists, enabled mappings, duplicate-stream checks |
| [IIotLabMappingService.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IIotLabMappingService.java) | Mapping service contract |
| [IotLabMappingService.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabMappingService.java) | Authorized DTO CRUD, reference validation, grouped read-only metadata checks |
| [IIotLabIngestService.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IIotLabIngestService.java) | Ingestion contract |
| [IotLabIngestService.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabIngestService.java) | Stream filtering, skips, units, deterministic ascending order and idempotent inserts |
| [IotLabReadingWriter.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabReadingWriter.java) | One REQUIRES_NEW transaction per accepted reading |
| [IotLabStats.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabStats.java) | Run counters and immutable status snapshots |
| [IotLabExecutionGate.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabExecutionGate.java) | Shared in-process single-flight/mapping-mutation lock |
| [IotLabPoller.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabPoller.java) | Fixed windows, compatible bulk requests, bounded defensive pagination, durable recovery and aggregate reporting |
| [IotLabAdminController.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabAdminController.java) | Validated ADMIN HTTP endpoints and secret-free DTO status |
| [IotLabDatabaseSafety.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabDatabaseSafety.java) | Verify actual uniqueness after ORM update and restrict mapping-table Data API access |

Created tests/support:

| File | Purpose |
|---|---|
| [IotLabTestSupport.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/IotLabTestSupport.java) | Synthetic fixtures, mutable clock and real local mock HTTP server |
| [ObservationResultParserTest.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/ObservationResultParserTest.java) | Every supplied measurement/time variant and malformed/unit cases |
| [IotLabClientTest.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/IotLabClientTest.java) | Wire contract, token cache/renewal/concurrency, one 401 retry, errors/timeouts and station sample |
| [IotLabIngestServiceTest.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/IotLabIngestServiceTest.java) | Idempotency, deterministic ordering, malformed/unit skips, isolated race/failure handling |
| [IotLabPollerTest.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/IotLabPollerTest.java) | Windows/checkpoints, pagination/cursors, mapping failures, fair page budget and single-flight |
| [IotLabMappingServiceTest.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/IotLabMappingServiceTest.java) | Scoping, duplicate/reference rejection, update/delete and grouped metadata outcomes |
| [IotLabSecurityTest.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/IotLabSecurityTest.java) | All six ADMIN/OWNER/anonymous route checks, input validation and secret-free status |
| [IotLabSaveOnlyTest.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/IotLabSaveOnlyTest.java) | Hard-alert isolation, save-only dependency/event boundary, ignored alert flag, unchanged MQTT and fail-closed schema guard |
| [IotLabDatabaseIntegrationTest.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/IotLabDatabaseIntegrationTest.java) | Real PostgreSQL ORM upgrade, legacy NULLs, constraint/races, business-query isolation, running HTTP backend and durable backfill reload |
| [IotLabLiveTest.java](E:/CTU/LuanVan/duricare-backend/DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/IotLabLiveTest.java) | Opt-in read-only live authentication/small-page smoke test |

Created documentation/evidence: this report, [operating guide](E:/CTU/LuanVan/duricare-backend/DuriCare/docs/IOTLAB_PHASE1A.md), [HTTP/DB evidence](E:/CTU/LuanVan/duricare-backend/DuriCare/verification/iotlab-phase1a/database-http-evidence.json), [named test results](E:/CTU/LuanVan/duricare-backend/DuriCare/verification/iotlab-phase1a/test-results.json), [important method diff](E:/CTU/LuanVan/duricare-backend/DuriCare/verification/iotlab-phase1a/important-methods.diff), and [schema/cleanup evidence](E:/CTU/LuanVan/duricare-backend/DuriCare/verification/iotlab-phase1a/schema-evidence.json).

The supplied `station22-sample.json` was read, not modified. Existing uncommitted moisture-trend/AI changes were preserved; they are not this task's implementation. The review diff is relative to HEAD, so its Pageable repository overload was already present before this task. No commits were made.

Temporary ignored files under `target`: `IotLabSchemaProbe.java`, `Write-IotLabReport.ps1`, downloaded `iotlab-supabase-changelog.md`, and `iotlab-*.log` compilation/test attempts. Maven generated its normal classes, compiler metadata and Surefire XML/text reports. These are build/inspection artifacts, not committed source or live API evidence.

## C. Database changes

- New `iotlab_stream_mapping` table with the requested mapping fields and foreign key to existing Zone; SensorType uses the existing enum. Stream ID is unique. No new mandatory local Sensor relationship was introduced.
- Nullable `last_observed_unit` diagnostic, `pending_from`, `pending_to`, `pending_end`, and optimistic `version` support observability and durable safe recovery.
- Existing `sensor_reading` gains nullable String `source` and `external_id`, plus `uk_sensor_reading_source_external` uniqueness.
- PostgreSQL permits multiple legacy rows with NULL constrained values; a real pre-update row retains its value/time and gains NULL provenance fields. Duplicate non-null source/ID writes are rejected by the actual database.
- Existing `ddl-auto=update` is retained. The test starts from the legacy table shape and confirms real column/constraint creation; startup explicitly fails if uniqueness is absent.
- Mapping RLS is enabled and PUBLIC/anon/authenticated access revoked. Backend database access follows the project's existing privileged JDBC convention.
- Production/public schema was inspected only; this task did not deploy the schema extension there. Temporary schemas/fixtures are removed after testing. Final cleanup evidence is linked above.

The [PostgreSQL documentation](https://www.postgresql.org/docs/current/ddl-constraints.html) documents default NULL-distinct uniqueness. Supabase's [RLS guidance](https://supabase.com/docs/guides/database/postgres/row-level-security) informed mapping-table isolation.

## D. Configuration

Required environment names when enabled: `IOTLAB_AUTH_URL`, `IOTLAB_API_URL`, `IOTLAB_USERNAME`, `IOTLAB_PASSWORD`; `IOTLAB_CLIENT_ID` defaults to `iotlab`. No values are included here. All requested defaults and optional environment names are documented in the operating guide.

`IOTLAB_EVALUATE_ALERTS=true` only emits the sanitized not-implemented warning; it never enables alert evaluation. Live smoke testing additionally requires `IOTLAB_LIVE_TEST=true` and operator-supplied `IOTLAB_LIVE_STREAM_IDS`. The database test uses `IOTLAB_DB_TEST=true` and existing DB environment credentials without displaying them.

## E. Test results

The final per-test inventory and class totals are appended below from Surefire XML. Each executed test is listed by its exact name and result; skipped tests are listed separately by status. No skipped test is represented as a pass.

Earlier attempts encountered and resolved:

1. Test compilation errors involving a conflicting Role import and the actual User→Farm relationship; corrected to repository conventions.
2. Windows Java IPC/loopback denial; corrected with an accessible workspace `jdk.net.unixdomain.tmpdir` and authorized network execution.
3. Two database-evidence failures in `realPersistenceIsIdempotentPreservesSourceTimeAndOrdering` and `durableBackfillCursorSurvivesReloadAndCompletesOlderObservationsAtPageLimit`: session search_path was unreliable through transaction pooling. Test SQL, native aggregates and new schema-safety SQL now qualify the intended schema. The corrected database suite passed.
4. Hibernate's old INFO connection banner exposed a credential-bearing JDBC URL during the first runtime attempt. The logger is now suppressed and the old task log was redacted. Published evidence contains no connection URL or credentials.

The pre-existing `DuriCareApplicationTests.contextLoads` was not executed: it starts configured external integrations without this task's isolation. Full Boot startup and actual HTTP are covered by the isolated database test. Existing live hard-alert/AI diagnostic tests and the new live IoT Lab test retain opt-in gates.

## F. Live API results

**Not executed against the real IoT Lab server.** Required IoT Lab environment credentials were absent. Authentication, POST observations, 401 handling, timeout behavior and station-shape parsing were verified against a local HTTP mock; this is not a claim of live remote availability or deployed API compatibility beyond the supplied contract.

The backend HTTP test ran the actual Spring Boot application on localhost with a random port and real PostgreSQL in a temporary schema. It exercised:

```text
PUT  /api/admin/iotlab/mappings                -> 200 (ADMIN, synthetic mapping)
POST /api/admin/iotlab/sync?days=3             -> 200, COMPLETED
POST /api/admin/iotlab/sync?days=3             -> 200, COMPLETED
GET  /api/admin/iotlab/status                 -> 200 (ADMIN)
POST /api/admin/iotlab/mappings/validate       -> 200, MATCH (supplied metadata served by mock)
GET  /api/admin/iotlab/status                 -> 403 (OWNER)
GET  /api/admin/iotlab/status                 -> 401 (anonymous)
```

Exact sanitized response bodies and database min/max timestamps are in `database-http-evidence.json`. No authorization token is stored in that artifact. The station MATCH is sample-backed, not a live mapping validation.

## G. Idempotency evidence

| Local backend test | Fetched | Inserted | Duplicates | Skipped | Pages | Errors |
|---|---:|---:|---:|---:|---:|---:|
| First synchronization | 2 | 2 | 0 | 0 | 1 | 0 |
| Second synchronization, same observations | 2 | 0 | 2 | 0 | 1 | 0 |

Per-stream inserts: stream 104 → 2 then 0. Database rows for that synthetic mapping: 2; original source times match the saved minimum and maximum. This is synthetic input over real persistence/HTTP, not evidence of field measurement accuracy.

The separate persistence test inserts 2 then 0 from identical complete input. A real duplicate constraint and concurrent writers are tested; the next insert succeeds after the race. A page-size=1/max-pages=1 database backfill completes in five reload-based runs and retains all three observations including the oldest. Source checkpoints stay unchanged while retrieval is incomplete.

## H. Observation timing analysis

**Not available for real 72-hour observations.** The supplied sample contains station metadata, not the populated observation response. There are no real per-stream counts, distinct timestamps, min/max/median/average gaps, long-gap distributions, repeated timestamps or duplicate-ID counts to report.

`count=2709` is an observed response count from the request, not sufficient evidence of a particular number of cycles. No cycle arithmetic or reason for the difference was invented. The synthetic backfill data proves recovery behavior only.

## I. SAVE-ONLY isolation evidence

- Real backend synchronization verifies zero calls to HardAlertRuleEngine, NotificationSender, AgentChatService and ThresholdPolicy, including when `iotlab.evaluate-alerts=true`.
- The hard-alert guard returns before zone locks, tree/alert repositories, thresholds and NotificationSender; a direct defensive-boundary test confirms zero interactions downstream.
- Ingestion and writer have no notification, LLM, agricultural-rule or event-publisher dependencies. SensorReading has no entity listener/PostPersist callback. Inspection found no related Spring event/async consumer or database business trigger.
- Real repository queries for ranges/latest/farm/latest-per-sensor and native trends exclude IoT Lab data. The real SensorDataTool still returns the legacy MQTT value when a newer out-of-range IoT Lab reading exists. Calling that tool explicitly in its isolation test is not an invocation caused by ingestion.
- MQTT regression verifies three readings with NULL source/externalId and the original three hard-alert calls. MQTT source files were left unchanged.
- The application has one notification abstraction, NotificationSender, implemented by TelegramNotificationSender. No separate push/email services were found. Verifying zero calls to the abstraction covers the implemented Telegram path; no nonexistent service implementation is claimed tested.

## J. Limitations

- Real IoT Lab authentication, first/second live synchronization, remote mapping validation and 72-hour analysis remain unverified.
- Stream 95 is absent from the supplied station 22 metadata. Its remote station/sensor/unit must be confirmed by the operator; no mapping was seeded or declared calibrated.
- The deployed API's maximum supported page size and stable snapshot semantics remain unknown. Only verified POST behavior and the supplied station structure are used.
- Offset changes that preserve counts/IDs can be undetectable. Defensive pagination and overlap reduce risk; they do not create a server snapshot guarantee. Very dense same-timestamp pages require a higher configured page budget.
- Single-flight and group rotation are process-local. Multiple ingesting instances require distributed coordination. Database uniqueness/versioning remains a separate persistence safeguard.
- The last completed run's statistics are in memory; durable mapping checkpoints/cursors remain visible after restart. Manual sync is synchronous and resumes existing pending work before beginning a new requested range.
- Mapping changes revisit a backfill but do not relocate/rewrite previously persisted external IDs. Generic raw repository methods remain internal and must not become future agricultural-data paths.
- PostgreSQL timestamp storage is microsecond precision; every supplied source fractional-second format is preserved. Higher precision than the existing database type is not promised.
- Production DDL is not applied here. Unique-index creation can lock a table or fail on conflicting non-null historical provenance; the startup guard then fails closed. Backend DB privileges must permit ORM DDL and mapping RLS changes.
- No Phase 1B zone profile, context-aware agriculture, IoT Lab alerts/notifications/LLM, unit conversion or device control was added. The task made no Git commit.

<!-- GENERATED_TEST_RESULTS -->

## Executed tests — final verified results

Total: 241; PASSED: 238; FAILED: 0; ERROR: 0; SKIPPED: 3.

Exact command: `mvn -o '-Dtest=*Test,!DuriCareApplicationTests' test`, with IOTLAB_DB_TEST=true and accessible Java IPC directory. Live IoT Lab opt-in remained unset.

| Test class | Passed | Skipped |
|---|---:|---:|
| ctu.project.DuriCare.agent.config.AgentToolDiagnosticsLiveTest | 0 | 1 |
| ctu.project.DuriCare.agent.config.DeepSeekConfigurationTest | 4 | 0 |
| ctu.project.DuriCare.agent.conversation.AgentConversationServiceTest | 4 | 0 |
| ctu.project.DuriCare.agent.conversation.AgentMemoryTest | 2 | 0 |
| ctu.project.DuriCare.agent.conversation.AgentRateLimiterTest | 2 | 0 |
| ctu.project.DuriCare.agent.conversation.ConversationApiTest | 3 | 0 |
| ctu.project.DuriCare.agent.conversation.ToolInvocationRecorderTest | 2 | 0 |
| ctu.project.DuriCare.agent.knowledge.KnowledgeConfigurationTest | 2 | 0 |
| ctu.project.DuriCare.agent.knowledge.KnowledgeIngestServiceTest | 2 | 0 |
| ctu.project.DuriCare.agent.knowledge.KnowledgeRankingTest | 6 | 0 |
| ctu.project.DuriCare.agent.scheduler.AgenticAlertSchedulerTest | 10 | 0 |
| ctu.project.DuriCare.agent.service.AgentChatServiceTest | 15 | 0 |
| ctu.project.DuriCare.agent.service.AssessmentEvidenceServiceTest | 1 | 0 |
| ctu.project.DuriCare.agent.service.AssessmentGroundingCheckTest | 2 | 0 |
| ctu.project.DuriCare.agent.tool.AlertToolTest | 4 | 0 |
| ctu.project.DuriCare.agent.tool.CareHistoryToolTest | 4 | 0 |
| ctu.project.DuriCare.agent.tool.KnowledgeSearchToolTest | 2 | 0 |
| ctu.project.DuriCare.agent.tool.WeatherToolTest | 4 | 0 |
| ctu.project.DuriCare.agent.tool.ZoneProfileToolTest | 1 | 0 |
| ctu.project.DuriCare.auth.AdminSeedRunnerTest | 3 | 0 |
| ctu.project.DuriCare.auth.AgentFarmScopingTest | 5 | 0 |
| ctu.project.DuriCare.auth.AuthEndpointsTest | 4 | 0 |
| ctu.project.DuriCare.auth.FarmAuthorizationTest | 6 | 0 |
| ctu.project.DuriCare.auth.JwtServiceTest | 4 | 0 |
| ctu.project.DuriCare.auth.RefreshTokenRotationTest | 3 | 0 |
| ctu.project.DuriCare.auth.ScopedRepositoryTest | 3 | 0 |
| ctu.project.DuriCare.auth.SecurityConfigTest | 4 | 0 |
| ctu.project.DuriCare.device.alert.AlertCleanupServiceTest | 1 | 0 |
| ctu.project.DuriCare.device.alert.AlertControllerTest | 6 | 0 |
| ctu.project.DuriCare.device.alert.HardAlertRuleEngineLiveTest | 0 | 1 |
| ctu.project.DuriCare.device.alert.HardAlertRuleEngineTest | 11 | 0 |
| ctu.project.DuriCare.device.analytics.MoistureBacktestTest | 4 | 0 |
| ctu.project.DuriCare.device.analytics.MoistureTrendAnalyzerTest | 18 | 0 |
| ctu.project.DuriCare.device.analytics.MoistureTrendServiceTest | 2 | 0 |
| ctu.project.DuriCare.device.controller.OverviewControllerTest | 2 | 0 |
| ctu.project.DuriCare.device.iotlab.IotLabClientTest | 11 | 0 |
| ctu.project.DuriCare.device.iotlab.IotLabDatabaseIntegrationTest | 6 | 0 |
| ctu.project.DuriCare.device.iotlab.IotLabIngestServiceTest | 5 | 0 |
| ctu.project.DuriCare.device.iotlab.IotLabLiveTest | 0 | 1 |
| ctu.project.DuriCare.device.iotlab.IotLabMappingServiceTest | 6 | 0 |
| ctu.project.DuriCare.device.iotlab.IotLabPollerTest | 15 | 0 |
| ctu.project.DuriCare.device.iotlab.IotLabSaveOnlyTest | 6 | 0 |
| ctu.project.DuriCare.device.iotlab.IotLabSecurityTest | 5 | 0 |
| ctu.project.DuriCare.device.iotlab.ObservationResultParserTest | 27 | 0 |
| ctu.project.DuriCare.device.service.OverviewServiceTest | 7 | 0 |
| ctu.project.DuriCare.device.service.WeatherServiceTest | 4 | 0 |

### ctu.project.DuriCare.agent.config.AgentToolDiagnosticsLiveTest

- **SKIPPED** — `compareAskAndStructuredAssessmentWithTheSameRegisteredClients`

### ctu.project.DuriCare.agent.config.DeepSeekConfigurationTest

- **PASSED** — `bothClientsAreAvailableWithGeminiSelected`
- **PASSED** — `deepseekTransportFailureIsNotRetried`
- **PASSED** — `unsafeOptionsFailClosed`
- **PASSED** — `yamlDisablesThinkingOnWireIncludingToolContinuation`

### ctu.project.DuriCare.agent.conversation.AgentConversationServiceTest

- **PASSED** — `existingHistoryAndNewZoneHintArePassedWithoutReusingOldZoneAsAnAuthorizationBypass`
- **PASSED** — `foreignConversationCannotBeReadDeletedOrContinuedEvenByAdmin`
- **PASSED** — `newChatSavesCompletedPairWithTraceAndReturnsCompatibleFields`
- **PASSED** — `unauthorizedHintIsRejectedBeforeCreationOrLlmAndListingIsRepositoryScoped`

### ctu.project.DuriCare.agent.conversation.AgentMemoryTest

- **PASSED** — `budgetExcludesWholeOldPairInsteadOfOrphaningOrTruncatingAdvice`
- **PASSED** — `latestCompleteTurnsAreChronologicalAndBoundedByCount`

### ctu.project.DuriCare.agent.conversation.AgentRateLimiterTest

- **PASSED** — `eleventhRequestIs429AndUserWindowsAreIndependentAndExpireAt60Seconds`
- **PASSED** — `simultaneousRequestsCannotExceedTheLimit`

### ctu.project.DuriCare.agent.conversation.ConversationApiTest

- **PASSED** — `allConversationEndpointsAreAuthenticated`
- **PASSED** — `otherUsersConversationReadDeleteAndContinueReturn404`
- **PASSED** — `ownerOtherFarmHintReturns403AndQuestionValidationReturns400`

### ctu.project.DuriCare.agent.conversation.ToolInvocationRecorderTest

- **PASSED** — `capturesArgumentsAndOutcomesIncludingDenialWithoutPersistingPayloadOrExtraSecrets`
- **PASSED** — `sharedCallbackRecordsEachInvocationAndSchedulerWithoutRecorderIsUnaffected`

### ctu.project.DuriCare.agent.knowledge.KnowledgeConfigurationTest

- **PASSED** — `runnerIsAbsentUnlessExplicitlyEnabled`
- **PASSED** — `yamlPlacesQdrantAndEmbeddingUnderSpringAi`

### ctu.project.DuriCare.agent.knowledge.KnowledgeIngestServiceTest

- **PASSED** — `reingestionUsesSameSevenIdsAndWarns(CapturedOutput)`
- **PASSED** — `unavailableCollectionDoesNotStartEmbedding`

### ctu.project.DuriCare.agent.knowledge.KnowledgeRankingTest

- **PASSED** — `clampsSimilarityAndDoesNotInventTierForUnsourcedPayload`
- **PASSED** — `coefficientsTierWeightsAndReturnCountAreBoundFromConfig`
- **PASSED** — `compareUsesExactlyOneCandidateFetch`
- **PASSED** — `loaderRejectsDuplicateIdsBadTierAndBadStage`
- **PASSED** — `stageFilterMatchesSpecificPlusNullStageAndCombinesTopic`
- **PASSED** — `tierDWithHigherSimilarityLosesInWeightedButWinsInSimilarityOnly`

### ctu.project.DuriCare.agent.scheduler.AgenticAlertSchedulerTest

- **PASSED** — `alertCreatedDuringLlmCallPreventsAnotherSave`
- **PASSED** — `configuredMaxAgeResolvesOldRowsButFreshAgenticStillSuppressesCall`
- **PASSED** — `databaseSaveFailureDoesNotSendNotification`
- **PASSED** — `fallbackAlertKeepsModelMetadataWithinDatabaseLimit`
- **PASSED** — `falseOutcomeDoesNotSaveOrNotify`
- **PASSED** — `invalidStructuredAssessmentsDoNotCreateAlerts`
- **PASSED** — `oneZoneLlmFailureDoesNotStopNextZone`
- **PASSED** — `preemptiveAlertPreservesJavaComputedNumbersAndConfiguredHorizon`
- **PASSED** — `savesNotifiesAndDeduplicatesNextRunWhileHardAlertsDoNotSkipAssessment`
- **PASSED** — `staleAgenticIsResolvedAndFreshAssessmentRuns`

### ctu.project.DuriCare.agent.service.AgentChatServiceTest

- **PASSED** — `emptyRetrievalCannotLeakUnfoundedNumbersIntoAskOrSchedulerAdvice`
- **PASSED** — `forcedFallbackCarriesReturnedSourceThroughToolContextAndRetainsCitation`
- **PASSED** — `midConversation429ReplaysExactRoleHistoryAndViewingContext`
- **PASSED** — `otherHttpErrorsNeverFallback(int)[1]`
- **PASSED** — `otherHttpErrorsNeverFallback(int)[2]`
- **PASSED** — `otherHttpErrorsNeverFallback(int)[3]`
- **PASSED** — `otherHttpErrorsNeverFallback(int)[4]`
- **PASSED** — `otherHttpErrorsNeverFallback(int)[5]`
- **PASSED** — `otherHttpErrorsNeverFallback(int)[6]`
- **PASSED** — `primarySuccessIsTaggedInControllerAndNeverCallsDeepseek`
- **PASSED** — `simulationSkipsGeminiAndFallbackFailureIsNotRetried`
- **PASSED** — `structuredFallbackUsesSameSchemaAndMalformedOutputDoesNotFallback`
- **PASSED** — `timeoutNeverFallsBack`
- **PASSED** — `tool429DoesNotTriggerChatFallback`
- **PASSED** — `wrapped429ReplaysSamePromptExactlyOnceAndTagsActualModel`

### ctu.project.DuriCare.agent.service.AssessmentEvidenceServiceTest

- **PASSED** — `usesRealToolComponentsAndIncludesRetrievedGuidanceAndCanonicalThreshold`

### ctu.project.DuriCare.agent.service.AssessmentGroundingCheckTest

- **PASSED** — `integerAndVietnameseDecimalFormattingAreRecognized(CapturedOutput)`
- **PASSED** — `inventedNumbersProduceWarningWithoutThrowing(CapturedOutput)`

### ctu.project.DuriCare.agent.tool.AlertToolTest

- **PASSED** — `mapsBothSourcesFromUnresolvedQueryForResolvedZoneId`
- **PASSED** — `missingDataAndLookupFailuresReturnEmpty`
- **PASSED** — `missingSourceDoesNotDiscardAlert`
- **PASSED** — `missingZoneAndBlankCodeDoNotQueryAlerts`

### ctu.project.DuriCare.agent.tool.CareHistoryToolTest

- **PASSED** — `missingHistoryAndRepositoryFailureReturnEmpty`
- **PASSED** — `missingZoneAndBlankCodeReturnEmptyWithoutCareQuery`
- **PASSED** — `omittedAndNonPositiveLimitsDefaultToFive`
- **PASSED** — `preservesNewestFirstOrderAndMapsPerformerWithRequestedLimit`

### ctu.project.DuriCare.agent.tool.KnowledgeSearchToolTest

- **PASSED** — `failureReturnsEmptyGuidance`
- **PASSED** — `passesStageAndTopicAndRecordsSourcesForCitationCheck(CapturedOutput)`

### ctu.project.DuriCare.agent.tool.WeatherToolTest

- **PASSED** — `getWeather_validZone_delegatesToWeatherService`
- **PASSED** — `getWeather_weatherServiceReturnsNull_returnsEmptySnapshot`
- **PASSED** — `getWeather_zeroRainfall_setsRainExpectedToFalse`
- **PASSED** — `getWeather_zoneNotFound_returnsEmptySnapshot`

### ctu.project.DuriCare.agent.tool.ZoneProfileToolTest

- **PASSED** — `usesTheLowestIdRepresentativeTreeAndSameThresholdPolicyAsOverview`

### ctu.project.DuriCare.auth.AdminSeedRunnerTest

- **PASSED** — `createsEncodedAdminAndDoesNotOverwriteExistingUser`
- **PASSED** — `missingSeedCredentialsFailClosed`
- **PASSED** — `seedBeanIsAbsentByDefaultAndPresentOnlyWhenExplicitlyEnabled`

### ctu.project.DuriCare.auth.AgentFarmScopingTest

- **PASSED** — `callbackPropagatesTrustedIdentityToWorkerAndRestoresIt`
- **PASSED** — `exceptionalScopeAlsoRestoresCaller`
- **PASSED** — `fiveZoneToolsRefuseWithoutReadingProtectedData`
- **PASSED** — `missingContextFailsClosedAndAdminHasGlobalAccess`
- **PASSED** — `schedulerEvaluatesBothFarmsWithDifferentScopesAndRestoresCaller`

### ctu.project.DuriCare.auth.AuthEndpointsTest

- **PASSED** — `genericLoginFailuresAndDisabledUser`
- **PASSED** — `loginRefreshLogoutUsesRealCsrfCookieAndHashOnlyPersistence`
- **PASSED** — `logoutCannotRevokeAnotherUsersTokenAndCookiesAreSecureByDefault`
- **PASSED** — `refreshRejectsMissingUnknownExpiredRevokedAndDisabledUsers`

### ctu.project.DuriCare.auth.FarmAuthorizationTest

- **PASSED** — `alertListsFilterInRepositoryAndForeignResolveNeverWrites`
- **PASSED** — `knowledgeExperimentIsAdminOnlyAndUsesTypedFilters`
- **PASSED** — `ownerOverviewIgnoresProvidedFarmWhileAdminMustChoose`
- **PASSED** — `roleGatesAreActiveForEveryAdminOperation`
- **PASSED** — `sensorRoutesDenyForeignFarmBeforeReadingQueryAndAdminPasses`
- **PASSED** — `zoneReadsGrowthStageAndEveryCareOperationCheckOwnership`

### ctu.project.DuriCare.auth.JwtServiceTest

- **PASSED** — `accessClaimsAndOwnerScope`
- **PASSED** — `missingSecretFailsExceptExplicitLocalAndWeakKeysFail`
- **PASSED** — `refreshIsOpaqueRandomAndOnlyHashIsPersisted`
- **PASSED** — `rejectsExpiredTamperedWrongKeyAndMissingExpiry`

### ctu.project.DuriCare.auth.RefreshTokenRotationTest

- **PASSED** — `cleanupUsesRetentionCutoffAndRejectsNegativeRetention`
- **PASSED** — `expiredRevokedTokenStillTriggersFamilyRevocation`
- **PASSED** — `rotatesSingleUseTokenAndReplayRevokesOnlyItsFamily`

### ctu.project.DuriCare.auth.ScopedRepositoryTest

- **PASSED** — `directForeignOverviewFailsBeforeAnyRepositoryReads`
- **PASSED** — `overviewScopesEveryQueryIncludingTrendsAndInsight`
- **PASSED** — `zoneAndCareListsFilterInRepositoriesAndCareTreeCannotCrossFarm`

### ctu.project.DuriCare.auth.SecurityConfigTest

- **PASSED** — `credentialedCorsOnlyAllowsExplicitOriginsAndRejectsWildcardConfig`
- **PASSED** — `protectedApiReturns401AndValidBearerPassesWithoutSession`
- **PASSED** — `realCsrfCookieAndHeaderWorkWithoutHttpSession`
- **PASSED** — `refreshAndLogoutNeedCsrfEvenWithValidBearer`

### ctu.project.DuriCare.device.alert.AlertCleanupServiceTest

- **PASSED** — `keepsNewestPerZoneAndTypeExpiresOnlyOldAgenticAndIsIdempotent`

### ctu.project.DuriCare.device.alert.AlertControllerTest

- **PASSED** — `dashboardDefaultsToUnresolvedAcrossZones`
- **PASSED** — `emptyHistoryReturnsArrayAndMissingZoneReturns404`
- **PASSED** — `resolveAlertSetsResolvedTrueAndReturnsAlertResponse`
- **PASSED** — `resolveAlertUnknownIdReturns404`
- **PASSED** — `unsupportedAndMalformedFiltersReturn400WithoutQueries`
- **PASSED** — `zoneEndpointUsesOrderedQueryAndSerializesFlatResponse`

### ctu.project.DuriCare.device.alert.HardAlertRuleEngineLiveTest

- **SKIPPED** — `repeatedViolationCreatesOneRowAndOneNotificationThenRecoveryResolvesIt`

### ctu.project.DuriCare.device.alert.HardAlertRuleEngineTest

- **PASSED** — `humidity_outOfRangeAndInRange`
- **PASSED** — `sensorFault_duplicateImplausibleReading_doesNotRaiseDuplicateAlert`
- **PASSED** — `sensorFault_readingBackInPlausibleRange_autoResolvesSensorFaultAndEvaluatesThreshold`
- **PASSED** — `sensorFault_readingOutsidePlausibleRange_raisesSensorFaultAndDoesNotRaiseThresholdAlert`
- **PASSED** — `soilMoisture_backInRange_resolvesBothDryAndWetAlerts`
- **PASSED** — `soilMoisture_dryViolation_alreadyHasSoilTooDry_doesNotRaiseDuplicate`
- **PASSED** — `soilMoisture_dryViolation_resolvesSoilTooWetAndRaisesSoilTooDry`
- **PASSED** — `soilMoisture_wetViolation_resolvesSoilTooDryAndRaisesSoilTooWet`
- **PASSED** — `temperature_backInRange_resolvesExistingAlert`
- **PASSED** — `temperature_outOfRange_existingAlertExists_doesNothing`
- **PASSED** — `temperature_outOfRange_noExistingAlert_createsAlertAndSendsNotification`

### ctu.project.DuriCare.device.analytics.MoistureBacktestTest

- **PASSED** — `futureSpikeCannotBecomeObservedGroundTruthCrossing`
- **PASSED** — `invalidAndUnboundedBacktestsAreRejected`
- **PASSED** — `linearBacktestHasZeroMaeAndNoFutureLeakage`
- **PASSED** — `unreachedCrossingsAreCensoredNotZeroError`

### ctu.project.DuriCare.device.analytics.MoistureTrendAnalyzerTest

- **PASSED** — `alreadyBelowHasNoFutureCrossing`
- **PASSED** — `cleanLinearDryingUsesFixedClockAndExactCrossing`
- **PASSED** — `conflictingDuplicatesCannotDependOnInputOrder`
- **PASSED** — `futureDataNeverChangesHistoricalAnalysis`
- **PASSED** — `invalidWindowIsRejected`
- **PASSED** — `isolatedSpikeIsExcludedWithoutDiscardingReturnToNormal`
- **PASSED** — `lowConfidenceIsExplicitWhenMinimumOnlyPasses`
- **PASSED** — `minimumCoverageAndGapAreConfigurable`
- **PASSED** — `noisyDryingReportsFitQuality`
- **PASSED** — `olderOutOfRangePointIsCountedAndExcluded`
- **PASSED** — `poorR2SuppressesForecast`
- **PASSED** — `risingAndFlatAreNotDrying`
- **PASSED** — `slowRiseOutsideTwoHourWindowIsNotWateringEvent`
- **PASSED** — `sparseDataHasNoProjectionNumbers`
- **PASSED** — `stageDependentTargetsComeFromThresholdPolicy`
- **PASSED** — `staleAndLatestInvalidReadingsNeverProduceForecast`
- **PASSED** — `stuckSensorSuppressesAllFitAndProjectionNumbers`
- **PASSED** — `wateringInMiddleFitsOnlyLatestDryingSegment`

### ctu.project.DuriCare.device.analytics.MoistureTrendServiceTest

- **PASSED** — `serviceUsesCanonicalStageTargetsAndChecksAccessBeforeReadingData`
- **PASSED** — `trustedToolContextIsFarmScopedAndRecorderStoresOnlyArgumentsAndOutcome`

### ctu.project.DuriCare.device.controller.OverviewControllerTest

- **PASSED** — `getOverview_withoutTrendHours_returnsFullDtoAndOmitsSoilMoistureTrend`
- **PASSED** — `getOverview_withTrendHours_returnsSoilMoistureTrend`

### ctu.project.DuriCare.device.iotlab.IotLabClientTest

- **PASSED** — `cachesTokenAndRenewsSixtySecondsBeforeExpiry`
- **PASSED** — `configurationRejectsCredentialBearingUrlsAndMissingCredentialsSafely`
- **PASSED** — `postBodyQueryHeadersResponseAndCountMatchVerifiedContract`
- **PASSED** — `rejectsMalformedJsonAndMissingCountWithoutExposingBody`
- **PASSED** — `requestTimeoutIsControlled`
- **PASSED** — `secondUnauthorizedFailsWithoutThirdAttempt`
- **PASSED** — `simultaneousRequestsAuthenticateOnlyOnce`
- **PASSED** — `stationResponseUsesSuppliedSampleAndGetMethod`
- **PASSED** — `stationUnknownStructureIsReportedAsUnverified`
- **PASSED** — `unauthorizedInvalidatesTokenAuthenticatesAndRetriesOnce`
- **PASSED** — `unexpectedHttpStatusDoesNotRetryOrExposeResponse`

### ctu.project.DuriCare.device.iotlab.IotLabDatabaseIntegrationTest

- **PASSED** — `actualDdlUpdateCreatesNullableColumnsUniqueConstraintAndAcceptsLegacyNullRows`
- **PASSED** — `allBusinessQueriesAndAiSensorToolExcludeIoTDataButRetainMqttRows`
- **PASSED** — `concurrentDuplicateInsertsUseDatabaseProtectionWithoutPoisoningTransactions`
- **PASSED** — `durableBackfillCursorSurvivesReloadAndCompletesOlderObservationsAtPageLimit`
- **PASSED** — `realPersistenceIsIdempotentPreservesSourceTimeAndOrdering`
- **PASSED** — `runningBackendAdminSyncTwiceStatusValidationAndAuthorizationGiveSanitizedEvidence`

### ctu.project.DuriCare.device.iotlab.IotLabIngestServiceTest

- **PASSED** — `countsUnitNonNumericMalformedTimestampMissingIdUnmappedAndDuplicates`
- **PASSED** — `duplicateConstraintRaceDoesNotPoisonNextInsert`
- **PASSED** — `firstRunInsertsSecondIdenticalRunInsertsZeroAndSortsTiesDeterministically`
- **PASSED** — `nullExpectedUnitAcceptsNumericAndWarnsOnlyOncePerMapping`
- **PASSED** — `otherPersistenceFailureIsCountedAndSubsequentRowsContinue`

### ctu.project.DuriCare.device.iotlab.IotLabLiveTest

- **SKIPPED** — `authenticatesAndFetchesOneReadOnlySmallPage`

### ctu.project.DuriCare.device.iotlab.IotLabMappingServiceTest

- **PASSED** — `deleteChecksZoneAccessBeforeRemovingMapping`
- **PASSED** — `ownerDeniedAtServiceBoundaryBeforeRepositoryAccess`
- **PASSED** — `rejectsDuplicateStreamAndInvalidZoneSensor`
- **PASSED** — `updateRevalidatesReferencesAndResetsPendingWindowWhenUnitChanges`
- **PASSED** — `validationGroupsByStationAndReportsMatchMismatchAndMissingWithoutWrites`
- **PASSED** — `validationReportsStationMissingAndSanitizesNetworkFailures`

### ctu.project.DuriCare.device.iotlab.IotLabPollerTest

- **PASSED** — `differentMappingCheckpointsUseTheirOwnSafeWindows`
- **PASSED** — `disabledDoesNotScheduleOrAuthenticate`
- **PASSED** — `firstRunUsesThreeDaysAndEmptySuccessDoesNotInventMeasurementCheckpoint`
- **PASSED** — `invalidManualBoundsAreRejectedAndSecretsDoNotEscapeBoundary`
- **PASSED** — `manualAndScheduledSyncShareSingleFlight`
- **PASSED** — `maximumPagesPreservesOldestPendingRangeAndResumesAfterRestart`
- **PASSED** — `oneWindowNetworkFailureDoesNotStopIndependentWindow`
- **PASSED** — `outOfWindowResponseCannotAdvanceCheckpoint`
- **PASSED** — `overlapUsesIndependentCheckpointAndManualBackfillUsesExplicitDays`
- **PASSED** — `pageBudgetRotatesGroupsAndNeverShrinksAnUnattemptedWindow`
- **PASSED** — `pageNetworkFailureRetainsWindowAndMeasurementCheckpoint`
- **PASSED** — `paginationHasFixedRunStartAccurateCountsAndDeduplicatesAcrossPages`
- **PASSED** — `persistenceFailureDoesNotAdvanceCheckpointOrStopOtherMapping`
- **PASSED** — `repeatedPagesCannotAdvanceCheckpointAndAreDeduplicated`
- **PASSED** — `unexpectedEmptyPageAndChangingCountAreIncomplete`

### ctu.project.DuriCare.device.iotlab.IotLabSaveOnlyTest

- **PASSED** — `directIotLabReadingCannotReachThresholdsAlertsNotificationsOrZoneLocks`
- **PASSED** — `enabledAlertFlagWarnsButCannotEnableAnAlertDependency`
- **PASSED** — `iotLabWriterOnlyPersistsAndPublishesNoDomainEvents`
- **PASSED** — `mqttRetainsThreeReadingsNullSourceAndHardAlertCalls`
- **PASSED** — `schemaGuardFailsClosedWhenActualUniqueConstraintIsAbsent`
- **PASSED** — `schemaGuardQualifiesDefaultPublicSchemaWithoutRelyingOnSessionSearchPath`

### ctu.project.DuriCare.device.iotlab.IotLabSecurityTest

- **PASSED** — `adminAuthorizedForEveryEndpoint`
- **PASSED** — `anonymousUnauthorizedForEveryEndpoint`
- **PASSED** — `invalidMappingAndManualDaysRejected`
- **PASSED** — `ownerForbiddenForEveryEndpointBeforeServiceCalls`
- **PASSED** — `statusDoesNotExposeConfigurationCredentialsOrTokens`

### ctu.project.DuriCare.device.iotlab.ObservationResultParserTest

- **PASSED** — `classifiesNonNumericDirection`
- **PASSED** — `normalizesCaseAndWhitespaceWithoutConvertingPhysicalUnits`
- **PASSED** — `parsesEveryObservedNumericFormat(String, double, String)[1]`
- **PASSED** — `parsesEveryObservedNumericFormat(String, double, String)[2]`
- **PASSED** — `parsesEveryObservedNumericFormat(String, double, String)[3]`
- **PASSED** — `parsesEveryObservedNumericFormat(String, double, String)[4]`
- **PASSED** — `parsesEveryObservedNumericFormat(String, double, String)[5]`
- **PASSED** — `parsesEveryObservedNumericFormat(String, double, String)[6]`
- **PASSED** — `parsesEveryObservedNumericFormat(String, double, String)[7]`
- **PASSED** — `preservesAllObservedTimestampFractions(String)[1]`
- **PASSED** — `preservesAllObservedTimestampFractions(String)[2]`
- **PASSED** — `preservesAllObservedTimestampFractions(String)[3]`
- **PASSED** — `rejectsMalformedTimestamps(String)[1]`
- **PASSED** — `rejectsMalformedTimestamps(String)[2]`
- **PASSED** — `rejectsMalformedTimestamps(String)[3]`
- **PASSED** — `rejectsMalformedTimestamps(String)[4]`
- **PASSED** — `rejectsMalformedValues(String)[1]`
- **PASSED** — `rejectsMalformedValues(String)[10]`
- **PASSED** — `rejectsMalformedValues(String)[11]`
- **PASSED** — `rejectsMalformedValues(String)[2]`
- **PASSED** — `rejectsMalformedValues(String)[3]`
- **PASSED** — `rejectsMalformedValues(String)[4]`
- **PASSED** — `rejectsMalformedValues(String)[5]`
- **PASSED** — `rejectsMalformedValues(String)[6]`
- **PASSED** — `rejectsMalformedValues(String)[7]`
- **PASSED** — `rejectsMalformedValues(String)[8]`
- **PASSED** — `rejectsMalformedValues(String)[9]`

### ctu.project.DuriCare.device.service.OverviewServiceTest

- **PASSED** — `emptyDatabase_returnsEmptyOverview`
- **PASSED** — `expiredInsightIsNotPresentedAsCurrentEvenIfResolved`
- **PASSED** — `getOverview_aggregatesDataCorrectly`
- **PASSED** — `getOverview_withTrendHours_returnsGroupedSoilMoistureTrend`
- **PASSED** — `metricStatus_missingReading_returnsNoSignalWithNullValue`
- **PASSED** — `metricStatus_outsidePlausibleRange_returnsSensorError`
- **PASSED** — `metricStatus_staleReading_returnsNoSignal`

### ctu.project.DuriCare.device.service.WeatherServiceTest

- **PASSED** — `getForFarm_apiFailsAfterCacheExpired_returnsLastCachedValueAndNeverThrows`
- **PASSED** — `getForFarm_apiFailsWithNoPriorCache_returnsNullAndNeverThrows`
- **PASSED** — `getForFarm_nullFarmOrMissingCoordinates_returnsNullWithoutCallingApi`
- **PASSED** — `getForFarm_successfulApiCall_parsesAllFieldsAndCachesFor10Minutes`
