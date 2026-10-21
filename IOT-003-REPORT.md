# IOT-003 — Multi-Source & Multi-Zone Routing Safety

Status: **IOT-003 READY FOR HUMAN REVIEW**

Owner: CODEX_BE. Verification date: 2026-10-21 (Asia/Bangkok). All changes are uncommitted and unstaged.

## Authority, revisions and scope

The HUMAN Architecture Decision Update supersedes the original attachment's simulation-specific direction. IoTLab and MQTT remain normal operational sensor sources in the existing processing pipeline. No simulation mode, source exclusion, source priority, special alert/AI/Telegram route or frontend behavior was introduced. Rice-field observations can exercise software integration; these tests do not establish agronomic validity for a durian orchard.

| Input | Exact revision / location |
|---|---|
| Backend baseline and task HEAD | `itzkoi-ctu/duricare-backend` — `85a8cd723fc23b1436ec93685bcedea153ac0560` |
| Approved documentation | `itzkoi-ctu/duricare-docs` — `13c4397d942dd0fef0cc9df30952c23acb450432` |
| Supplied DOCS_ROOT | `E:/CTU/LuanVan/docs/ai` |
| Frontend comparison baseline | `effc58d97ade83b1979ec0d168adf2a5996a95ee` |
| Task branch | `be/IOT-003-multisource-routing` |
| Task worktree | `E:/CTU/LuanVan/duricare-worktrees/iot-003-multisource-routing` |

The original IOT-003 prompt authorized one worktree; path and branch were absent before provisioning from the exact backend baseline. Backend `AGENTS.md`, `DuriCare/AGENTS.md` and `DuriCare/SKILL.md` were read and preserved. The task's isolated-only verification requirement governs over older live-acceptance skill guidance.

The documentation commit was unavailable in the original local object database. The approved packet was read through the authorized read-only GitHub connector; returned resource URIs identify this exact commit. Reused verified immutable documents: PROJECT_OVERVIEW, CURRENT_STATUS, IOT_INGESTION, API_CONTRACT, WORKFLOW, BACKEND_GUIDE, GITHUB_WORKFLOW, GITHUB_MCP, TASKS, DECISIONS, ARCHITECTURE, DATABASE, API_SCHEMAS, SECURITY, thesis/FEATURE_LOG and thesis/evidence/README. No local dirty document substituted for the packet; no fetch or shared-document edit occurred.

## Implemented behavior and contract

Previously `MqttMessageListener` logged the complete JSON payload and passed its zone directly to ingestion, regardless of the MQTT topic. It now parses the existing DTO, validates routing and only then invokes the unchanged ingestion service. Rejection reasons are fixed bounded strings, without raw topic, JSON, exception message or stack trace. Connection/service failures also use redacted messages.

`MqttRoutingValidator` binds the same `mqtt.topic-filter` property as `MqttConfig`, including its existing `durian/+/sensors` fallback. It uses the existing Paho dependency; no new dependency was added. Supported filters have exactly three levels: `literal-namespace/zone-or-+/literal-message-kind`. Exact-zone filters and custom literal namespace/suffix values are supported. Leading/trailing levels, extra levels, `#`, wildcards outside the zone position and other ambiguous forms fail with `MQTT_ROUTING_CONTRACT_UNSUPPORTED`; configuration is never rewritten. Validator construction precedes the dependent MQTT connection bean.

Topics must match the configured filter and have three nonblank literal levels. Payload zone must be a nonblank single literal level. Slash, wildcards, control characters and malformed surrogate characters are rejected; MQTT wire validity is checked with Paho. Topic zone and payload zone must be exactly equal, without trimming or case folding. Valid Unicode identifiers remain accepted. No new application-specific zone-name regex was invented.

| Input / behavior | Result |
|---|---|
| Existing `durian/ZONE-MQTT-01/sensors` + matching firmware JSON | Existing temperature/humidity/soil-moisture ingestion and hard-alert calls |
| Topic A with payload zone B | Rejected before any repository or alert interaction |
| Malformed/outside-filter topic; missing/blank/invalid zone | Rejected, fixed sanitized reason |
| Malformed JSON / null message | Rejected, fixed sanitized reason |
| Unknown registered destination / missing sensor | Existing service behavior: no automatic provisioning |
| Valid reading timestamp | Existing server receive time; firmware uptime/timestamp remains unused |
| MQTT provenance | Existing null `source` and `externalId`, including historical rows |
| REST endpoints / mapping DTOs / schema | No contract change; no frontend change required by this diff |

