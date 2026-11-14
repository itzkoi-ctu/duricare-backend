# WEATHER-001 — implementation report

**WEATHER-001 IMPLEMENTATION READY FOR HUMAN REVIEW**

Backend A–F implemented on isolated branch `be/WEATHER-001-history-persistence`.
This status concerns the local candidate, not release/activation permission.
No stage/commit/push/PR/merge/deployment, real migration/backfill or real provider
call. All four new defaults remain **OFF**. Canonical docs and frontend were not
edited by this task.

## Authority, source and baseline

- HUMAN approved D01–D08 exact C0-v2 `5c9f680599d66c050e4eeda69c7ee92c662710b5d19bc7b743894b322856c0e5`. Approval is recorded separately
  in `HUMAN-APPROVAL.json`; all eighteen normative files and the prior38 C0 files
  retain their original raw hashes. Historical proposal wording is deliberately
  unchanged, not treated as a new unapproved gate.
- Fixed backend base `24ded99ad8418e057db190bee45b931d0bda2ef2`; GitHub MCP main discovery at entry and before
  delivery observed the same backend, docs `69a5db9…222b` and frontend
  `dcc2d94…1198`. No automatic rebase/pull. Latest docs main is not contract
  approval. General shared context revision is `3903e3a3…b995`.
- Loaded baseline policy, workspace/repo/Maven instructions and backend SKILL;
  approved shared project/status/architecture/database/API/backend/IoT/workflow/
  GitHub/thesis context and current source are bound by entry/C0 evidence.
- Read current WeatherService/DTO, WeatherTool, Overview reader/service, Farm,
  authorization, existing HTTP/cache/concurrency tests, tool registry and AI save
  paths before changes. Existing IoT/Knowledge behavior remains on its own gates.

## Completed packages

| Package | Implemented behavior | Validation |
| --- | --- | --- |
| A | Ten JDBC-only tables; additive Farm revision trigger; immutable captures/value revisions/membership/receipts; independent source kinds, exact decimals, source and coordinate identity; deterministic explicit SQL and granular runtime grants | Core + real PG foundation/constraints/idempotency, no new JPA entity |
| B | Explicit enrollment; bounded durable poll/reconcile/backfill jobs, chunks, retries, reservations, leases and monotonic fencing;2 local HTTP threads/4 cluster leases; external I/O outside tx | Concurrent claims/completions, quota/enrollment bounds, stale/A→B→A, partial recovery, real local timeout and 90d/13-chunk completion |
| C | WX-SUM-1 UTC interval totals/coverage/freshness; null/zero distinction, no prorating or expired forecast relabeling; legacy two-calendar-day numbers retained | Core/DST/boundary tests and old weather/overview/cache/pool regressions |
| D | Scoped history/summary/forecast/receipt APIs; ADMIN enrollment/backfill/job/cancel; opaque HMAC cursors; persistent frozen selection IDs/ordinals with bounded24h storage | Actual two-connection late commit, stable forecast hydration, role/farm/actor/filter denial, quotas, idempotency, MockMvc body/CORS checks |
| E | One existing-registry typed weather tool; receipt committed before model input, atomic alert/message receipt-use; explicit unknowns/model basis; existing Gate A/B retained | Fake Gemini429→fake DeepSeek, actual chat/scheduler service orchestration on PG transactions, rollback/refusal, broad governed regressions |
| F | OFF-before-expansion and expanded OFF/ON guard matrix, role/catalog drift rejection, LF/CRLF deterministic install, explicit precheck and compatible baseline JAR/JPA rollback scope | Source-bound focused/broad XML and separate supplemental probes/artifact checks |

Per-package checkpoints: `PACKAGE-A-CHECKPOINT.json`, `PACKAGE-B-CHECKPOINT.json`,
`PACKAGE-CD-CHECKPOINT.json`, `PACKAGE-EF-CHECKPOINT.json`. Maven compiles affected
source before focused tests; actual tracked diffs were inspected at package
boundaries and the complete candidate is reconstructed at delivery. Fourteen baseline SQL resources were snapshotted and returned to exact Git LF bytes after proving pure CRLF equivalence, to make the existing import verifier reproducible (CANONICAL-BASELINE-RESOURCE-BYTES.json). SQL logic/catalog expectations were unchanged. Dependencies,
POM, CI/CD, Compose, deployment images and legacy weather calculation code are
unchanged.

