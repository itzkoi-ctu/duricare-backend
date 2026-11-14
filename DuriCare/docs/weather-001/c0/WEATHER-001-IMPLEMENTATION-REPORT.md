# WEATHER-001 C0 review report

**WEATHER-001 BLOCKED — CONTRACT OR DATA SEMANTICS**

C0-v1 proposal complete, awaiting HUMAN D01–D08 approval under prompt§5 and
repository contract rules. This status identifies the required contract gate;
it is not an application-test failure. No A–F application implementation has
started. HUMAN approved worktree provisioning only, not this API/schema proposal.

Exact approval target: **11 normative files** in CONTRACT-MANIFEST.json.
Packet SHA256: `d85ac625a5540d4213be2a4718a5ee395d53cc864b5a5cee6aa1cd1ca6495ff9`.
Algorithm: UTF-8 sorted relative path + TAB + raw file SHA256 + LF, hashed SHA256;
manifest itself excluded. Immutable review copy: `E:/CTU/LuanVan/verification/weather-001-c0-2026-11-14/packet-final`.
Reports/source inventory/follow-up are evidence, not additional normative decisions.

## Baseline and source

- Backend observed/chosen: `24ded99ad8418e057db190bee45b931d0bda2ef2`; main includes prior weather/pool
  fix and knowledge-runtime-config merge. No baseline/code change after isolation.
- Docs observed:69a5db9bcf0e7e284387b12b1e3afd58a560222b. Approved general shared
  context:3903e3a3adc3e5a7dd74583012bdda32c618b995;18 packet hashes plus separate
  immutable ARCHITECTURE Git blob verified. Latest docs main does not approve C0.
- FE inspected:2b0ed8e7b55595b614e1f1b8c9dca8accb7de5fb; final observed main
  dcc2d94a0d097cf56e9d6cd829d7cd4ad5491198. Five weather consumer files compared
  through MCP at both immutable SHAs: identical raw content and Git blob checks.
  No whole-FE no-change claim. See REMOTE-FINAL.json/REMOTE-DRIFT.json.
- Worktree:`E:/CTU/LuanVan/duricare-worktrees/weather-001-history-persistence`; branch:`be/WEATHER-001-history-persistence`; task index0.
  App worktree request did not complete; absent path/branch verified before exact
  authorized Git provisioning. No dirty workspace cleanup or reuse.
- Current running image/database/flags:NOT INSPECTED. Source is not deployment
  proof. No production credential, environment file or provider data call used.

Current consumer semantics and32 source export hashes: SOURCE-INSPECTION.md and
verification SOURCE-INSPECTION.json. Existing expectedRainMm48h sums two calendar
days, current data are model estimates, cache RAM only. Overview transport/pool
fix is preserved. FE already has misleading station/48h labels and illustrative
daily projection; this task does not modify FE or validate those conclusions.

## Completed versus pending

| Package | Actual result | State |
| --- | --- | --- |
| C0 | D01–D08 provider/kind/location/schema/bounds/API/windows/startup proposal; synthetic JSON,44-row matrix, rollout/rollback, exact manifest | Complete proposal, approval PENDING |
| A | Nine-table and Farm revision/trigger SQL **proposal in docs only**; immutable capture/value/membership/receipt approach | Application/migration implementation NOT STARTED |
| B | Collector/backfill transaction/lease/fence, HTTP/quota/retry limits specified | NOT IMPLEMENTED |
| C | Exact UTC windows, coverage/freshness/decimal arithmetic examples specified; legacy semantics retained | NOT IMPLEMENTED |
| D | Scoped bounded APIs, permission/cursor/idempotency and DTO proposal | NOT IMPLEMENTED |
| E | One existing registry, typed weather evidence/receipt-use proposal, Knowledge Gate A/B preserved | NOT IMPLEMENTED |
| F | JDBC-only safe-OFF, deterministic generation/catalog/role/old-image test plan and disable rollback proposal | NOT IMPLEMENTED / NOT TESTED |

Core requested decisions are visible in WEATHER-001-CONTRACT.md. No station
observation capability is established. Archived forecast and ERA5 are labeled
model-derived/reanalysis; forecast never turns into measured historical rainfall.
Missing is not0. Old REST/tool fields keep their current types/values/calculation;
new bounded APIs carry exact UTC windows, model basis, coverage and receipt IDs.
Farm coordinate revision fences A→B→A and old writers; new revision needs explicit
reenrollment. Audit retention has no automatic purge; storage sizing remains a gate.

Proposed defaults: WEATHER_HISTORY_ENABLED=false, WEATHER_COLLECTOR_ENABLED=false,
WEATHER_BACKFILL_ENABLED=false, WEATHER_AI_EVIDENCE_ENABLED=false. **Not implemented
yet; no env change needed for C0.** Existing configuration, deployment/CI and
Knowledge publication/reader/activation flags are unchanged. No provider/LLM,
irrigation/threshold/actuation change or parallel tool registry was introduced.

## Checks and evidence boundaries