Source `.env.example` uses the supported default filter. Actual deployed `MQTT_TOPIC_FILTER` and broker ACLs were not inspected or exercised. A deployment using another legitimate topic grammar needs a human contract decision before application of this change; do not replace its filter silently. Routing validation does not authenticate a device: a publisher authorized for another zone's topic can still spoof both topic and payload. Broker authentication and per-device publish ACLs remain required.

## Source-grounded expansion assessment

References below are repository paths relative to `DuriCare/src/main/java/ctu/project/DuriCare/` at the backend baseline; their production implementations are unchanged except the two MQTT files listed below.

| Routing / processing boundary | Finding and evidence |
|---|---|
| Provider → station/stream | `device/iotlab/IotLabClient`, `IotLabProperties`: one configured provider/authentication context. A second station on this provider is supported; independently authenticated providers are not modeled. |
| Station/stream → configured zone/type | `IotLabStreamMapping`, `IotLabMappingService`: station ID, unique stream ID, expected sensor ID and destination zone/type. Explicit metadata validation checks station/stream/sensor relationships. Observation ingestion checks returned stream ID; it does not prove each row's station/device origin. Trusted ADMIN configuration and provider metadata remain boundaries. |
| Zone/type → sensor → reading | `IotLabIngestService`, `IotLabReadingWriter`, `device/service/SensorIngestService`: resolve an existing sensor by zone code/type. No implicit destination provisioning. Logical lookup is zone/type, not source/device; `Sensor` itself has a generated ID and no entity-level unique zone/type constraint. Multiple physical sources can share one logical sensor. |
| Duplicate identity | `SensorReading`: existing unique `(source, external_id)`; IoTLab uses source `IOTLAB`. Global external-ID reuse across streams/providers can suppress a distinct observation; it cannot move the existing row. MQTT has no stable observation ID and retains existing duplicate-delivery behavior. |
| Polling/progress | `IotLabPoller`, `IotLabMappingProgress`: per-mapping durable window/checkpoint/failure state. Tests show independent stations, recoverable failure containment and fair rotation under a one-page budget. This is fixture evidence, not an unrestricted fairness or concurrency proof. |
| Disable / reassignment | Disabling a mapping stops future acquisition, not historical query visibility. Reassignment routes new IDs to the new destination; old readings stay attached to their original sensors. Existing cursor-reset behavior is preserved. |
| Latest/history | `device/repository/SensorReadingRepository`: zone/type history includes all sources. API history orders by time then ID; latest queries select greatest time then ID. Farm latest query filters `sensor.zone.farm.id`. Legacy history methods retain their existing ordering. |
| Hourly aggregation | Soil-moisture AVG groups by zone/hour, including all sources; farm-specific variant limits the farm. It is not a per-source average or deduplicated physical-device merge. |
| Hard alerts | `device/alert/HardAlertRuleEngine`: locks and evaluates the sensor's zone; last N readings are selected by sensor ID across sources. Mixed-source samples can jointly satisfy consecutive-reading conditions. Thresholds, recovery and notification policy are preserved. |
| IoTLab direct hard-alert gate | `IotLabAlertService`: requires enabled mapping and `evaluateAlerts`; saved reading must match zone/type and be within the age window, not future. The flag does not filter shared readings out of other queries, analytics or scheduled AI. |
| Analytics | `device/analytics/MoistureTrendService`, `MoistureTrendAnalyzer`: zone-scoped input becomes value/time readings without provenance. Conflicting values at an identical timestamp are discarded by the analyzer; no transport priority exists. |
| AI/evidence | `agent/tool/SensorSnapshot`, sensor tools and `agent/scheduler/AgenticAlertScheduler`: tools enforce user farm access; snapshot exposes values/times without full source identity. Scheduler establishes a system farm context and collects exact-zone evidence. Farm scope alone does not prove every same-farm multi-zone recommendation correct. |
| Notifications | `notification/TelegramNotificationSender`: one configured chat destination. Passing the correct sensor/zone to an alert does not establish per-farm recipient isolation. No notification was sent in testing. |

No cross-zone/cross-farm write defect was demonstrated in the existing IoTLab mapping pipeline. The demonstrated MQTT payload-zone injection path was fixed. Arbitrary bad ADMIN mappings, provider ID collisions, unmodeled device identity and multi-zone recommendation correctness remain explicit architectural limits, not solved claims.

## Focused verification — actual results

Maven ran offline with the locally cached Byte Buddy startup agent to avoid Windows self-attach restrictions. No dependencies or application configuration were changed. The initial sandbox attempt stalled on JVM attach permissions and was stopped; it is not a passing test run. The successful focused run had 147 PASS and four database tests SKIP because no isolated datasource was configured yet. After Docker became available, both selected JPA-only classes ran against a newly created disposable database: nine PASS, no skips.

