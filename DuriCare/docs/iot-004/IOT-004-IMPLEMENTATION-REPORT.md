# IOT-004 implementation report

**IOT-004 FINAL REMEDIATION READY FOR HUMAN CODE REVIEW**

**NOT SAFE TO MERGE until migration-first deployment is separately approved and secured.** Code review readiness is not merge/deployment readiness. The source-configured automatic main deployment has no explicit SQL migration stage; no production target or deployment hold was inspected or changed.

The four focused pre-merge findings are corrected. Overall IOT-004 release completeness remains partial: the provider-client, lease/fencing, signed-device, full analysis-provenance and scoped-release gates described below remain unresolved.

Owner: CODEX_BE. Handoff date: 2026-10-26, Asia/Bangkok. Application implementation and broad database verification ran on 2026-10-22; supplemental mixed-source unit verification completed on 2026-10-26. This is an uncommitted candidate for HUMAN review, not a production release. Remaining internal work is listed explicitly alongside external gates.

## Final remediation — nullable projections and migration preflight, 2026-10-26

HUMAN authorized this focused continuation in the existing worktree, against the exact 76-file uncommitted candidate preserved under `DuriCare/target/iot-004/final-review/baseline-files` and `pre-final-candidate.patch`. Backend origin is itzkoi-ctu/duricare-backend; task branch and HEAD remain be/IOT-004-source-device-identity / fa5c1306fdac26c85e63417c265628aec32324e7. Read-only GitHub main inspection again resolved to that same baseline. No reset, rebase, unrelated integration or new worktree occurred. Approved design/report/rollout/matrix and repository instructions were reloaded; the prior approved shared packet remains revision 3903e3a3adc3e5a7dd74583012bdda32c618b995. Existing historical verification artifacts are retained without updating their results.

### Verified defect and contract

The active assignment stores nullable expectedExternalSensorId, while the prior mapping entity required a non-null expectedSensorId and assign() skipped null projection. A stale 100 could therefore survive a new null assignment. Existing binding also treated null as a wildcard, and the mapping guard omitted the expected-ID comparison and skipped configuration checks for disabled mappings. expectedUnit was already projected unconditionally; it did not have the same skip-null defect.

The existing assignment record is a complete configuration replacement and has no omitted-versus-null presence marker: omission and JSON null both represent an absent expectation. Both now clear the mapping value. The legacy **unbound** MappingRequest retains its required positive expectedSensorId rule. No fabricated 0/-1/default or internal sensor.id is substituted. New helper IotLabSourceProjection validates canonical positive signed-bigint strings before conversion; malformed, signed, leading-zero, zero, negative and overflow values produce safe 400 SOURCE_EXPECTED_SENSOR_INVALID before any close/insert. Historical assignment strings are not rewritten or normalized.

### Corrections and before/after matrix

| Case | Final behavior/evidence |
|---|---|
| A: 100 → null | Mapping and active assignment both null; new assignment version; old immutable configuration/reading fields retained. |
| B: 100 → 200 | Both expectations become 200; mapping optimistic version advances exactly once. |
| C: null → 300 | Both become 300 without a fabricated intermediate ID. |
| D/K: null → null or identical configuration | Current assignment ID/version returned; no new assignment; unchanged mapping does not advance its version. A previously stale projection can be repaired without another assignment. |
| E: invalid/out-of-range ID | Safe 400, no partial assignment/history/mapping writes; seven real PostgreSQL cases. |
| F: disabled polling | Remains disabled unless ADMIN explicitly requests reactivatePolling=true. Polling-only reactivation does not append assignment history. |
| G: operational state | Full mapping operational JSON and complete progress/BLOCKED/failure/restart/cadence snapshot preserved; checkpoints/pending windows retained. |
| H: concurrent requests | Actual JPA transactional proxies and stream lock serialize competing version-1 updates: one wins, the other gets SOURCE_ASSIGNMENT_VERSION; one active version-2 assignment and consistent mapping remain. |
| I: history | Previous assignment JSON excluding its one-time closing timestamp is unchanged, and reading original-column checksum remains identical. |
| J: legacy bypass | Bound legacy PUT/DELETE reject with SOURCE_USE_VERSIONED_ASSIGNMENT_API before writes. Binding requires exact null-aware attestation; ingestion rejects mismatched unit/expected-ID projections. |
| Other nullable projection | expectedUnit can be cleared consistently; no stale unit retained. |

Schema correction is explicit: mapping expected_sensor_id becomes nullable in JPA and reviewed expansion SQL; original values remain unchanged by migration. Mapping guard validates zone/type/unit/expected-ID agreement with the active assignment even when disabled; a mapping with no active assignment can still be disabled. Newly inserted IoTLab assignment IDs are validated in SQL as well. Readiness checks column nullability and the normalized exact body of the installed projection guard, so an older function with the same name is rejected. Repeated fixture expansion restores current readiness without rewriting observations/checkpoints. Legacy full uniqueness remains intact; current scoped startup remains prohibited.

### Fresh verification and limits

The broad offline run `final-offline-regression` selected **654** cases: **647 PASS / 0 FAIL / 0 ERROR / 7 SKIP**, including **212 PostgreSQL-backed PASS** and **435 unit/mock/HTTP PASS**. It includes **25 new regression cases** compared with the preceding 629-case candidate. Earlier/focused totals overlap and are not added: corrected projection 44 PASS; focused migration/startup/projection/preflight 82 PASS; final readiness/guard checks 57 PASS. Offline compile/verify/package passed. A final 3-case preflight recheck verifies consistent normalized hash output; it is not added to the broad total.