## Actual results

- Final nonoverlapping offline split: **1329 PASS / 0 FAIL /
  0 ERROR / 2 SKIP**. `F-broad-release` covers non-import tests;
  `F-import-release` runs existing import tests separately with their required
  literal disposable database name and NOCREATEROLE runtime. Counts are deduped
  by class/testcase, not summed across repeated attempts.
- New weather Maven tests: **79 PASS**, including
  **45 real PostgreSQL tests**. Earlier focused113PASS and the
  separate archive1PASS overlap the broad suite and are not added to its total. The late scheduler fix is covered by E-receipt-final and the final broad source binding.
- Eight supplemental Java/PG acceptance probes: PASS; reported separately.
  Separate generator/precheck/catalog/artifact checks: PASS. Exact names and
  XML/artifact hashes are in `TEST-RESULTS.json` and linked evidence JSONs.
- Actual90d backfill:13 loopback HTTP requests,2472 upstream hourly epochs,
  2160 distinct precipitation intervals, final-hour covered, checkpoint13 and
  SUCCEEDED, respecting real rolling quota with no refund/reset.
- LF and CRLF approved-source inputs generated identical SQL bytes, installed
  into separate fresh PG17 schemas and produced the same pinned catalog.
  Altered source proposal rejected. Unknown trigger/function/search_path/index/
  RLS/default/ACL drift failed enabled readiness. Runtime cannot DDL or delete
  acquisition/audit/snapshot records; cleanup is expired-only max10.
- Baseline JAR SHA and separate JVM logs are in `ARTIFACT-COMPATIBILITY-FINAL.json`:
  baseline full JPA creates synthetic legacy data; candidate validates before
  expansion; baseline and candidate coordinate writes after expansion advance
  revision; baseline rollback validates; original sensor/reading/zone bytes match.
  This tests the named JPA artifact scope, not a production image/restore.
- `git diff --check`, strict full-patch apply/reverse check, normalized source
  reconstruction and raw-byte archive checks are recorded in `DIFF-CHECKS.json`.
  Final package/JAR binding: `PACKAGE-RESULT.json` and `FINAL-SEAL.json`.

## Retained failed and superseded attempts

All logs remain under `runs/`. A-foundation-01 could not connect through the
restricted socket environment; escalated disposable runs passed. B-worker-01
exposed an overly short ingestion lock timeout; general ingestion uses2s and
snapshot admission retains250ms, verified by rerun. CD-query attempts exposed
synthetic row-lock grants, a fixture token replacement corrupting email, and a
nullable Long unboxing branch; corrected and rerun. CD-api-01 was a test compile
visibility error, fixed without widening production visibility. E-evidence-01
read tool output from the wrong Spring AI message field; corrected assertion.
F-readiness-01 used a Java21 List method against Java17; corrected test code.
F-readiness-02 restubbed an answering Mockito mock with `when`, invoking it with
null; corrected to `doThrow`. F-limits-01 compared temperature with a rain amount;
assertion now filters precipitation. That run also overlapped addition of the
precheck resource: `sourceUnchanged=false`, so it is expressly not final seal
evidence. Final broad/src inputs are unchanged throughout both final runs. The earlier F-broad-final had six FAIL from the Qdrant port guard (dynamic63082 was outside56334/56374); a new owned successor uses56374 and the guard/tests were preserved. E-extra-receipt-reproduction then reproduced missing additional scheduler tool receipt trace; Result now carries trusted invocation receipt IDs, all are linked atomically with preloaded evidence, and incomplete capture prevents save/notification.
F-import-final retained22 errors from the existing CRLF/direct-hash verifier mismatch and missing synthetic browser role; only proven baseline EOL bytes and owned fixture roles were corrected, then the entire import split reran unchanged in logic. First supplemental launch exceeded Windows command length; retained, then
successfully rerun using a JVM argument file. No failed run is labeled PASS.


The existing IoT regression rewrote one tracked synthetic output; its fresh result was saved and that task file restored to baseline after tests (GENERATED-EVIDENCE-PRESERVATION.json). Expert/Governance HTTP tests also created two new untracked outputs; exact bytes were moved into task evidence (MORE-GENERATED-EVIDENCE-PRESERVATION.json). A package checker initially assumed META-INF/spring.factories stayed under BOOT-INF/classes; inspection confirmed the standard Boot root relocation, and all629 compiled class/resource bytes match the unchanged packaged JAR.