Final distinct test results combine the successful focused run with the subsequent database run (the four former skips are replaced, not double-counted): **156 PASS / 0 FAIL / 0 ERROR / 0 SKIP**.

| Test class | PASS | Evidence scope |
|---|---:|---|
| MqttRoutingValidatorTest | 35 | Default/custom/exact filters, property binding, Unicode, malformed topic/zone, ambiguous contract |
| MqttMessageListenerTest | 7 | Actual listener/service, mock repositories/alerts; two farms, three metrics, rejection before reads/writes, redacted bounded logs |
| IotLabMultiStationRoutingTest | 8 | Actual poller/ingest/writer/alert router; mocked provider and repository doubles |
| IotLabRoutingRepositoryIntegrationTest | 5 | PostgreSQL routing, replay/history, physical unique constraints, real MQTT persistence, mixed-source queries |
| IotLabIngestServiceTest | 6 | Existing ingestion regression |
| IotLabPollerTest | 26 | Existing scheduling-window/pagination/checkpoint regression using isolated fixtures |
| IotLabMappingServiceTest | 10 | Existing mapping validation/authorization regression |
| IotLabAlertServiceTest | 6 | Existing saved-row/zone/type/age/flag guards |
| IotLabSaveOnlyTest | 6 | Existing query/provenance compatibility regression; class name is historical, no source exclusion added |
| HardAlertRuleEngineTest | 21 | Existing hard rules, recovery, consecutive-reading behavior, mocked notification effects |
| SensorReadingHistoryTest | 6 | Existing API time/record bounds and chronological responses |
| ApiHistoryApiTest | 11 | Real isolated MVC/security; anonymous 401, EXPERT 403, ADMIN both farms, OWNER own farm, safe 400/404 and JSON |
| AgentFarmScopingTest | 5 | Tool refusal across farms, trusted scope propagation/restoration, scheduler farm context with mocked AI/notifications |
| HistoryRepositoryIntegrationTest | 4 | PostgreSQL API SQL caps, ordering, owned/foreign conversation behavior |

New multi-station tests use stations 1001/2002 and streams 1101/1102/2201/2202, in distinct zones/farms. They cover correct four-stream routing/alert context; replay idempotency; one failed stream without corrupting sibling progress; disabling one mapping; rotating a one-page budget; global-ID collision containment; reassignment preserving old destinations; explicit station metadata checks; conflicting destination rejection.

New PostgreSQL tests use two synthetic farms/zones and a separate generated schema. They confirm four persisted mapping destinations/checkpoints and replay, disabling without historical changes, SQLSTATE 23505 for conflicting stream destinations and global external IDs, valid two-zone MQTT writes and mismatch rejection, null provenance, latest timestamp ties by ID, per-sensor recent order and source-inclusive hourly AVG limited to one farm. Provider failure/progress rotation are tested with repository doubles, not crash-recovery SQL. The JPA harness calls the writer inside fixture transactions without its Spring REQUIRES_NEW proxy; it does not re-prove concurrent insert-race isolation or production migrations.

Database: local `postgres:17` cached image (server 17.11), newly created container `duricare-iot003-test`, ID `2a0cee6c313dcacabc34644fd5ffb3917abca539c8fc29c410f8696575e262d9`, database `duricare_iot003_test`, user `iot003`, loopback port 61642. The existing `TestDatabaseGuard` checked the explicit test datasource before connections. No `.env` was copied. Each fixture transaction rolled back; after both classes, the count of `test_%` schemas was zero. Only this task's container was stopped; it remains stopped for review. No existing container/volume was changed or removed.

Reproduction: from `DuriCare/`, run `mvn -o -DargLine=-javaagent:<cached-byte-buddy-agent.jar> -Dtest=<selected classes from the table> test`. Database classes require explicit `IOTLAB_TEST_DB_URL`, `IOTLAB_TEST_DB_USERNAME`, `IOTLAB_TEST_DB_PASSWORD` pointing to a separately verified disposable database. Do not use the development/production datasource or start the full application. Exact class/method outcomes and logs are retained locally as described below.

## Changes, preservation and exact diff