The first 176-case focused attempt had 0 failures and 5 errors in the new fixture because the synthetic email's case differed from the account entity's normalized stored value. The fixture was corrected, with deterministic increasing assignment times, and subsequent runs passed. Original authorization was not weakened. Expected negative-startup ERROR logs are successful rejection assertions, not JUnit failures. Raw failed attempts are retained.

SKIP reasons: AgentToolDiagnosticsLiveTest uses DURICARE_LIVE_DIAGNOSTIC=false; HardAlertRuleEngineLiveTest uses DURICARE_LIVE_DB_TEST=false; IoTLab live/time-window cases use IOTLAB_LIVE_TEST=false; recovery live uses IOTLAB_RECOVERY_LIVE_TEST=false; real pilot-account browser evidence requires EXPERT_BROWSER_VERIFY, which remains false. The ledger contains every skipped method and exact XML reason. NOT RUN: unisolated DuriCareApplicationTests, actual production/development preflight/migration, real provider/broker/Telegram/LLM calls, target backup/restore, old deployed image rollback, release or deployment. Fixture engine: disposable PostgreSQL 17.11 under non-superuser gov001_owner. Historical schema-creation fixtures remain isolated; no safety customizer bypass was added to normal runtime.

IOT-004-DB-PREFLIGHT.md and db/iot-004-preflight.sql provide read-only operator diagnostics for version/database/schema, available migration ledgers, tables/columns/types, uniqueness/indexes/FKs, duplicates/orphans/projection drift, effective grants/RLS, functions/triggers, estimated rows/sizes, IOT-003 pending state and long transactions/locks. Execution uses a bound schema setting, quoted dynamic identifiers, READ ONLY transaction, timeouts and bounded catalog output. Legacy/expanded fixture tests prove unchanged catalogs/readings/checkpoints and rejection of an unreviewed schema identifier. No target precondition is claimed to have passed. Switch and rollback scripts were reviewed unchanged; current application rejects scoped startup, and conditional rollback still refuses unrepresentable legitimate collisions without deleting rows.

### Merge/deployment decision

Read-only inspection of the existing CI/deploy workflows confirms source-configured main-push CI → successful workflow_run → Oracle image replacement, with auto image rollback but no explicit migration stage. This task did not inspect production or establish a safe deployment hold. Therefore the prospective PR is **NOT SAFE TO MERGE** until HUMAN approves the exact migration-first plan and either (a) separately executes/verifies expansion before auto deployment can start, or (b) independently approves and verifies an effective deployment hold. CI success is insufficient. The stage 0–4 runbook covers baseline/backup/restore, representative rehearsal, exact SQL/target/operator/window approval, controlled metadata-disabled deployment and the prohibited scoped switch. Older update-mode images and nullable expectations require explicit rollback rehearsal; no zero-data-loss or unrestricted rollback promise is made.

### Current exact artifacts and preservation

All final-task artifacts are inside the existing isolated worktree at `DuriCare/target/iot-004/final-review`: complete-candidate.patch, final-remediation-only.patch, candidate-files.json, final-remediation-files.json, candidate-validation.json, deliverable-hashes.json, test-results.json, broad-offline logs/XML, failed/focused attempts, pre-final snapshot and protected-entry/protected-final.json. Source SQL checksums are recorded for operator review. These ignored build artifacts are local-only; retain separately approved sanitized copies before a future clean. No clean is performed here. The current report's exact inventory is below; the focused delta manifest identifies this phase's files separately from the complete candidate.

The original backend's HEAD/index/41 staged entries and 909 baselined file hashes remain identical; original frontend's 537 and dirty docs' 28 baselined hashes remain identical. The inherited pre-existing unbaselined Unicode docs filename limitation is retained explicitly. No protected FE-003/other worktree was modified. Existing verification artifacts outside this worktree remain historical. Task-generated Expert/governance/reading-display evidence is retained under final-review; only this task's generated reading-display fixture change was returned to its pre-test baseline. No staging, commit, push, PR, merge, Project update, production operation or CI/Compose/infrastructure change occurred.

Remaining IOT-004 implementation gaps are unchanged: independent provider clients, distributed lease/checkpoint fencing, signed-device MQTT/firmware/ACL contract, full contributing analysis provenance and a compatible scoped image. They are separately scoped and were not implemented in this final remediation. Human code review can proceed; merge/release gates remain closed as stated above.

## Previous focused pre-merge remediation — historical, 2026-10-26

Authority: HUMAN's four verified findings in this chat; continued in the same branch/worktree and preserved the pre-remediation 64-file candidate under `E:/CTU/LuanVan/verification/iot-004/remediation-2026-10-26/baseline-files` and `pre-remediation-candidate.patch`. No architecture redesign, new worktree, staging, commit, push, migration on a real target or deployment occurred.

