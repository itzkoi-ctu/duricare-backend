# MQTT-SOIL-001 — Backend implementation review

Status: **BACKEND IMPLEMENTED — READY FOR HUMAN REVIEW; ACCEPTANCE/ROLLOUT GATES REMAIN**.
This is an uncommitted working-tree candidate, not phase closure, release approval or production readiness.
Recorded 2026-12-05T15:17:11.121686+00:00.

## Authority and immutable sources

- Worktree: `C:/Users/default.LAPTOP-9T9UMS3I/.codex/worktrees/mqtt-soil-001/duricare-backend`.
- Branch `codex/mqtt-soil-001`; base/HEAD `d280db6445c2a87a91010b76608ebb98bdaeb9d8`.
- HUMAN-approved C0 fourteen-file packet: `46c0cdbd3aed7454e21815ca92877d0f15aa21159c12df4cf973a6c137116751`.
  Original normative packet and C0 artifacts are unchanged. Copies under c0-v1 retain historical PROPOSED/NOT RUN
  text; separate HUMAN approval successor records establish implementation authority.
- Auth interpretation separately approved: `130e6cd4aa75801adf0d52e2ff419faf8b553af11892e6858cb5a4b2a4992f78`.
  Preserve current ADMIN enabled/global-scope row checks and existing OWNER epoch; no new auth field/claim/migration.
- Approved DOCS_ROOT: `E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123`;
  DOCS_REVISION `8a3115ee23976b13f48b54662ed18940917a8d4f`. Eleven required immutable blobs were loaded/verified,
  including thesis/FEATURE_LOG.md and thesis/evidence/README.md; repository instructions read unchanged.
- Final backend remote read returned the same main SHA d280db6 (no fetch/rebase/merge). GitHub MCP final discovery
  hit a transport failure; read-only git ls-remote succeeded. No newer docs/FE main is treated as approval.

## Actual implementation

A — Bounded strict UTF-8/JSON decoder (16KiB, duplicate/trailing/depth/token/Unicode controls), old-field
conversion preserved, optional soil_ph/ec/n/p/k independent validation and exact canonical units. Missing/null is
not zero. No numeric-string coercion, unit conversion, clipping, device-time claim or exactly-once claim.

B — ADMIN PUT `/api/v2/admin/zones/{zoneCode}/sensors/{sensorType}`, exact body unit/reason;
201 create / 200 reuse same natural key, canonical unit protection, no DELETE or auto Zone/reading/mapping.
Provisioning and actual IoTLab mapping creator share transaction-scoped natural-key serialization.
Current ADMIN row is checked under lock; existing auth/session/OWNER epoch remains unchanged.

C — Chemistry support in existing registry/discovery/routing/source-status/ZS-1 commands, immutable stream basis,
same-topic/Sensor exclusion across new and legacy assignment paths, fresh reads after locks and stale-writer refusal.
IoTLab remains a separate adapter: a regression found during broad validation was fixed by checking MQTT eligibility
before invoking new MQTT-only admission. Initial IoTLab SOIL_N binding now passes all original latency variants.

D — Explicit additive SQL `src/main/resources/db/mqtt-soil-expand.sql`: only source_stream/sensor_reading data_basis
columns plus constraints/three guards. Existing rows remain UNSPECIFIED. No new role/grant, dependency or framework.
Reading basis is frozen at insert; stream basis and Sensor units are immutable. Unknown/mixed historical units
block new MQTT admission; legacy/unbound IoTLab writes cannot pollute an OPEN chemistry MQTT channel even with
new flag OFF. Canonical bound IoTLab behavior is preserved; its exhaustive coexistence/race protocols remain partial.

E — Additive basis/lineage metadata in latest/history, Soil Profile, overview, source evidence and technical alert
evidence. Existing source-inclusive count/min/max/mean and ordering remain. Stats show all counted dataBases,
containsSynthetic and stored-unit agreement. VERIFIED_UNIFORM means observed unit matches stored Sensor unit,
not canonical conversion, physical accuracy or agronomic correctness. UNKNOWN/UNSPECIFIED is not called real.
No new chemistry agronomic target, nutrient advice, source priority or model/tool dispatch.

G — New `MQTT_SOIL_ENABLED=false` / mqtt.soil.enabled, explicit catalog checks before MQTT connection when ON,
OFF compatibility before/after expansion, task-owned runbook and review artifacts. Existing ddl-auto=validate and
sql.init.mode=never remain. dataBasis is transient in JPA, so it cannot silently create these columns.

F — **Handoff only**: unchanged approved FE/firmware binding and six-pot Wokwi diagram supplied. No FE or firmware
application edits, visual approval, simulator compile/serial test or broker run are claimed.