| Changed file (repository-relative) | Purpose |
|---|---|
| `DuriCare/src/main/java/ctu/project/DuriCare/device/mqtt/MqttMessageListener.java` | Guard before persistence; remove raw payload/error logging |
| `DuriCare/src/main/java/ctu/project/DuriCare/device/mqtt/MqttRoutingValidator.java` | Local configured-topic/zone validator |
| `DuriCare/src/test/java/ctu/project/DuriCare/device/mqtt/MqttRoutingValidatorTest.java` | Deterministic routing/filter edge cases |
| `DuriCare/src/test/java/ctu/project/DuriCare/device/mqtt/MqttMessageListenerTest.java` | Two-zone ingestion, rejected input and logging |
| `DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/IotLabMultiStationRoutingTest.java` | Multi-station poller/progress/routing fixtures |
| `DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/IotLabRoutingRepositoryIntegrationTest.java` | Disposable PostgreSQL routing/uniqueness/history fixtures |
| `IOT-003-REPORT.md` | Findings, evidence limits and future proposals |

Final candidate diff including untracked files: **7 files, +851 / -11**. Tracked diff alone is one file, +22/-11; all other candidate files are new. `git diff --check`: PASS. Added files also checked for trailing whitespace/conflict markers. Task HEAD remains the approved backend SHA and task index is empty. No stage, commit, push, PR, merge or deployment occurred.

Original checkout preservation was verified before/after by exact HEAD, porcelain status, index SHA-256 and tracked/nonignored-untracked file-manifest SHA-256: docs (26 files; same eight dirty tracked files plus one untracked), backend (909 files; same 41 staged entries on protected feature/expert-role), frontend (537 files; same clean status). All matched. Ignored files, including real environment files, are outside this content-manifest check; their values were not read/copied. Worktree registration is the one authorized repository-metadata addition. No protected checkout file was edited.

**Local-only evidence:** `E:/CTU/LuanVan/duricare-worktrees/iot-003-multisource-routing/DuriCare/target/iot-003/` — `focused-tests-agent.log`, `postgres-tests.log`, `run-01/` (earlier XML including initial DB skips), `test-summary.json`, `testcases.json`, `preservation.json`, `candidate.patch`, `included-files.json`. These ignored local artifacts are not published with the repository. Final JUnit XML also remains under `DuriCare/target/surefire-reports/`. No GitHub evidence URLs or published CI runs are claimed.

## Future contracts and documentation proposal — not implemented

| Follow-up | Human-reviewed design requirements |
|---|---|
| IOT-004 — Source & Device Identity | Stable provider/station/device IDs; multiple stations per provider and devices per farm; multiple authenticated providers only when required; explicit stream/topic-to-zone authorization; broker device authentication/ACL policy; collision-free observation identity scope; prospective immutable provenance; historical nulls remain unknown; deliberate mapping reassignment/checkpoint rules. Any source-selection/merging policy for overlapping sensors and any schema/API migration require separate approval. |
| IOT-005 — Per-Zone Alerts & AI Correctness | Exact farm/zone/sensor context through evidence, tool callbacks, scheduled recommendations and alert recovery; mixed-source consecutive-reading semantics; provenance retained in evidence; same-farm cross-zone adversarial fixtures; recipient scoping and deduplication across hard/agentic/health notifications. Preserve normal production processing semantics. |
| FE-004 — Source Visibility | Only under an approved API: show provider/station/source identity, multiple sources and genuinely unknown provenance accurately while preserving current sensor/status/null-unit behavior. No simulation interface or required warning banner. |

Proposed later shared-document update: record the HUMAN operational-source clarification in DECISIONS/IOT_INGESTION/architecture; describe topic grammar and rejection boundaries without changing REST schemas; add actual fixture-only results to thesis feature/test/evidence records; update IOT-004/IOT-005/FE-004 roadmap wording above after human review. Preserve historical Phase 1A SAVE-ONLY and Phase 1B-lite evidence and chronology. No shared-document/task-status change was made here.

## Limits and stop decision

No production verification, live provider request, MQTT broker connection/publish, Telegram send, LLM invocation, full application startup or frontend build occurred. Full GOV-001 and unrelated suites were not rerun. Source preservation plus focused regressions support compatibility; they do not certify every endpoint or all concurrency/failure cases.

Remaining requirements include deployed topic grammar confirmation, device/topic ACL enforcement, stable multi-provider identity and provenance, duplicate MQTT delivery policy, overlapping sensor selection, station membership trust, same-farm multi-zone AI correctness and notification recipient isolation. These are recorded without changing current authorized processing. No real historical rows were accessed or rewritten; historical preservation assertions use synthetic fixtures.

**IOT-003 READY FOR HUMAN REVIEW** — implementation and isolated verification complete; STOP before Git publication. Human review of the exact diff remains required.