| Finding | Correction | Actual verification |
|---|---|---|
| Hibernate automatic DDL even with identity disabled | Application defaults changed from update to **validate**; SQL initializer defaults to **never**. An unconditional pre-EntityManagerFactory Hibernate customizer permits only validate/none and rejects Hibernate update/create/drop and alternate Jakarta/Javax database/script-generation actions. Feature flags cannot bypass it. | Real Boot configuration + disposable PostgreSQL: before expansion, startup fails read-only without creating tables/columns; after explicit fixture expansion, both metadata-disabled/default and enabled startup validate. Complete production entity model tested separately. Catalog/constraint/function/trigger and original-reading checksums remain unchanged by startup. Unsafe override and scoped-startup rejection assertions pass. |
| Assignment reactivates disabled polling | Routing preserves enabled/disabled state. Optional assignment field **reactivatePolling: true** is an explicit ADMIN reactivation; omission or false preserves state. Existing six-argument Java constructor and JSON bodies remain compatible. | Disabled, explicit false, enabled and explicit true regression cases pass; pending/checkpoint fields remain intact. New field is input-only; existing response fields are unchanged. |
| Ambiguous IoTLab raw stream IDs | Service rejects same-provider raw-ID duplicates. Expansion installs SQL-owned derived **iotlab_raw_stream_id** plus **UNIQUE(provider_id,iotlab_raw_stream_id)**, maintained by the registry trigger and checked by readiness. Existing ambiguity stops expansion atomically without merging. | Two concurrent different-station transactions establish snapshots before racing; exactly one commits and the other gets 23505 under READ COMMITTED and REPEATABLE READ. A forged null derived key cannot bypass the trigger. Independent providers reuse IDs; MQTT device channels reuse metric names. |
| MQTT configuration mismatch | Registry and assignment routing inject the existing **MqttRoutingValidator** and use the same configured namespace/zone/message-kind filter as the listener, rather than hard-coded durian/sensors literals. | Default, custom orchard/+/telemetry and fixed-zone filters pass exact-zone tests; wrong namespace/kind, wildcard topics and unsupported filter layouts are rejected. Existing validator/listener regressions pass. |

The derived address key is backend SQL metadata for the current IoTLab addressing contract, not an inferred station/device or observation ID. Only existing explicit registry rows are backfilled; reading history is unchanged. The legacy reading uniqueness and scoped-startup release gate remain in force.

Five historical Boot integration fixtures deliberately construct/update synthetic schemas. Their test classes explicitly select create/update and mock the DDL safety customizer **only in guarded test scope**, preserving their original migration assertions. There is no deployment profile, environment flag or runtime bypass. New startup tests use the real guard. Existing legacy privacy initializers retain their earlier RLS/grant SQL after JPA initialization; this remediation prevents implicit entity-driven IOT-004 DDL, not all historical startup SQL.

Current acceptance results:

- **PASS — broad offline:** 629 selected, **622 passed**, **0 failures**, **0 errors**, **7 intentional skips**; includes **191 real disposable PostgreSQL passes** and **100 source-identity tests**. This single fresh run replaces prior totals as current remediation evidence; earlier runs are not added to it.
- **PASS — focused:** 25 unit cases; 10 corrected startup/addressing PostgreSQL cases. Existing 36 identity PostgreSQL cases also passed in the first focused run and in the broad rerun.
- **PASS — compile/package:** offline compilation and verify packaging. No dependencies, Actions or Compose changes.
- **PASS — preservation/diff:** exact manifest, complete candidate and remediation-only patches, reverse-apply validation, whitespace checks and original-workspace/index/staged checks are in the final remediation validation artifacts.
- **FAIL, corrected — first focused PostgreSQL attempt:** 45 cases, 3 failures and 2 errors. Seeded explicit IDs had not advanced the fixture sequence, and one expected Hibernate error phrase used different punctuation. Corrected fixture/assertion rerun passed 10/10; the final broad run passed. Expected negative-startup ERROR log entries are asserted rejections, not failed JUnit cases.
- **SKIP:** the same seven live/pilot-account cases listed in the historical section; flags remain false.
- **NOT RUN:** DuriCareApplicationTests (unisolated smoke startup), production/development database operations, real broker/IoTLab/Telegram/LLM calls, deployment, target migration, target backup/restore and scoped production activation.

Current evidence root: `E:/CTU/LuanVan/verification/iot-004/remediation-2026-10-26`. `broad-offline/` retains fresh logs/XML; `test-results.json` lists exact suites/methods/skips. `attempts/` retains focused failures/reruns. `remediation-only.patch` compares the accepted uncommitted starting candidate to the final candidate; `complete-candidate.patch` compares the full candidate to fa5c1306. Both changed-file manifests and validation are retained. The earlier evidence remains historical, without rewriting its results. `THESIS-REMEDIATION-RECORD.md` is a local handoff record; the dirty shared thesis/docs checkout is untouched.

Deployment gate: **explicit reviewed expansion must precede this image even when identity metadata is disabled**. Missing expansion causes safe startup failure, not auto-migration. HUMAN still approves exact SQL/target/operator/window/backup/rollback and deploys separately. Current startup also refuses scoped writer activation. The complete production entity model was validated in a disposable fixture, not a deployed service or production copy.

## Baseline, authorization and isolation

- Backend origin/main was verified before work by remote ref lookup at `fa5c1306fdac26c85e63417c265628aec32324e7`. GitHub main was checked again on 2026-10-26 and still resolves to that SHA. No baseline advancement/rebase was needed.
- Actual branch: `be/IOT-004-source-device-identity`; worktree: `E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity`. HEAD remains the approved baseline; no new commits exist.
- Approved shared docs were read from immutable revision `3903e3a3adc3e5a7dd74583012bdda32c618b995`, not the dirty checkout's current contents. Approved frontend reference is `2f9aaba9b28d3d4af99a8a55095636e07dafd5c3`; the original frontend checkout was neither switched nor edited.
- Repository AGENTS.md, DuriCare/AGENTS.md, DuriCare/SKILL.md and the required shared overview/status/ingestion/API/backend/workflow/GitHub packet were read. SKILL.md is preserved.
- The reviewed design was recovered from the preceding final response in this chat and saved as `IOT-004-SOURCE-DEVICE-DESIGN.md` beside this report. Only Markdown trailing whitespace is normalized; its historical proposed/design-only wording records that earlier phase. The later FULL IMPLEMENTATION instruction supplies implementation authorization. No dirty shared-doc file was edited.
- No staging, commits, pushes, PRs, merges, Project status changes, deployment, production schema execution, credential changes, Compose/Actions changes or frontend implementation occurred.