| Check | Actual result |
| --- | --- |
| Connected GitHub MCP baseline + final recheck, scoped FE consumer comparison | PASS; baseline retained, FE main drift recorded |
| Shared18 hashes + immutable ARCHITECTURE Git blob | PASS |
| Document/JSON/synthetic arithmetic/coverage/manifest/source binding checks | 22 PASS; artifact checks only, PACKET-CHECKS.json |
|533 entry src/pom/instruction raw hashes | PASS, unchanged |
| Task source/config/resources/dependencies tracked diff | Empty; only task-owned docs additions |
| Full candidate patch/reconstruction/hash and strict whitespace | Final results in DIFF-CHECKS.json / FINAL-SEAL.json; must PASS before delivery |
| Protected workspace comparison | PASS: final comparison of31 accessible repository/worktree snapshots; two external C: workspaces explicitly NOT READ. Original backend41 staged entries and binary index hash unchanged (`9b6792890c3a7820667852e85a204f30ea69603af2e794abae1bc43b5890f4bb`). |
| Java compile, unit/API/integration/PG, migration/startup/catalog tests | NOT RUN: C0 approval gate before dependent implementation |
| Existing weather/overview/pool/auth + broad suite | NOT RUN this task; previous reports are historical, not credited here |
| T01–T44 runtime acceptance |44 NOT RUN, no substituted AST/document checks |
| Real Open-Meteo/weather/LLM/MQTT/IoTLab/Telegram, real DB/deployment | NOT RUN; not authorized |
| Docker fixture provisioning/stop/volume changes | NOT RUN; no C0 fixture started or deleted |
| Application test FAIL / SKIP | No application tests attempted, so no PASS/FAIL/SKIP count asserted |

Static official provider documentation was browsed, not weather endpoints. URLs
and verified/unknown facts are in PROVIDER-SEMANTICS.md. Synthetic JSON fixtures
and six aggregate examples establish document arithmetic consistency only. They
do not establish provider response availability, served model/issuance identity,
forecast skill, on-farm observations or agronomic benefit.

LOCAL-CHECK-ATTEMPTS.md retains initial inaccessible external workspace/file-path
and documentation-edit failures; no failed runtime test was hidden. External C:
Antigravity source not readable: no escalation/ownership change, explicitly out
of final hash coverage. Protected73dc/ebc8 were excluded without inspection.
First document-patch reconstruction failed raw hashes because Git converted all15
copies from LF to CRLF. DIFF-ATTEMPT-1.json proves line-ending-only deltas. Candidate
and normative packet were not altered/resealed. A new reconstruction explicitly
disables automatic conversion; final result is recorded in DIFF-CHECKS.json.

## Exact changed-file manifest

All 15 candidate paths are new task-owned documents/fixtures. No tracked
file modified. Raw hashes/bytes: CHANGED-FILES.json; complete candidate diff:
candidate.patch; reconstruction and git diff --check evidence: DIFF-CHECKS.json.
These artifacts are in `E:/CTU/LuanVan/verification/weather-001-c0-2026-11-14` and bound in FINAL-SEAL.json.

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

## Schema, migration and rollback gates

SCHEMA-PROPOSAL.sql is not a tested or executable release migration. It describes
nine tables, additive Farm column/trigger, immutable corrections/capture membership,
cross-location/kind/slot composite FKs, query/claim/budget indexes and permission
requirements. Actual schema/roles/PG/topology are unresolved. No SQL execution,
catalog result, rollback safety or zero-data-loss claim is made at C0.

After exact C0 approval implement A–F in this worktree and run behavioral matrix
on local fixtures/disposable PG, including baseline old artifact and new OFF before
expansion, expanded OFF/ON, LF/CRLF generator, privilege/catalog drift, stale-worker
and pool regressions. Keep Hibernate validate and SQL init never. Do not learn
expected SQL hashes from a drifted live catalog. No Flyway/Liquibase added.

Real release still needs reviewed generated artifacts and actual target/role/
topology/storage evidence, provider plan/attribution/combined legacy quota and
separate HUMAN migration/deployment/enablement authorization. Disable/fence/drain
all replicas and roll back only to a compatibility-tested image; retain tables,
revision/receipts/checkpoints/history. No DROP/purge/volume deletion or guarantee
that stale physical HTTP I/O instantly stops. Runbook states all bounds/gates.

## Documentation and delivery

DOCS-THESIS-FOLLOWUP.md plus verification shared-docs.patch propose10 append-only
context/thesis records against approved3903e3a3…, not current docs main. No canonical
docs edited. EVD-WEATHER-001-C0-01 baseline/source, -02 exact contract, -03 artifact
checks, -04 preservation. Academic/weather accuracy conclusions remain unresolved.

No stage/commit/push/PR/merge/deploy, real migration/backfill or runtime activation.
Next action is HUMAN approval of D01–D08 for the exact11-file C0 SHA256 above;
then continue already-authorized A–F implementation/offline/disposable tests.
No separate local-code/test permission should be requested after that approval.