## SQL, constraints and configuration

Resources: `weather-history-precheck-readonly.sql`, generated
`weather-history-expansion.sql`, `weather-history-catalog-readonly.sql` and
`weather-history-catalog.json` under `src/main/resources/db/`. Generator:
`tools/weather/generate_schema.py`. No runtime migration runner or JPA entity.

Ten tables: wx_location_version, wx_job, wx_attempt, wx_capture,
wx_value_revision, wx_capture_value, wx_evidence_receipt, wx_worker_slot,
wx_evidence_use, wx_query_snapshot. Uniqueness freezes farm/revision identities,
job keys/attempt events, capture kind, logical value revisions and capture slots.
Composite FKs prevent mixing location/kind/dataset/value membership. Kind/model/
unit/interval/quality/numeric checks retain null provenance honestly. No new Farm
FK restricts or cascades legacy deletion. Revision trigger handles old writers
and A→B→A; old movements are not reconstructed. Runtime has narrow mutable columns
and no audit DELETE/TRUNCATE or schema CREATE/owner inheritance.

New env names/defaults are documented in `.env.example`, application.yml and
the implementation release runbook: WEATHER_HISTORY_ENABLED,
WEATHER_COLLECTOR_ENABLED, WEATHER_BACKFILL_ENABLED, WEATHER_AI_EVIDENCE_ENABLED,
all false. No new key. Dependent flags require history. Preserve Hibernate
validate and SQL-init never. New acquisition remains disabled until separately
approved target/provider enablement; existing WeatherService/Overview may still
use their unchanged legacy configuration.

## Compatibility and consumers

Existing WeatherResponse/WeatherSnapshot fields/types/values and calendar-day
aggregation remain unchanged. Only the legacy tool description clarifies its
calendar meaning. New REST endpoints are additive, OWNER/ADMIN scoped and deny
EXPERT. Existing JWT/session behavior is preserved; weather cursor HMAC is domain
separated using the existing key. CORS adds only the reviewed Idempotency-Key
header, retaining origins and credentials policy. No FE implementation.

Weather evidence adds no irrigation thresholds, automation, source priority or
averaging. Java computes totals; unavailable/partial/stale is not zero or a full
total. No real station/model run identity is invented. Gemini/DeepSeek and alert
delivery in tests are stubs; Knowledge publication/retrieval/activation and Gate
A/B remain governed by existing contracts. New chat/scheduler transaction tests
use explicit repository fixture adapters plus real PG transactions; broad existing
JPA/HTTP/Gate B tests provide separate regression evidence.

## Protection and exact candidate

Task index remains0. Original backend still has41 staged paths and exact staged
binary diff SHA256 `9b6792890c3a7820667852e85a204f30ea69603af2e794abae1bc43b5890f4bb`.
No protected checkout was reset/cleaned/stashed/staged/committed by this task.

Strict whole-workspace equality check is **FAIL**, not hidden: between entry and
comparison, backend gained two `.vite/deps` metadata files; canonical docs gained
the DASHBOARD-MINIMAL-001 evidence directory and a changed thesis/FEATURE_LOG.md.
Origin is unverified and these paths were not written by this task. Exact
before/after hashes: `PROTECTED-EXTERNAL-DELTA.json`; no restoration attempted.
Other accessible snapshots compared equal; two external C: worktrees were not
read, and excluded73dc/ebc8 were not accessed. Candidate/source/approved packet
binding is independent and PASS. Do not claim every unrelated workspace stayed
byte-identical.

Exact file manifest: `CHANGED-FILES.json`. Full candidate includes prior38 C0
documentation files unchanged; `implementation.patch` excludes those old files.
`candidate.patch` contains the complete proposed diff. Raw files are also in
`candidate-raw-files.zip`; reconstruction normalizes only LF/CRLF. No Git staging
was used to build the delivery. Final hashes are pinned externally in
`FINAL-SEAL.json` to avoid report/patch self-hash cycles.

## Remaining gates and not-run scope

- HUMAN independent review/exact diff approval before any Git publication.
- Separate actual DB/schema/PG version, role/pooler/TLS, backups and operator
  migration/deploy/enablement approval. PG17 only verified; minimal Spring and
  full JPA probes are not a real deployment startup.