## Actual package delivery

| Package | Implemented and verified | Incomplete or gated |
|---|---|---|
| A: additive registry | Four entities/repositories; ADMIN registration; append-only versioned routing; nullable acquisition columns; explicit PostgreSQL migration; composite scope FKs; immutable reading/location guards; original uniqueness retained; schema readiness and disabled defaults. | Full metadata-enabled application/old-image rollout rehearsal remains. Historical v2 enrichment, bounded administrative lists/retirement UI/API and source health DTO/endpoint are not implemented. |
| B: IoTLab identity | Explicit mapping-to-stream attestation; station/provider/channel validation; opt-in metadata bridge; real per-observation REQUIRES_NEW writer; canonical replay/content checks; stale mapping/assignment rejection; pending/checkpoint preservation; versioned projection updates; legacy mapping edits cannot bypass assignments. | Independent provider HTTP client/token registry, provider-qualified poller/statistics/alert lookup, runtime lease/fence claim/renew/checkpoint ownership are NOT implemented. Reserved lease columns do not provide coordination. Current adapter only binds the existing `legacy-iotlab` client. |
| C: MQTT compatibility | Existing validator/topic/payload/unsigned protocol retained; validated topic passed to ingestion; explicit anonymous topic/metric routes may attach receipt/time/ROUTING_ONLY metadata. Unbound/disabled path remains legacy. No physical device/event identity inferred. Normal Hard Alert path retained. | Signed envelopes, JCS/firmware vectors, per-device key/rotation and broker ACL verification absent. No stable external MQTT event ID or event-level exactly-once behavior. |
| D: provenance/consumers | Separate v2 source/assignment/reading DTO routes; exact-zone/farm filtering; bounded database history and latest; source filter; curated core SensorDataTool evidence; nullable alert/message JSON; Agentic snapshot metadata; unchanged existing REST DTOs and SHARED_V1 selection. | Hard Alert evidence is TRIGGER_ONLY, conversation capture is LATEST_SENSOR_TOOLS_ONLY. Full consecutive-N contributing sets, Soil S1/trend/hourly/deterministic input provenance and complete persisted AI evidence are incomplete. |
| E: readiness | Repeated/atomic expansion, schema drift, preservation, real concurrent transactional writer, scoped uniqueness and conditional rollback fixtures; offline regression suite; exact T01-T46 traceability; candidate diff/file manifest and rollout procedure. | T01-T46 is not fully accepted. Production switch, compatible scoped image, external firmware/broker tests, target backup/restore and production-volume rehearsals remain closed gates. |

Implementation is cohesive around `device/source`; it does not replace the existing poller/recovery algorithms, central threshold policy, deterministic analyzer or tool registry. Proposed components were consolidated into the writer/adapters rather than adding an unused ingestion plugin framework. Missing components are not represented as completed simply because their columns exist.

## Database migration and constraints

SQL is explicit operator-reviewed input under `DuriCare/src/main/resources/db/`; none is automatically executed by application startup.

| Script | Actual behavior | Execution evidence |
|---|---|---|
| `iot-004-expand.sql` | Transactional additive tables/columns/indexes/FKs/guards/RLS; validates existing named uniqueness/FK/index definitions; fails on duplicate/unscoped Sensors, unscoped Zones, orphan state and incompatible partial schema. Retains full `(source,external_id)` and global mapping `stream_id` uniqueness. | Executed only against random disposable test schemas, including repeat and failure/rollback fixtures. |
| `iot-004-switch.sql` | Requires explicit approval and compatible-image session assertions; locks tables; requires bound active mappings/indexes; replaces obsolete global uniqueness with scoped/legacy partial rules; rejects legacy inserts. | Executed only in disposable writer fixtures. Current application image cannot activate it. |
| `iot-004-rollback.sql` | Requires explicit approval and stopped writers; restores legacy constraints only when all retained data is representable. Refuses legitimate cross-stream/raw-ID collisions atomically. Retains registry/evidence/history. | Representable success and unrepresentable preservation tested only in disposable schemas. |

Expansion implements:

- Provider code uniqueness, `(provider,kind,external_id)` node identity, `(provider,namespace,external_id)` stream identity, same-provider composite node/stream relationships and the nine existing SensorTypes.
- Assignment version/current uniqueness, same-stream supersession, matching `(sensor,zone,type)` and `(zone,farm)` tuples, positive/nonoverlapping monotonic intervals, actor FK and immutable routing/configuration history.
- Logical Sensor `(zone,type)` uniqueness and restrictive references. A Sensor with history cannot change zone/type; a Zone with readings/assignments cannot change farm. These approved historical-security restrictions can reject previously permitted CRUD moves; callers receive existing constraint handling rather than automatic reassignment.
- Reading scoped external-ID and receipt unique indexes, assignment/stream/Sensor tuple FK, time/assurance validation and immutable original readings. Null historical source/provenance is not backfilled or inferred.
- Restrictive progress/health mapping FKs and provider-qualified run-log reference/index. Lease owner/until/fence and stats-version columns are expansion-only; existing progress fields remain unchanged.
- Ordered Sensor/time/ID and stream/time/ID indexes, assignment/foreign-key indexes, four backend-only registry tables with RLS and revocations from PUBLIC/browser roles. Readiness checks effective browser privileges, not just direct grants.

No migration deletes readings, changes their original six columns or merges duplicate logical Sensors. Conflicts stop the migration. Fixture preservation assertions do not establish production zero data loss or online migration safety. DDL is transactional and potentially blocking; no production lock-time or restore test was run.