## Fresh named tests and limits

- New MQTT-SOIL tests: **78 PASS / 0 FAIL / 0 ERROR / 0 SKIP**; 27 are actual PostgreSQL tests.
- Last directly affected suite on final narrow fixes: **168 PASS / 0 FAIL / 0 ERROR / 0 SKIP**.
- Broad plus configured supplemental cohorts, replacing each prior class result by its fresh complete rerun:
  **3031 PASS / 10 FAIL / 0 ERROR / 20 SKIP**. This is not a sum of overlapping runs and not a green broad suite.
- **All 10 remaining FAIL also reproduce on fresh exact-baseline controls**. They are retained, not fixed outside task.
  Nine are governed/origin consumer scope-guard expectation failures; one is an unchanged configuration-default check.
- MS01–MS100 successor: **10 PASS / 75 PARTIAL / 15 NOT RUN**, not 100 accepted protocols. PARTIAL never counts as PASS.
  See ACCEPTANCE-EVIDENCE.json for each gap; JVM test count is a different measurement.

| Fresh cohort | Actual JUnit result |
| --- | --- |
| broad-final | PASS=2360 / FAIL=47 / ERROR=23 / SKIP=20 |
| relevant-final | PASS=708 / FAIL=3 / ERROR=2 / SKIP=0 |
| sample-http-final | PASS=112 / FAIL=0 / ERROR=0 / SKIP=0 |
| sample-writer-final | PASS=96 / FAIL=0 / ERROR=0 / SKIP=0 |
| restricted-final-2 | PASS=48 / FAIL=0 / ERROR=0 / SKIP=0 |
| weather-final | PASS=57 / FAIL=0 / ERROR=0 / SKIP=0 |
| ai-final-2 | PASS=34 / FAIL=0 / ERROR=0 / SKIP=0 |
| public-final | PASS=7 / FAIL=0 / ERROR=0 / SKIP=0 |
| defaults-final | PASS=4 / FAIL=1 / ERROR=0 / SKIP=0 |
| governance-retry | PASS=66 / FAIL=0 / ERROR=0 / SKIP=0 |
| mqtt-final | PASS=168 / FAIL=0 / ERROR=0 / SKIP=0 |

Actual PG evidence includes all eight values/basis, all five zeroes, independent invalid metrics, retained refusal,
per-observation transactions and partial commit/redelivery, two waiting new/new and new/legacy assignments,
actual IoTLab creator vs provisioning, mapping rollback without orphan Sensor, disabled ADMIN, unknown-unit barrier,
stale writer after close, explicit migration refusal/drift/lock-timeout rollback, and exact guard/default checks.
Role-restricted JPA/JDBC flow uses a fixture runtime with NOBYPASSRLS/NOCREATEROLE; bootstrap role is distinct.
MockMvc/JWT and direct PG service protocols are separate layers, not a claim of deployed end-to-end acceptance.

Raw broad first completed at 2360 PASS / 47 FAIL / 23 ERROR / 20 SKIP, including incorrect legacy fixture/role selection,
two stale DTO-shape assertions, sparse MVC missing metadata mocks, one non-test helper selected by wildcard, and the
real IoTLab admission regression above. Supplementary runs use fresh dedicated test DBs/roles and preserve all raw XML.
Other failed/interrupted preparation attempts are retained: minimal Spring wiring, JSON Map/JsonNode assertion,
Jackson namespace inference, test/dev URL collision, and Windows long-path extraction. None is renamed PASS.

Source binding is explicit: IMPLEMENTATION-INPUTS-BROAD.json pins the broad compiled snapshot. Final narrow changes
(stored-unit-contract alignment, metadata test-slice bindings and MQTT eligibility ordering) were recompiled and tested
by relevant-final/mqtt-final as applicable. Full broad was **not** repeated after these narrow corrections. Final
IMPLEMENTATION-INPUTS.json pins the final 862 compiled-input files; package and final focused tests use those bytes.
This limitation is visible rather than claiming one full broad invocation on the final source.

Remaining baseline failures:

