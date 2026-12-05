# Immutable source trace

Selected backend `d280db6445c2a87a91010b76608ebb98bdaeb9d8`;frontend `7b2c36972caa5ba4b451801ed6cf22ccab43d442`;approved docs `8a3115ee23976b13f48b54662ed18940917a8d4f`.
Connected GitHub main discovery followed by exact-SHA object fetch into task-owned bare repositories and selected archives.
No checkout pull/rebase/merge,Git index mutation or worktree created. Current old workspace HEAD da68102ba0290d086cafab257137f08c4d66cf9f
is explicitly NOT the chosen main. All paths below are Git blob paths at the selected backend revision.

| Source | Exact anchor lines (1-based) |
| --- | --- |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/mqtt/client/MqttMessageListener.java` | 20, 30, 37 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/dto/SensorRequest.java` | 6, 10, 11 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/mqtt/service/MqttRoutingValidator.java` | 18, 27, 41, 51 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/service/SensorIngestService.java` | 52, 53, 57, 65, 66 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/mqtt/service/MqttIdentityAdapter.java` | 29, 33 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/source/repository/SourceAssignmentRepository.java` | 17, 18 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/source/service/ZoneSourceRoutingCoordinator.java` | 92, 164, 193 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/source/service/SourceRoutingService.java` | 109, 162, 185, 217, 221 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/source/service/SourceDiscoveryService.java` | 67, 147, 174 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/source/service/ZoneSourceReader.java` | 128, 214, 230, 290 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/source/service/ZoneSourceCodec.java` | 41, 42, 45, 51, 77 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/source/service/IdempotentReadingWriter.java` | 42 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/source/repository/SourceSchemaCheck.java` | 39, 134, 135 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/iotlab/service/IotLabMappingService.java` | 69, 73, 97, 103, 106 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/iotlab/service/IotLabIngestService.java` | 62, 89, 90, 110, 124 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/iotlab/service/IotLabReadingWriter.java` | 22, 26, 30 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/service/SoilProfileService.java` | 39 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/service/SoilProfileProjection.java` | 1, 7, 8, 9, 10 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/service/SensorReadingQueryService.java` | 42, 73 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/controller/SensorReadingController.java` | 11, 12, 25, 33, 40 |
| `DuriCare/src/main/java/ctu/project/duricare/telemetry/policy/ThresholdPolicy.java` | 131, 132 |
| `DuriCare/src/main/java/ctu/project/duricare/alerting/service/HardAlertRuleEngine.java` | 43, 72 |
| `DuriCare/src/main/java/ctu/project/duricare/assistant/tool/SoilProfileTool.java` | 21, 22, 23, 26, 27 |
| `DuriCare/src/main/resources/db/iot-004-expand.sql` | 8, 9, 13, 37, 40, 44, 45 |
| `DuriCare/src/main/resources/db/zone-source-expand.sql` | 22, 23, 24, 28, 39, 40, 45 |
| `DuriCare/src/main/resources/application.yml` | 202, 223, 293, 294 |
| `DuriCare/pom.xml` | 7, 30, 68, 94, 98, 127, 132 |

Inspect via https://github.com/itzkoi-ctu/duricare-backend/blob/d280db6445c2a87a91010b76608ebb98bdaeb9d8/<path>#L<line> or inputs/backend/<path>.
Full selected-file hashes/byte sizes and archive SHA are in ENTRY.json, independently rebound at final verification.

## Observations, separate from proposal

- Three DTO metrics only;listener private mapper;sequential per-metric ingester;optional identity adapter then legacy save.
- Legacy MQTT source is null,not automatically MQTT;identity writer source null still carries stream/assignment metadata.
- SourceSchemaCheck/reading trigger already reject stale assignment,including post-stream-lock check;do not claim an existing
  unproven stale-writer bug. New design reuses/reinforces those barriers with canonical unit/basis checks.
- Runtime/topic eligibility lists only three old metrics. Registry enum already includes five chemistry types.
- Coordinator already uses Sensor NO KEY UPDATE and fresh admission reads;preserve it across new and legacy paths.
- IoTLab creates missing Sensor in mapping flow;legacy row writer has no observed_unit;bound acquisition carries unit.
- Soil Profile already computes seven-day mean/min/max/count;no request to remove these statistics.
- ThresholdPolicy defines pH plausibility and no chemistry agronomic target;HardAlert still has technical fault handling.
- application.yml ddl-auto=validate,not historic update;metadata/scoped defaults false. New code root is lower-case duricare.
- Architecture docs JAVA-CONVENTIONS,MODULE-BOUNDARIES,ARCHITECTURE-EXCEPTIONS were loaded at selected SHA.
  Main includes PR63 path-check correction after refactor;do not copy tests or new code under historical package root.

## Parser version evidence

Boot4.1.0 dependency BOM pins Jackson3.1.4;local exact jackson-databind3.1.4 javap static initializer shows
FAIL_ON_UNKNOWN_PROPERTIES with false constructor default. The selected listener instantiates private ObjectMapper.
Static conclusion only: new unknown fields ignored by that pinned parser. No Java parser/app/image test run in C0.
Numeric coercion behavior for legacy values is inherited,not redefined by guessed library behavior.

## Frontend static binding

At selected FE: src/types/sensor.ts lines1–64 already includes five chemistry enums and old reading DTO;
src/types/zoneSource.ts REGISTER_STREAM/ASSIGN shapes have no dataBasis;
src/api/zoneSource.ts lines26–85 use existing v2 source APIs;
src/utils/zoneSourceValidation.ts and zoneSourceOperationStorage.ts own current form/recovery validation/state.
Soil chemistry/source UI exists;adding a backend enum alone does not provide Sensor provisioning or simulation labels.
These are static references,not a visual audit or a claim of currently deployed FE revision.

## Approved shared inputs loaded

PROJECT_OVERVIEW.md,CURRENT_STATUS.md,IOT_INGESTION.md,DATABASE.md,API_CONTRACT.md,BACKEND_GUIDE.md,
WORKFLOW.md,GITHUB_WORKFLOW.md,GITHUB_MCP.md,thesis/FEATURE_LOG.md,thesis/evidence/README.md.
Read immutable copies from supplied root at `8a3115ee23976b13f48b54662ed18940917a8d4f`;eleven Git blob IDs/SHA256 in ENTRY.json.
Docs main86a2a867a2631f85c43d87de7caaaa4d27835b55 is observed only and never substituted.
Final FE main advanced to6d9e1616ff238fefada654d7107bcc2c9e37a2a6. Inspected PR35 merge delta:
index.html favicon links and five public icon assets/removal only;no source API/telemetry change.
Retain investigated FE SHA above;no pull/rebase/merge or inferred UI acceptance.
Historical package/root,main roles/model preference,ddl-auto,original SAVE-ONLY differ from newer source.
Current Phase1B-lite/S1 reads include IoTLab;archived reports are historical and not rerun.

## External references, 2026-12-05

PostgreSQL17 [locking](https://www.postgresql.org/docs/17/explicit-locking.html):
transaction-scoped advisory serialization and conflicting row locks inform the proposal;not a tested concurrency result.
Supabase [RLS](https://supabase.com/docs/guides/database/postgres/row-level-security) and
[changelog](https://supabase.com/changelog.md) consulted for role/pooling boundaries;this proposal uses application JWT
authorization and existing DB grants,not Supabase Auth or a new public Data API. No CLI/SDK/branching API is invoked;
current CLI/SDK breaking notices do not justify modifying this repository's explicit migration workflow.
Wokwi/ADC references and simulation limitations are in FE-FIRMWARE-BINDING.md.