## Acquisition behavior and release gate

Defaults are `source-identity.metadata-enabled=false` and `source-identity.scoped-writer-enabled=false`. Enabling metadata requires the explicit expanded schema to pass read-only readiness. Registry/binding mutations return a safe disabled/schema-not-ready code when prerequisites fail.

The expansion writer serializes on the stream, checks duplicate content and returns the original reading ID before considering current routing. Reassignment therefore does not move a previously accepted event. Unseen events use the active assignment; their original provider result time is preserved. PostgreSQL microsecond precision is normalized deterministically. A mapping-bound write validates its enabled state/version under a row lock. No writer invokes alerts, providers or LLMs directly.

Before switching uniqueness, a different stream reusing the legacy `(source,external_id)` is blocked as `LEGACY_SCOPE_COLLISION`. An unresolved historical ID is blocked as `LEGACY_IDENTITY_AMBIGUOUS`. Neither case is silently called a duplicate or rebound to a guessed station. The ingestion error count keeps the existing poller from treating that window as successfully consumed; the bridge-specific ambiguity/BLOCKED user-facing diagnostic flow is not separately accepted.

The original JPA `SensorReading` unique annotation, `IotLabDatabaseSafety` full-constraint expectation and mapping raw-ID JPA uniqueness remain unchanged. The remediated default validate/never policy prevents automatic recreation of schema/uniqueness; older update-mode images remain unsafe after a switch. A startup gate throws `SOURCE_SCOPED_RELEASE_REQUIRES_REVIEWED_SQL_OWNED_HIBERNATE_IMAGE` if scoped mode is requested. The SQL-owned compatible image and coordinated switch require further implementation/rehearsal and separate HUMAN approval. The fixture directly exercises the writer proxy after synthetic SQL switching; it is not proof that this application image can run after the switch.

Unsigned MQTT records SERVER_RECEIVED_TIME and ROUTING_ONLY when explicitly bound; otherwise it uses the existing path. A receipt UUID correlates one server reception and does not authenticate a publisher or fabricate an upstream event. No signature/key/physical-device claim is made.

## API and consumer compatibility

Existing SensorReadingResponse, overview, history arrays/caps, hourly calculations, conversation responses, thresholds, consecutive-N decisions/recovery and deterministic/Agentic processing retain their existing selection policies. No source priority, automatic filter, source averaging, simulation mode or new merge algorithm was added. FE-003 is independent and untouched.

New ADMIN-only mutation routes are provider/node/stream creation, versioned assignment append/close and explicit IoTLab source-binding under `/api/v2/admin`. New ADMIN/OWNER reads under `/api/v2/zones/{zoneCode}` expose `/sources`, `/sensors/{type}/readings` and `/sensors/{type}/latest`. Source filters are diagnostic only. Queries include exact destination zone and farm checks; they do not expose all historical readings of a stream after it moves to another farm.

History uses SQL `cap+1`, whole-request overflow rejection, inclusive bound variants and deterministic time/ID order. Null Instant parameters were found to fail PostgreSQL type inference in the first combined HQL and were replaced by four explicit bounded variants. New errors use `{ "error": "SOURCE_..." }`; invalid parameter/body values and constraint conflicts do not expose SQL or echoed input.

Core AI snapshots select existing latest rows and fetch evidence by those exact IDs in the same read transaction. A missing metric is a normal absent value; its ResourceNotFoundException is excluded from rollback on the existing getLatest method so it cannot poison the enclosing snapshot transaction. This regression was found and corrected by the existing IoTLab application integration tests.

Hard Alert JSON labels its limited scope TRIGGER_ONLY and does not claim to store all contributing N rows. Assistant-message JSON labels LATEST_SENSOR_TOOLS_ONLY, bounds captured readings at 256, rejects cross-zone references and marks incomplete capture. No raw tool/transport payload or credential is persisted. Existing alerts/messages are not backfilled. Telegram recipient scoping remains the existing global configuration; mocked persisted-zone attribution is not proof of per-owner notification delivery.

## Original implementation checks and results — historical pre-remediation

| Check | Actual result |
|---|---|
| Final broad offline suite, 2026-10-22 | **600 selected: 593 PASS, 0 FAIL, 0 ERROR, 7 SKIP**, 80 suites. |
| PostgreSQL portion of that suite | **181 PASS**, real disposable PostgreSQL 17.11; includes **36 new identity/migration/JPA tests**. Guard-only unit tests are excluded from this PostgreSQL count. |
| New source tests in broad suite | **71 PASS**: 36 PostgreSQL, 7 MVC/security and 28 unit/mock cases. |
| Supplemental exact mixed-source alert examples, 2026-10-26 | **3 PASS**, mocked notifications; no database/service connection. T26 dry/normal recovery, T27 `20,50,25`, T30 delayed event versus recent-N set; trigger evidence/zone assertion included. |
| Distinct reconciled results | **603 selected: 596 PASS, 7 SKIP**. These are two nonoverlapping final runs, not a single 603-test execution. **74 new tests passed**. Earlier reruns are not added to this total. |
| Compile and packaging | Maven offline test compilation PASS; full `verify` packaging PASS on 2026-10-22. Main application code did not change after that broad verification; only the three supplemental tests and report artifacts were added. |
| Per-package evidence | A: 23/23; B/C: 102/102; D focused regressions: 66/66; PostgreSQL diagnostics final focus: 42/42. These overlap the final broad suite and are not summed. |
| BE-002 | ApiHistoryApiTest 11, ApiHistoryLimitsTest 4 and HistoryRepositoryIntegrationTest 4 PASS, plus related authorization/Soil S1 cases in the broad suite. |
| IOT-003/MQTT | MqttRoutingValidatorTest 35, MqttMessageListenerTest 7, IotLabMultiStationRoutingTest 8 and IotLabRoutingRepositoryIntegrationTest 5 PASS. |
| Recovery/consumers | IotLabPollerTest 26, IotLabClientTest 11, IotLabTimeWindowTest 7, IotLabDatabaseIntegrationTest 18, HardAlertRuleEngineTest 21 and AgenticAlertSchedulerTest 10 PASS. Other suite/method results are in the machine-readable ledger. |
| Whitespace/full candidate validation | `git diff --check` plus untracked-file whitespace verification and complete candidate patch checks recorded in the final validation artifact. |
| Real/external services | NOT USED for testing: production/development database, IoTLab, MQTT broker, Telegram, LLM or weather service. Provider/notification/model interfaces are mocked or local fixtures. |