- `GovernedConsumerIntegrationTest#pgUnavailableAtBDiscardsGeneratedAnswerAndDoesNotRetryModel`: FAIL; fresh pinned-baseline control also fails.
- `GovernedConsumerIntegrationTest#revokeDuringModelDiscardsWholeAnswerAndAllMessageWritesWithoutRetry`: FAIL; fresh pinned-baseline control also fails.
- `GovernedConsumerIntegrationTest#fallbackIsGatedAndSharesExactlyTheSameRequestEvidence`: FAIL; fresh pinned-baseline control also fails.
- `GovernedConsumerIntegrationTest#actualHttpChatPersistsAdmittedEvidenceAtomicallyAndKeepsRestShapesPrivate`: FAIL; fresh pinned-baseline control also fails.
- `OriginConsumerIntegrationTest#pgUnavailableAtBDiscardsGeneratedAnswerAndDoesNotRetryModel`: FAIL; fresh pinned-baseline control also fails.
- `OriginConsumerIntegrationTest#revokeDuringModelDiscardsWholeAnswerAndAllMessageWritesWithoutRetry`: FAIL; fresh pinned-baseline control also fails.
- `OriginConsumerIntegrationTest#fallbackIsGatedAndSharesExactlyTheSameRequestEvidence`: FAIL; fresh pinned-baseline control also fails.
- `OriginConsumerIntegrationTest#bothClassesTraverseTheSameToolAndPersistDistinctVerifiedGroups`: FAIL; fresh pinned-baseline control also fails.
- `OriginConsumerIntegrationTest#actualHttpChatPersistsAdmittedEvidenceAtomicallyAndKeepsRestShapesPrivate`: FAIL; fresh pinned-baseline control also fails.
- `PublicationBindingConfigTest#defaultYamlKeepsGatesOffDdlSafeAndDocumentsBaselineInitializerRisk`: FAIL; fresh pinned-baseline control also fails.

## Build and artifact evidence

- Offline Windows Maven package PASS; JAR SHA256 `7d7560dfdce7b83a19c3e6fa7ab9a77ab54d9151435dbbaeee5da208cea82b66`.
- Linux amd64 image build PASS using unchanged Dockerfile; image `sha256:429d62555af749e787d56c982215f9ef0938eb761c86f2a963ba19c8ea6e1503`; user `duricare`.
- Hash of `/app/app.jar` in the image equals the Windows artifact. New Windows and Linux packaged-class parser/default-OFF
  probes PASS; Linux helper network=none and all mounts read-only. Exact packaged new SQL equals source bytes.
- Pinned baseline JAR build and extended-payload parser probe PASS: old three fields preserved, new fields ignored.
  This does **not** prove full old-image/schema/receipt rollback, nor a Linux Maven build or full app startup.
- Architecture guard and its twelve self-test fixtures PASS. No architecture exception, dependency, CI/CD or Compose change.

## Exact diff, preservation and stopped resources

Full patch including untracked candidate files: `implementation/candidate.patch`; per-file raw hashes/statuses:
`implementation/CHANGED-FILES.json`; strict apply/reverse/byte reconstruction, tested-input binding and whitespace:
`implementation/IMPLEMENTATION-VERIFICATION.json`; final artifact hashes: `implementation/IMPLEMENTATION-SEAL.json`.
The old top-level candidate.patch and FINAL-SEAL.json remain the original C0 evidence, not implementation artifacts.

Original worktree source/artifacts and its three pre-existing modifications remain unchanged; original backend
**41 staged paths, exact staged diff and raw index** remain unchanged; task index is empty. Two cleanup.txt files
generated by this task's old tests in the initially clean task checkout were archived then restored to baseline.
Three HTTP capture files are kept untouched at sealing and copied to preserved-http-captures; their hashes and
full workspace diff are included. Automatic approval review rejected restoring tracked reading-display evidence,
because it could discard pre-existing work. No indirect restoration was attempted; copy-only preservation is the
safer alternative. HUMAN must review these capture paths separately before any publication.
No unrelated cleanup, reset, stash, stage, commit, push, PR, merge or canonical-doc edit occurred.

Two exact owned local PG17.6 fixtures stopped with data/history/volumes retained; inventory/IDs/stop proof are in
FIXTURE-STOP.json. Artifact helpers exited. No real database migration, provider/broker/LLM/Telegram call, runtime
activation, production configuration change, restart or deployment occurred.

## Remaining gates

1. Independent review of exact implementation diff/seal, including partial backend concurrency/coexistence/auth/recovery
   protocols in ACCEPTANCE-EVIDENCE.json. Existing baseline failures are visible and still require separate triage.
2. FE/firmware implementation and mobile/light/dark, missing-state/recovery and synthetic/unit-label acceptance.
3. Full isolated application/JAR/image startup and specific old-image migration/receipt rollback, plus outstanding MS protocols.
4. Separate HUMAN/operator approval for real schema inventory, migration, runtime flags, broker ACL/device identity,
   Wokwi/live MQTT acceptance and production rollout. Do not enable new flag from this report alone.

Review proposals for shared docs/thesis are in THESIS-DOCS-PROPOSAL.md. Academic conclusions and Git publication
remain HUMAN decisions. **Stop for HUMAN review.**