- Provider eligibility/license/attribution, weighted combined legacy/new quotas,
  capacity/storage/WAL/monitoring under actual five-farm schedule. Local fixture
  correctness is not a production capacity benchmark or weather/agronomic skill.
- No station observation contract, immutable served model revision, farm-local
  timezone configuration or model accuracy claim. Connect/read3s/5s are stage
  timeouts; OS unreachable-host timing/total trickle deadline not established.
- Real provider, MQTT, IoTLab, Telegram, LLM, migrations, backfill, activation,
  deployment, actual-image rollback and backup restoration: **NOT RUN**.
  Generic unisolated DuriCareApplicationTests and real-service LiveTest opt-ins
  excluded; exact two Maven SKIP reasons retained in TEST-RESULTS.json.
- Disable/rollback retains all audit/data and Farm trigger. Only bounded expired
  transient snapshots may be deleted. No zero-data-loss/universal rollback claim.

Recommended later HUMAN commit decomposition: (1) A–C schema/store/worker and
tests; (2) D APIs/cursors/authorization and tests; (3) E consumers/evidence and
tests; (4) F runbooks/review evidence and separately reviewed shared-doc follow-up.
These are proposals, not permission to stage or publish.

Local fixtures are owned synthetic PostgreSQL/Qdrant IDs in PG-FIXTURE.json and
QDRANT-FIXTURE-CURRENT.json. Stop/mount/history evidence is in STOP-EVIDENCE.json; all
volumes retained. Failed schemas/history remain available for inspection.

## Exact changed/new paths