Seven intentional skips: AgentToolDiagnosticsLiveTest (1), HardAlertRuleEngineLiveTest (1), IotLabLiveTest (1), IotLabRecoveryLiveTest (1), IotLabTimeWindowDiagnosticLiveTest (2), real-pilot-account Expert browser evidence (1). All relevant live flags are false. `DuriCareApplicationTests` is excluded because its unisolated startup could contact configured external services. Database test configuration was present, so PostgreSQL tests were executed rather than skipped.

Reproduction uses `DuriCare/Run-Iot004Tests.ps1`, the task's loopback PostgreSQL container/database and synthetic non-superuser `gov001_owner` fixture role. The script rejects a task `.env`, sets only synthetic placeholders, guards the distinct test datasource, uses a startup ByteBuddy agent, compiles offline, normalizes **build-copy** SQL line endings for existing governance verifier fixtures, then invokes Surefire directly. Packaging is a separate offline verify with tests skipped after the recorded test pass. No baseline governance SQL or production setting was changed to make tests pass.

Earlier failed attempts are preserved: missing synthetic password, sandbox JDBC denial, stopped disposable container, fixture superuser/role/placeholder and copied-SQL line-ending setup, constructor/import compile corrections, advice precedence, null fixture Sensor evidence, nullable-Instant HQL and the snapshot rollback issue. The first supplemental run asserted an obsolete JSON field name; the corrected test rerun passes. An interrupted rerun produced no acceptance result. Successful final results above supersede these attempts; failures are not hidden as passes.

## Evidence and exact candidate

Evidence root: `E:/CTU/LuanVan/verification/iot-004`.

- `final-regression/`: broad raw Maven compile/test/package logs and XML.
- `mixed-source-examples-final/`: supplemental compile/test log and its exact suite XML.
- `test-results.json`: broad suite and method ledger, source/DB classifications and skip reasons; `supplemental-test-results.json` records the three additional cases.
- `attempt-logs/`: earlier package/run logs, including failed attempts.
- `protected-before.json`, `protected-after.json`: original workspace checksum/index/staged evidence.
- `candidate.patch`: complete tracked and new text-file candidate against the approved backend baseline, without staging.
- `candidate-files.json`: exact absolute/repository paths, status and SHA-256 for every changed/new file.
- `candidate-validation.json`: full patch checks, staged-empty result and whitespace checks.
- `IOT-004-T01-T46-EVIDENCE.md` in this task's docs folder: every design test ID with pass/partial/not-implemented/external-gate evidence.

Existing test suites generated new expert/governance evidence and rewrote one reading-display fixture inside this isolated worktree. Actual generated outputs were retained under `generated-test-evidence/` outside the candidate; the task-owned reading-display fixture was returned to its baseline Git content/checkout line endings. No unrelated checkout was cleaned, reset or restored.

## Protected workspaces

The original backend `feature/expert-role` remains at `7386f35d2dfded9b6740ee21641f7bdb9a54e12d`. Its 41 staged entries, full staged raw diff, index bytes and 909 baselined tracked/unignored file hashes match the pre-task snapshot. The original frontend's 537 baselined file hashes, HEAD and index are preserved. The dirty docs checkout's 28 baselined file hashes, HEAD/index/staged state are preserved.

The initial docs inventory did not capture one pre-existing Unicode filename because Git quoted it. Its creation metadata predates this task (2026-10-19); it was not edited. No before/after byte-for-byte guarantee is claimed for that unbaselined file. Exact post-task verification is in `protected-after.json`; any later independent changes must be treated as external changes, not overwritten.

No files in protected `73dc`, `ebc8`, FE-003 or other task worktrees were changed. Worktree inventory was read from Git; no ownership changes, reset, stash, clean or unrelated branch switch occurred. This task's index contains no staged changes. The only task database container was stopped after PostgreSQL tests and retained; no Docker volume was deleted.

## Remaining work and human review boundary

Internal implementation gaps: independent provider acquisition clients/routing/statistics, distributed worker leases/checkpoint fences, compatible SQL-owned scoped application image, verified historical enrichment, source health/list/retirement APIs, complete row-level analysis evidence and the partial cases in the matrix. These are genuine unfinished capabilities, not merely external approvals.

External gates: signed-device/firmware canonicalization and test vectors, broker credentials/ACL evidence, provider addressing/ID guarantees, actual target schema/grants/version/volume, backup/restore evidence, and separately approved writer-stop/migration/release. No target inspection or device/broker probe occurred.

The current expansion and legacy-compatible metadata candidate can be reviewed independently. Full IOT-004/scoped release is not ready. `IOT-004-ROLLOUT-PLAN.md` documents expand → bridge → validate → coordinated switch and conditional rollback, including why a full old-image rollback becomes impossible after legitimate cross-stream ID collisions.

Recommended later HUMAN commit/PR decomposition (nothing staged or committed):

1. Additive registry/schema/readiness/routing plus preservation tests.
2. Opt-in transactional writer and explicit IoTLab/MQTT adapters/binding with legacy regressions.
3. Exact-zone diagnostic DTO/API and bounded alert/core-AI evidence with compatibility tests.
4. Rehearsal SQL, test runner, reviewed-design snapshot, traceability and handoff evidence.

Treat these as an ordered review series: shared files depend on earlier packages and should not be cherry-picked without their prerequisites. A separate future change completes scoped-image/provider/lease readiness before switch approval. HUMAN reviews the exact diff, then separately authorizes any commit/push and manually creates/merges PRs. This task stops at the uncommitted review boundary.

## Exact changed/new files

Current final artifacts are in this worktree at `DuriCare/target/iot-004/final-review`. Complete hashes/statuses are in candidate-files.json; final-remediation-files.json isolates this final phase. complete-candidate.patch covers all tracked changes and untracked non-ignored source/test/docs files against fa5c1306; final-remediation-only.patch compares the exact 76-file starting candidate plus unchanged baseline files. Ignored build/test outputs are separately retained, not silently included as source changes.

### Final-phase delta

| State in final phase | Exact file |
|---|---|
| NEW | [DuriCare/docs/iot-004/IOT-004-DB-PREFLIGHT.md](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/docs/iot-004/IOT-004-DB-PREFLIGHT.md) |
| MODIFIED | [DuriCare/docs/iot-004/IOT-004-IMPLEMENTATION-REPORT.md](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/docs/iot-004/IOT-004-IMPLEMENTATION-REPORT.md) |
| MODIFIED | [DuriCare/docs/iot-004/IOT-004-ROLLOUT-PLAN.md](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/docs/iot-004/IOT-004-ROLLOUT-PLAN.md) |
| MODIFIED | [DuriCare/docs/iot-004/IOT-004-T01-T46-EVIDENCE.md](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/docs/iot-004/IOT-004-T01-T46-EVIDENCE.md) |
| MODIFIED | [DuriCare/docs/iot-004/THESIS-REMEDIATION-RECORD.md](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/docs/iot-004/THESIS-REMEDIATION-RECORD.md) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabAcquisitionBridge.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabAcquisitionBridge.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabMappingService.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabMappingService.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabSourceBindingService.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabSourceBindingService.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabSourceProjection.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabSourceProjection.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabStreamMapping.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabStreamMapping.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceRoutingService.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceRoutingService.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceSchemaCheck.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceSchemaCheck.java) |
| MODIFIED | [DuriCare/src/main/resources/db/iot-004-expand.sql](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/resources/db/iot-004-expand.sql) |
| NEW | [DuriCare/src/main/resources/db/iot-004-preflight.sql](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/resources/db/iot-004-preflight.sql) |
| MODIFIED | [DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/IotLabMappingServiceTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/IotLabMappingServiceTest.java) |
| MODIFIED | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/AcquisitionAdapterTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/AcquisitionAdapterTest.java) |
| MODIFIED | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceBindingTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceBindingTest.java) |
| MODIFIED | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceDatabaseFixture.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceDatabaseFixture.java) |
| NEW | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourcePreflightIntegrationTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourcePreflightIntegrationTest.java) |
| NEW | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceProjectionIntegrationTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceProjectionIntegrationTest.java) |
| MODIFIED | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceSchemaMigrationTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceSchemaMigrationTest.java) |

### Complete candidate