- `DuriCare/.env.example`
- `DuriCare/docs/weather-001/c0-v2/API-ADDENDUM.md`
- `DuriCare/docs/weather-001/c0-v2/CONTRACT-MANIFEST.json`
- `DuriCare/docs/weather-001/c0-v2/DOCS-THESIS-FOLLOWUP.md`
- `DuriCare/docs/weather-001/c0-v2/FIXTURE-MANIFEST.json`
- `DuriCare/docs/weather-001/c0-v2/PROVIDER-SEMANTICS.md`
- `DuriCare/docs/weather-001/c0-v2/REMEDIATION-RESPONSE.md`
- `DuriCare/docs/weather-001/c0-v2/SCHEMA-PROPOSAL.sql`
- `DuriCare/docs/weather-001/c0-v2/SHARED-TASK-RECORD.json`
- `DuriCare/docs/weather-001/c0-v2/SOURCE-INSPECTION.md`
- `DuriCare/docs/weather-001/c0-v2/WEATHER-001-ACCEPTANCE-MATRIX.md`
- `DuriCare/docs/weather-001/c0-v2/WEATHER-001-CONTRACT.md`
- `DuriCare/docs/weather-001/c0-v2/WEATHER-001-IMPLEMENTATION-REPORT.md`
- `DuriCare/docs/weather-001/c0-v2/WEATHER-001-RELEASE-RUNBOOK.md`
- `DuriCare/docs/weather-001/c0-v2/examples.json`
- `DuriCare/docs/weather-001/c0-v2/fixtures/archive-90-day-plan.json`
- `DuriCare/docs/weather-001/c0-v2/fixtures/era5-adjacent.json`
- `DuriCare/docs/weather-001/c0-v2/fixtures/era5-boundary-absent.json`
- `DuriCare/docs/weather-001/c0-v2/fixtures/era5-boundary-null.json`
- `DuriCare/docs/weather-001/c0-v2/fixtures/era5-one-day.json`
- `DuriCare/docs/weather-001/c0-v2/fixtures/era5-synthetic.json`
- `DuriCare/docs/weather-001/c0-v2/fixtures/era5-unused-null.json`
- `DuriCare/docs/weather-001/c0-v2/fixtures/forecast-synthetic.json`
- `DuriCare/docs/weather-001/c0-v2/fixtures/pagination-late-commit.json`
- `DuriCare/docs/weather-001/c0/API-ADDENDUM.md`
- `DuriCare/docs/weather-001/c0/CONTRACT-MANIFEST.json`
- `DuriCare/docs/weather-001/c0/DOCS-THESIS-FOLLOWUP.md`
- `DuriCare/docs/weather-001/c0/FIXTURE-MANIFEST.json`
- `DuriCare/docs/weather-001/c0/PROVIDER-SEMANTICS.md`
- `DuriCare/docs/weather-001/c0/SCHEMA-PROPOSAL.sql`
- `DuriCare/docs/weather-001/c0/SHARED-TASK-RECORD.json`
- `DuriCare/docs/weather-001/c0/SOURCE-INSPECTION.md`
- `DuriCare/docs/weather-001/c0/WEATHER-001-ACCEPTANCE-MATRIX.md`
- `DuriCare/docs/weather-001/c0/WEATHER-001-CONTRACT.md`
- `DuriCare/docs/weather-001/c0/WEATHER-001-IMPLEMENTATION-REPORT.md`
- `DuriCare/docs/weather-001/c0/WEATHER-001-RELEASE-RUNBOOK.md`
- `DuriCare/docs/weather-001/c0/examples.json`
- `DuriCare/docs/weather-001/c0/fixtures/era5-synthetic.json`
- `DuriCare/docs/weather-001/c0/fixtures/forecast-synthetic.json`
- `DuriCare/docs/weather-001/implementation/DOCS-THESIS-FOLLOWUP.md`
- `DuriCare/docs/weather-001/implementation/HUMAN-APPROVAL.json`
- `DuriCare/docs/weather-001/implementation/SHARED-TASK-RECORD.json`
- `DuriCare/docs/weather-001/implementation/WEATHER-001-ACCEPTANCE-MATRIX.md`
- `DuriCare/docs/weather-001/implementation/WEATHER-001-IMPLEMENTATION-REPORT.md`
- `DuriCare/docs/weather-001/implementation/WEATHER-001-RELEASE-RUNBOOK.md`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/config/DuriCareToolRegistry.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/conversation/AgentConversationService.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/conversation/ToolInvocationRecorder.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/scheduler/AgenticAlertScheduler.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/service/AgentChatService.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/service/AssessmentEvidenceService.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/tool/WeatherEvidenceTool.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/agent/tool/WeatherTool.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/auth/JwtService.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/auth/SecurityConfig.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/IWeatherHistoryService.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherAcquisitionRepository.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherAdapter.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherAdminController.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherAggregator.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherCatalog.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherConfiguration.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherController.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherCursor.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherDatabase.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherEvidenceInstructions.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherFailure.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherHistoryService.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherHttpAdvice.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherHttpClient.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherJobRepository.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherJson.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherPlanner.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherQueryRepository.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherQuerySnapshots.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherRequests.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherSettings.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherTypes.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/device/weather/WeatherWorker.java`
- `DuriCare/src/main/resources/application.yml`
- `DuriCare/src/main/resources/db/weather-history-catalog-readonly.sql`
- `DuriCare/src/main/resources/db/weather-history-catalog.json`
- `DuriCare/src/main/resources/db/weather-history-expansion.sql`
- `DuriCare/src/main/resources/db/weather-history-precheck-readonly.sql`
- `DuriCare/src/test/java/ctu/project/DuriCare/device/weather/WeatherApiTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/device/weather/WeatherArchiveIntegrationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/device/weather/WeatherConsumerIntegrationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/device/weather/WeatherCoreTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/device/weather/WeatherEvidenceIntegrationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/device/weather/WeatherEvidenceTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/device/weather/WeatherFoundationIntegrationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/device/weather/WeatherHttpPoolIntegrationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/device/weather/WeatherHttpTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/device/weather/WeatherLimitsIntegrationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/device/weather/WeatherQueryIntegrationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/device/weather/WeatherReadinessIntegrationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/device/weather/WeatherSchedulerIntegrationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/device/weather/WeatherStartupTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/device/weather/WeatherTestDatabase.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/device/weather/WeatherWorkerIntegrationTest.java`
- `DuriCare/tools/weather/acceptance-probes/README.md`
- `DuriCare/tools/weather/acceptance-probes/WeatherAdditionalProbe.java`
- `DuriCare/tools/weather/acceptance-probes/WeatherArtifactProbe.java`
- `DuriCare/tools/weather/acceptance-probes/WeatherFailureProbe.java`
- `DuriCare/tools/weather/generate_schema.py`
- `DuriCare/verification/expert-phase1a/cleanup.txt`
- `DuriCare/verification/knowledge-phase1b1/cleanup.txt`