| State against baseline | Exact file |
|---|---|
| NEW | [DuriCare/Run-Iot004Tests.ps1](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/Run-Iot004Tests.ps1) |
| NEW | [DuriCare/docs/iot-004/IOT-004-DB-PREFLIGHT.md](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/docs/iot-004/IOT-004-DB-PREFLIGHT.md) |
| NEW | [DuriCare/docs/iot-004/IOT-004-IMPLEMENTATION-REPORT.md](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/docs/iot-004/IOT-004-IMPLEMENTATION-REPORT.md) |
| NEW | [DuriCare/docs/iot-004/IOT-004-ROLLOUT-PLAN.md](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/docs/iot-004/IOT-004-ROLLOUT-PLAN.md) |
| NEW | [DuriCare/docs/iot-004/IOT-004-SOURCE-DEVICE-DESIGN.md](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/docs/iot-004/IOT-004-SOURCE-DEVICE-DESIGN.md) |
| NEW | [DuriCare/docs/iot-004/IOT-004-T01-T46-EVIDENCE.md](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/docs/iot-004/IOT-004-T01-T46-EVIDENCE.md) |
| NEW | [DuriCare/docs/iot-004/THESIS-REMEDIATION-RECORD.md](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/docs/iot-004/THESIS-REMEDIATION-RECORD.md) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/agent/conversation/AgentConversationService.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/agent/conversation/AgentConversationService.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/agent/conversation/AgentMessage.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/agent/conversation/AgentMessage.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/agent/conversation/ToolInvocationRecorder.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/agent/conversation/ToolInvocationRecorder.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/agent/scheduler/AgenticAlertScheduler.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/agent/scheduler/AgenticAlertScheduler.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/agent/tool/SensorDataTool.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/agent/tool/SensorDataTool.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/agent/tool/SensorSnapshot.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/agent/tool/SensorSnapshot.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/device/alert/HardAlertRuleEngine.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/alert/HardAlertRuleEngine.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/device/entity/Alert.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/entity/Alert.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/device/entity/SensorReading.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/entity/SensorReading.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabAcquisitionBridge.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabAcquisitionBridge.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabIngestService.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabIngestService.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabMappingService.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabMappingService.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabSourceBindingService.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabSourceBindingService.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabSourceProjection.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabSourceProjection.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabStreamMapping.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabStreamMapping.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabStreamMappingRepository.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/iotlab/IotLabStreamMappingRepository.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/mqtt/MqttIdentityAdapter.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/mqtt/MqttIdentityAdapter.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/device/mqtt/MqttMessageListener.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/mqtt/MqttMessageListener.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/device/repository/SensorReadingRepository.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/repository/SensorReadingRepository.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/device/service/ISensorIngestService.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/service/ISensorIngestService.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/device/service/SensorIngestService.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/service/SensorIngestService.java) |
| MODIFIED | [DuriCare/src/main/java/ctu/project/DuriCare/device/service/SensorReadingQueryService.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/service/SensorReadingQueryService.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/ISourceRegistryService.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/ISourceRegistryService.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/ISourceRoutingService.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/ISourceRoutingService.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/IdempotentReadingWriter.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/IdempotentReadingWriter.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceAdminController.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceAdminController.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceAssignment.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceAssignment.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceAssignmentRepository.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceAssignmentRepository.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceDtos.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceDtos.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceEvidenceJson.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceEvidenceJson.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceHttpAdvice.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceHttpAdvice.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceIdentityException.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceIdentityException.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceIdentityProperties.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceIdentityProperties.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceIdentityStartup.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceIdentityStartup.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceNode.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceNode.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceNodeRepository.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceNodeRepository.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceProvider.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceProvider.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceProviderRepository.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceProviderRepository.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceReadingEvidence.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceReadingEvidence.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceReadingQueryService.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceReadingQueryService.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceRegistryService.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceRegistryService.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceRoutingService.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceRoutingService.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceSchemaCheck.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceSchemaCheck.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceSchemaGenerationSafety.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceSchemaGenerationSafety.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceStream.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceStream.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceStreamRepository.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/SourceStreamRepository.java) |
| NEW | [DuriCare/src/main/java/ctu/project/DuriCare/device/source/ZoneSourceController.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/java/ctu/project/DuriCare/device/source/ZoneSourceController.java) |
| MODIFIED | [DuriCare/src/main/resources/application.yml](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/resources/application.yml) |
| NEW | [DuriCare/src/main/resources/db/iot-004-expand.sql](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/resources/db/iot-004-expand.sql) |
| NEW | [DuriCare/src/main/resources/db/iot-004-preflight.sql](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/resources/db/iot-004-preflight.sql) |
| NEW | [DuriCare/src/main/resources/db/iot-004-rollback.sql](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/resources/db/iot-004-rollback.sql) |
| NEW | [DuriCare/src/main/resources/db/iot-004-switch.sql](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/main/resources/db/iot-004-switch.sql) |
| MODIFIED | [DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/IotLabDatabaseIntegrationTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/IotLabDatabaseIntegrationTest.java) |
| MODIFIED | [DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/IotLabMappingServiceTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/iotlab/IotLabMappingServiceTest.java) |
| MODIFIED | [DuriCare/src/test/java/ctu/project/DuriCare/device/mqtt/MqttMessageListenerTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/mqtt/MqttMessageListenerTest.java) |
| NEW | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/AcquisitionAdapterTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/AcquisitionAdapterTest.java) |
| NEW | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceAcquisitionIntegrationTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceAcquisitionIntegrationTest.java) |
| NEW | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceAddressingIntegrationTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceAddressingIntegrationTest.java) |
| NEW | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceBindingTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceBindingTest.java) |
| NEW | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceDatabaseFixture.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceDatabaseFixture.java) |
| NEW | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceDiagnosticsApiTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceDiagnosticsApiTest.java) |
| NEW | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceEvidenceTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceEvidenceTest.java) |
| NEW | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceHardAlertCompatibilityTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceHardAlertCompatibilityTest.java) |
| NEW | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourcePreflightIntegrationTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourcePreflightIntegrationTest.java) |
| NEW | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceProjectionIntegrationTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceProjectionIntegrationTest.java) |
| NEW | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceQueryJpaTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceQueryJpaTest.java) |
| NEW | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceRegistryRoutingTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceRegistryRoutingTest.java) |
| NEW | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceSchemaGenerationSafetyTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceSchemaGenerationSafetyTest.java) |
| NEW | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceSchemaMigrationTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceSchemaMigrationTest.java) |
| NEW | [DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceSchemaStartupIntegrationTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/device/source/SourceSchemaStartupIntegrationTest.java) |
| MODIFIED | [DuriCare/src/test/java/ctu/project/DuriCare/expert/ExpertHibernateMigrationTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/expert/ExpertHibernateMigrationTest.java) |
| MODIFIED | [DuriCare/src/test/java/ctu/project/DuriCare/expert/ExpertPhase1AIntegrationTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/expert/ExpertPhase1AIntegrationTest.java) |
| MODIFIED | [DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/KnowledgeDraftIntegrationTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/KnowledgeDraftIntegrationTest.java) |
| MODIFIED | [DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/KnowledgeHibernateMigrationTest.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/KnowledgeHibernateMigrationTest.java) |
| NEW | [DuriCare/src/test/java/iot004/fixture/SchemaProbeReading.java](E:/CTU/LuanVan/duricare-worktrees/iot-004-source-identity/DuriCare/src/test/java/iot004/fixture/SchemaProbeReading.java) |
