# GOV-001-R2 implementation and hardening report

Date: 2026-10-20, Asia/Bangkok. Scope: Governance Phase 1B-1, contract v1.1 and K01–K09; R2 corrects only P2-01/P2-02 and their tests/evidence. This is an uncommitted review candidate; architecture acceptance, Git integration and production release are separate human decisions.

## Authority, source and target

- Human authorization: initial GOV-001 Implementation & Hardening plus explicit GOV-001-R2 corrective approval in this conversation. Existing [GOV-001 Issue #11](https://github.com/itzkoi-ctu/duricare-backend/issues/11), “GOV-001: Integrate and harden Governance Phase 1B-1 draft authoring”, was verified through a read-only GitHub MCP lookup during R2 preflight on 2026-10-20; observed open, updated_at 2026-10-20T03:25:02Z. This is a dated observation, not a status mutation or permanent state. BE-001 remains EXPERT Phase 1A / Issue #9 / PR #10.
- Target/base: `caab66d0d4c95a35fadc28b8be347bf7d048eff8`, locally available integrated EXPERT main revision. No fetch or assertion about current remote main was made.
- Isolated branch: `be/GOV-001-governance-phase1b1`; worktree: `E:/CTU/LuanVan/worktrees/gov-001`. HEAD remains the approved base.
- Source: original `feature/expert-role`, HEAD `7386f35d2dfded9b6740ee21641f7bdb9a54e12d`, plus its pre-existing staged Governance working-file contents. All 26 imported working-file blobs matched their staged blobs at import.
- Shared source actually verified: local `E:/CTU/LuanVan/docs/ai`, all 25 tracked files matching Git blobs at approved `bed3d3e74ae1872a706b069b49b8485aac0af230`. Its older checkout HEAD is not misrepresented as the approved revision. Read inputs include README, PROJECT_OVERVIEW, WORKFLOW, ARCHITECTURE, CURRENT_STATUS, TASKS, DECISIONS, BACKEND_GUIDE, API_CONTRACT, DATABASE, IOT_INGESTION, GITHUB_WORKFLOW, GITHUB_MCP and the thesis feature/chronology records; workspace/backend instructions and backend SKILL also apply.
- Human-approved repository-local functional source: [contract v1.1](phase-1b-contract.md), byte-identical SHA-256 `ab6e8271cee5dd4100e69eb69cb58d8712c226889b20596a09aee30591a045be`. [Acceptance](phase-1b-acceptance.md) retains K01–K09 and later-phase requirements; only its current evidence pointer changed.
- ChatGPT is Planning & Architecture Reviewer; Codex implements backend; Antigravity owns separately assigned frontend work; the human controls Git approval, manual PR/merge and release acceptance. Historical Gemini ownership in old instructions does not supersede the human's current role assignment.

## Candidate and reuse inventory

Exactly 29 new files relative to the approved base are proposed: 20 production Java files, one SQL resource, four test files, four repository-local Markdown documents. Existing tracked backend files remain byte-identical to the base after generated test evidence is archived. No dependencies, Auth/EXPERT production sources, EXPERT SQL, isolation guards, configuration, frontend, CI/CD or shared docs are included.

R2 preflight regenerated the exact R1 patch and matched reviewed SHA-256 `a75f4cb93d89ae176025f03cb359be0b9fd541dcb9afe9b2e449369cf25469e2`, its 29-file manifest, every working-file SHA-256, branch/base and empty index. R1 files, patch, manifests, final JUnit XML, results and generated evidence were copied into `target/gov-001/r2/r1-baseline/` before editing. Only four candidate files differ from R1: `src/main/resources/db/knowledge-phase1b1.sql`, `GovernanceMigrationTest.java`, `KnowledgeDraftIntegrationTest.java` and this report. The two tests are under `src/test/java/ctu/project/DuriCare/knowledge/governance/`. All production Java, including the prior shared-account-lock deadlock fix, is byte-identical to R1. `r2/r1-to-r2.patch` and `r2/changed-from-r1.json` record the corrective delta; the root candidate.patch describes the complete candidate against the approved backend base.

## R2 finding closure and fresh verification

| Finding | Implemented correction | Closure evidence |
| --- | --- | --- |
| P2-01 — unknown standalone UNIQUE constraints | Both preflight and runtime enumerate every UNIQUE index on all four Governance tables. Require valid/ready/live ordinary btree indexes with expected owner, immediate enforcement, default NULLS DISTINCT and no INCLUDE attributes; validate their association to a recognized PRIMARY KEY/UNIQUE constraint or the explicit standalone equivalence rule below. Reject unknown rules without modifying their indexes or records. | `r2UnknownUniqueRulesFailReadinessAndAtomicMigrationWithoutChangingAudit` (7 cases); `r2ExplicitIndexEquivalenceAndGeneratedConstraintNamesRemainCompatible`; the real Hibernate-first upgrade; the `unique_index` HTTP isolation case. |
| P2-02 — incomplete EXPERT prerequisites | The shared catalog verifier now validates the actual role/farm CHECK and all three integrated EXPERT trigger bindings in both modes. No EXPERT object is repaired or replaced. | `r2ExpertPrerequisiteBindingDriftFailsClosed` (14 cases); `r2ExpertRoleFarmCheckMustMatchTheIntegratedCanonicalExpression` (5); input-formatting/exact-prerequisite positive case; fresh-upgrade rollback case; `expert_when` and `role_check` HTTP isolation cases. |

P2-01 equivalence is deliberately narrow. For constraint-backed UNIQUE indexes, the associated constraint must belong to that table, be the sole PRIMARY KEY/UNIQUE association, and have an already recognized definition. Its index must match the corresponding default btree definition, with primary-flag consistency; generated/quoted constraint and index names are allowed. For standalone indexes, only the index name may differ from one of the four declared required UNIQUE definitions: all table/key order, predicate, expression/opclass/collation, sort/null behavior and other deparsed DDL must remain identical. Required named indexes are still verified separately and added only when compatible and absent. No inferred equivalence from a name, key subset, primary-key redundancy, extra predicates or INCLUDE/NULLS NOT DISTINCT variants is accepted. Equivalent duplicates are retained; they are never renamed or dropped.

P2-02 uses the unchanged integrated `expert-phase1a.sql` as its source, verified against the base Git blob. The account trigger is BEFORE UPDATE OF role / ROW (tgtype 19); the profile trigger is BEFORE INSERT OR UPDATE / ROW with no column filter (23); the audit trigger is BEFORE UPDATE OR DELETE OR TRUNCATE / STATEMENT with no column filter (58). All require the exact function OID/signature/body/security metadata, target table, origin-capable O/A firing mode, no WHEN, no arguments/transition tables, no constraint/deferred/parent binding, and the specified column filter. The account role attnum is resolved from the actual table, not hard-coded to the calibration column order. Stronger ALWAYS firing remains compatible with R1.

The CHECK comparison uses PostgreSQL 17's non-pretty `pg_get_expr(conbin,conrelid,false)` canonical representation of the exact integrated `(role IN ('ADMIN','EXPERT') AND farm_id IS NULL) OR (role='OWNER' AND farm_id IS NOT NULL)` expression, plus the named CHECK's validation/local/inheritance metadata. Parentheses, casts, operators and literals are preserved; no whitespace/parenthesis stripping is used. Input whitespace that parses to the same expression passes. Other supposedly equivalent trees require review rather than an expanded whitelist. Canonical calibration and all three binding snapshots are in `r2/expert-prerequisites.json`.

Catalog semantics were checked against the official PostgreSQL 17 references: [pg_index](https://www.postgresql.org/docs/17/catalog-pg-index.html), [pg_trigger](https://www.postgresql.org/docs/17/catalog-pg-trigger.html) and [catalog information functions](https://www.postgresql.org/docs/17/functions-info.html). The executable equivalence rules above are this candidate's conservative policy, verified in the disposable database, rather than a claim that arbitrary equivalent DDL is supported.

Fresh R2 full run **r2-full-01**, finished **2026-10-20 14:20:47 +07:00**: **BUILD SUCCESS**, including JAR packaging and Boot repackaging. Fresh XML contains **443 cases / 63 suites: 436 PASS, 0 FAIL, 0 ERROR, 7 SKIP**. Governance is **93 PASS / 0 SKIP**: migration 66, validation 6, HTTP integration 20 and real Hibernate-first upgrade 1. The 32 new R2 cases comprise 29 migration cases and three HTTP isolation cases. Existing Auth is 39 PASS; EXPERT migration/Hibernate/API is 31 PASS / 1 SKIP; remaining suites are 273 PASS / 6 SKIP. No R1 count is added to these totals.

Fresh skips: AgentToolDiagnosticsLiveTest (1), HardAlertRuleEngineLiveTest (1), IotLabLiveTest (1), IotLabRecoveryLiveTest (1), IotLabTimeWindowDiagnosticLiveTest (2), and EXPERT browser/Vite verification (1). All live gates are false and the browser flag is false; these skips do not prove provider, frontend or production behavior. K01–K09, both prior suspension/concurrency tests, audit rollback, malformed schemas, inherited privacy and repeat-migration cases all passed in this R2 run. PostgreSQL is 17.11 Debian x86_64; Java is 17.0.12. Exact production minor/version, JDBC identity and live schema/data remain unverified.

Fresh full-run command from `E:/CTU/LuanVan/worktrees/gov-001/DuriCare`:

```powershell
& ./target/gov-001/Run-Tests.ps1 -Tests '*' -Goal verify -RunName r2-full-01
```

The retained wrapper supplies synthetic local settings, mocks/live gates and invokes `mvn -o "-Dtest=*" "-Dsurefire.reportsDirectory=target/gov-001/r2-full-01-reports" verify`. Actual JUnit output is `target/surefire-reports/`; it was archived before the full run, so no old XML is counted. The r2-full-01.log, refreshed tests.json/test-summary.json and `r2/junit/` identify this run. Earlier focused compilation and a wrong EXPERT test URL were corrected; failed/incomplete focused attempts are retained and excluded from the final totals.

Negative tests preserve catalog and synthetic record SHA-256 snapshots before and after each rejected migration, including indexes, their constraint associations, trigger columns/WHEN and audit history. Detailed per-case SQLState, readiness-503 check counts and equal before/after hashes are in `r2/scenarios/`; only fresh full-run scenarios are used for closure. Each of the three new HTTP cases checks all six Draft APIs return module-local 503, EXPERT `/api/expert/profile` still returns 200, and no source/audit rows change. After synthetic fixture repair, the original draft is unchanged. No production exposure or authenticated production endpoint was tested.

R1 was never production-approved by this task. An already-installed R1 catalog-verifier function has a different body and will be rejected by R2's existing anti-drift installation rule; it is not silently replaced. A populated R1/legacy deployment needs a separately reviewed transition and backup/restore plan. Offline tests establish fresh/recognized-Hibernate compatibility and repeatability of the R2 migration, not arbitrary in-place upgrades or production data safety.

Imported 20 Java files under `src/main/java/ctu/project/DuriCare/knowledge/governance/`:

| Area | Files |
| --- | --- |
| Authorization/support | GovernanceAccountRepository.java, GovernanceConfig.java, GovernanceException.java, GovernanceHttpAdvice.java, GovernanceSchemaCheck.java, GovernanceValidation.java |
| API/service | GovernanceDtos.java, IKnowledgeDraftService.java, KnowledgeDraftController.java, KnowledgeDraftService.java |
| Persistence | KnowledgeAuditEvent.java, KnowledgeAuditRepository.java, KnowledgeChunkRepository.java, KnowledgeChunkRevision.java, KnowledgeRevisionRepository.java, KnowledgeSource.java, KnowledgeSourceRepository.java, KnowledgeSourceRevision.java |
| Enums | RevisionStatus.java, SourceType.java |

Other imports: `src/main/resources/db/knowledge-phase1b1.sql`; `GovernanceValidationTest.java` and `KnowledgeDraftIntegrationTest.java` under `src/test/java/ctu/project/DuriCare/knowledge/governance/`; this directory's README, contract and acceptance documents. Newly authored: `GovernanceMigrationTest.java`, `KnowledgeHibernateMigrationTest.java` and this report.

Hardening relative to imported production Java is confined to GovernanceSchemaCheck, the explicit non-null version mappings in KnowledgeSource/KnowledgeSourceRevision, and the account row-lock mode in KnowledgeDraftService. Authorization helpers, validation and DTO/API semantics were reused. The migration and integration tests received focused hardening. The exact path/hash inventory and complete patch are local review artifacts under `target/gov-001/`, outside the candidate.

Excluded and preserved in the original workspace: AGENTS.md, DuriCare/AGENTS.md, GEMINI.md; six untracked GitHub templates; six historical `phase-1b1-*` generated evidence/reports. New runner scripts, logs, JARs, HTTP responses, JUnit XML, calibration SQL/catalogs, hash manifests and candidate patch are also excluded. Test-generated files under `verification/` are archived in ignored task output; the existing tracked reading-display evidence is returned byte-for-byte to its task base without any index operation.

## Preserved functional contract

| API | Contract and implementation |
| --- | --- |
| POST `/api/knowledge/sources` | Enabled ADMIN or enabled VERIFIED EXPERT; atomic source, revision 1 DRAFT, ordered chunks and SOURCE_CREATED audit |
| GET `/api/knowledge/sources` | Paginated ADMIN all / EXPERT own; latest-status filter; scoped count; deterministic timestamp/id ordering |
| GET `/api/knowledge/sources/{id}` | ADMIN or enabled EXPERT owner; other EXPERT receives 404 |
| GET `/api/knowledge/revisions/{id}` | Same source visibility; complete draft metadata and ordered chunks |
| PUT `/api/knowledge/revisions/{id}` | Writable owner only, DRAFT only, required nonnegative revision version; stale version 409; DRAFT_SAVED audit |
| GET `/api/knowledge/sources/{id}/history` | Paginated scoped audit history; this is not the later-phase revision-list endpoint |

Enabled PENDING/SUSPENDED experts retain own-source reads and cannot write. Disabled/missing accounts, stale identity roles, farm-scoped actors, missing expert profiles and OWNER/system actors fail closed. ADMIN may inspect another contributor's draft but cannot edit it. Write transactions lock account, expert profile where applicable, source then revision; existing EXPERT verification/suspension helpers remain unchanged. Concurrency tests exercise two PUTs with one version and suspension racing a save.

The full regression exposed a real lock inversion: Governance previously took a write account lock then waited for profile; an EXPERT status UPDATE held profile and its existing SQL guard requested account FOR SHARE. PostgreSQL aborted suspension with 40P01/HTTP 500. Governance now takes PESSIMISTIC_READ on the account, blocking account UPDATE/DELETE while allowing the existing guard's FOR SHARE; the profile write lock and subsequent refresh still serialize status changes. A controlled test holds the profile first, observes Governance blocked on that profile while holding its account lock, then executes the unchanged EXPERT guard and commits suspension. Save must return 403 with unchanged revision and audit. The separate real ADMIN-HTTP suspension/save race also remains. No Auth/EXPERT Java or EXPERT SQL change was needed. The frozen contract's general lock-order intent is preserved; its description of Phase 1A locking is not treated as evidence overriding the actual trigger implementation.

Server assigns ownership, status, revision number and IDs. Unknown fields at request, metadata and chunk levels are rejected. Draft validation preserves the approved optional submission-evidence rules, explicit nullable stage, enum/length/year/URL rules, 20-chunk maximum, UTF-16 string-length semantics and 2 MiB request cap. Chunk logical IDs survive edits, new IDs are assigned server-side and deleted IDs cannot be resurrected. Failures roll back source/revision/chunks/audit together; HTTP 500 responses omit SQL and stack traces.

Submit/withdraw, assignment, review/decision, publication, later revision cloning/listing, embedding, crawling, URL fetching, LLM calls and ingestion/scheduling changes are intentionally excluded. Future enum/audit literals are structural contract preparation, not implemented endpoints. No frontend execution or UI compatibility acceptance is claimed; Antigravity must verify client DTO/error handling separately against the unchanged six-API contract.

## Readiness and catalog security

`GovernanceSchemaCheck` performs read-only metadata verification on each authorized Governance service call. Missing or incompatible state yields module-local `503 schema_not_ready`; it never installs/repairs schema and does not change EXPERT endpoints.

1. Validate the schema identifier before qualified SQL interpolation.
2. Fingerprint and inspect `kg_schema_problem(text)` before invoking it: exact source from the bundled SQL resource, owner, language/signature/return shape, SECURITY INVOKER, volatility/parallel flags and restricted search_path. A changed verifier is never invoked as trusted.
3. Invoke its catalog-only `ready` mode. The shared manifest verifies 46 columns, UUID PKs, required validated constraints/FKs, known compatible Hibernate constraints, 14 named indexes plus valid PK/UNIQUE backing indexes, five guard-function bodies/security metadata and eight trigger bindings.
4. Check trigger table/function, events, BEFORE/AFTER, row/statement scope, deferred constraint attributes, absent arguments/column filters/WHEN/transition tables, and ordinary-origin firing mode O or A. Disabled and replica-only R fail. Unexpected noninternal Governance triggers also fail rather than being replaced or ignored.
5. Require RLS enabled, FORCE off, no policies, intended backend SQL access with RLS inactive, and no PUBLIC/browser effective table, column or function privileges. Browser checks cover automatic inheritance and roles reachable through SET ROLE, including INHERIT-false memberships.

The source MD5 is a drift comparator, not a cryptographic trust boundary against a database owner or superuser. Such actors can replace code/catalogs or disable guards. Readiness and writes are separate statements; metadata is not continuously locked against concurrent privileged DDL. Operational exclusion of concurrent DDL/role changes is required during maintenance. Runtime catalog-check overhead and production workload performance have not been benchmarked.

## Explicit migration behavior

`src/main/resources/db/knowledge-phase1b1.sql` is PostgreSQL 17 SQL, executed only by an explicitly approved operator. No startup migration framework or scheduler flag was introduced.

Existing Hibernate ddl-auto behavior is unchanged: it may create bare tables, but that alone does not satisfy Governance readiness or authorize a production schema change.

- Validate an existing lowercase schema identifier before replacing `__SCHEMA__`; do not accept arbitrary SQL fragments. Require schema USAGE/CREATE and same-role ownership of app_user, expert_profile and expert_status_audit. Verify integrated EXPERT RLS/account-check and exact guard prerequisites; do not repair EXPERT objects.
- Begin one transaction; acquire ACCESS SHARE on prerequisite tables and ACCESS EXCLUSIVE on already-present Governance tables. Fail closed for incompatible table owner/kind, partition/inheritance state, unknown policies/triggers, columns, nullability/types/collation/defaults, generated/identity semantics, PKs, constraints, indexes or function definitions.
- Add missing compatible Governance objects; install composite UNIQUE before dependent composite FKs. Validate compatible NOT VALID constraints against actual rows; preserve equivalent recognized generated names. Keep original DDL expressions rather than re-executing deparsed CHECK text, which can change its later deparse representation.
- Reject unrecognized constraints rather than dropping restrictive guards. Validate FK target/action/deferrability, positive versions/revision numbers and existing row preconditions; reject duplicates/orphans/incompatible owners or missing latest revision. No normalization, deletion or rewrite of existing application records occurs.
- Known bare-Hibernate layouts are supported and tested using actual Hibernate-created tables. Both @Version columns explicitly map NOT NULL. SQL-created zero defaults and compatible absent Hibernate defaults are accepted; arbitrary defaults are rejected. Unfamiliar equivalent representations conservatively require review.
- Enable RLS on the four Governance tables; remove direct PUBLIC/anon/authenticated Governance table/column/function rights. Validate effective privacy afterward. Inherited or SET ROLE access causes the entire transaction to fail; do not revoke global memberships or unrelated roles' grants to force success.
- Governance IDs are UUIDs assigned by the application: no identity sequence is required. Reject unexpected sequences owned by Governance columns without changing their ACLs. Existing account/EXPERT identity sequences and app_user grants are untouched.
- Require final ready state before COMMIT. Repeated execution preserves synthetic records, audit guards and compatible catalog state. A mismatch is not silently replaced.

Timeouts are transaction-local: lock 2 s, statement 30 s, idle-in-transaction 30 s, total transaction 120 s. Existing-table locks block readers/writers; constraint validation and nonconcurrent indexes can be expensive. Stop writers and reserve a maintenance window. These bounds may be too short for real data volume; an operator must approve a separately reviewed change rather than retry indefinitely or remove limits. Concurrent role/default-privilege changes must also be excluded.

Execute with an error-stopping PostgreSQL client and roll back/close the connection on any error; never continue to COMMIT an aborted script. Transactional DDL rollback was tested, including late inherited-privilege failure and lock timeout. A committed upgrade has no automatic down migration. Image rollback should retain Governance tables/history/privacy guards; destructive drops are not a rollback plan. Production backup/PITR coverage, restore rehearsal, row preconditions, maintenance timing, catalog drift and the actual JDBC identity remain UNKNOWN. They require separate approval/evidence before production execution.

The intended model is backend access as table owner, bypassing non-FORCE RLS while Java enforces application ownership. Offline verification uses a nonsuperuser/NOBYPASSRLS table owner. The actual production JDBC role was not queried or guessed. A nonowner/JDBC grant model, FORCE RLS or browser policies require a separate reviewed design; this candidate does not provision them. No public.app_user grant or Supabase exposure setting changes are authorized.

## Historical R1 offline verification — not fresh R2 results

Archived R1 run `full-verify-final-06`, finished 2026-10-20 12:56:15 +07:00: BUILD SUCCESS, including JAR creation and Spring Boot repackaging. Its historical XML contains **411 cases in 63 suites: 404 PASS, 0 FAIL, 0 ERROR, 7 SKIP**. These are R1 results only and are not counted as R2 execution. The R1 evidence is preserved under `r2/r1-baseline/`.

| Group | PASS | FAIL / ERROR | SKIP |
| --- | ---: | ---: | ---: |
| GovernanceMigrationTest | 37 | 0 | 0 |
| GovernanceValidationTest | 6 | 0 | 0 |
| KnowledgeDraftIntegrationTest, including K01–K09 | 17 | 0 | 0 |
| KnowledgeHibernateMigrationTest | 1 | 0 | 0 |
| Existing Auth package | 39 | 0 | 0 |
| Existing EXPERT migration/Hibernate/API suites | 31 | 0 | 1 |
| Other existing suites, including IoT, alerts, agent, app startup and isolation guards | 273 | 0 | 6 |
| Total | 404 | 0 | 7 |

The seven skips are the explicitly gated AgentToolDiagnosticsLiveTest (1), HardAlertRuleEngineLiveTest (1), IotLabLiveTest (1), IotLabRecoveryLiveTest (1), IotLabTimeWindowDiagnosticLiveTest (2), and EXPERT browser/Vite evidence (1). No Governance case was skipped. The skips do not establish provider, production, or frontend acceptance. TestDatabaseGuardTest (3) and the isolated IotLabDatabaseIntegrationTest (18) passed.

Environment: cached `postgres:17`, PostgreSQL 17.11 Debian on Linux x86_64; Java 17.0.12; existing Maven dependencies, offline `mvn -o -Dtest=* verify`. No dependency/image installation. Prior production evidence mentioned PostgreSQL 17.6: same major was exercised, exact production minor was not. The dedicated container `duricare-gov001-postgres-20261020` binds only `127.0.0.1:57439`, database `duricare_gov001_test`, tmpfs data directory, task label GOV-001 and no persistent/shared volume. Synthetic `gov001_owner` is NOSUPERUSER/NOBYPASSRLS; CREATEROLE is fixture-only for negative membership tests. Browser roles are synthetic NOLOGIN roles.

For R1, metadata-only inspection confirmed no temporary test schemas or temporary inherited-privilege roles remained, then only the GOV-001 container was stopped. Its tmpfs data is disposable. Those historical image/container records are archived in `r2/r1-baseline/lab-prestop.json` and `lab-final.json`. Fresh R2 cleanup and container state are recorded separately in `r2/lab-prestop.json` and `r2/lab-final.json`; other containers were not started, stopped or modified.

The existing TestDatabaseGuard/IsolatedDatabaseTest remain unchanged and reject a shared development datasource before fixture connections. No .env, real account, production connection, SSH, Supabase or authenticated production API was used. Providers/transports are mocked; source-declared live environment gates are explicitly disabled. Scheduled test work is delayed through existing guard-supported properties. Loopback HTTP tests use generated synthetic identities and JWTs; response evidence omits request authorization headers/passwords.

Named acceptance/security evidence:

| Coverage | Tests / expected result |
| --- | --- |
| K01–K09 | KnowledgeDraftIntegrationTest.K01 through K09: atomic DRAFT creation, status/ownership/ADMIN restrictions, validation/rollback, one concurrent winner, server fields, pagination scope |
| Chunk/version/audit integrity | successfulSaveRetainsLogicalIdsAssignsNewOnesAndCannotResurrectDeletedChunk; explicitSqlGuardsAuditSnapshotOwnerAndSameSourceLatest; K06/K07 |
| Missing/disabled identity and suspension race | disabledAndMissingProfilesFailClosedWithoutSavingDrafts; concurrentSuspensionAndDraftSaveSerializeWithoutStaleVerifiedAuthority; blockedProfileTransitionUsesExistingExpertGuardWithoutAccountLockDeadlock; K02 |
| Request cap/readiness isolation | bodyLimitRejectsOversizeBeforeParsingAndLeavesNoRows; missingExplicitSchemaProtectionsFailClosedWithoutBreakingExpertProfileApi |
| Real Hibernate-first compatibility | KnowledgeHibernateMigrationTest.bareHibernateRequiresExplicitUpgradeAndThenPassesTheSameReadinessContract |
| Partial schemas/constraints/indexes | GovernanceMigrationTest covers incompatible columns/default/PK/extra column, unexpected identity sequence, NOT VALID validation/orphan rollback, wrong/restrictive constraints, conflicting and actually invalid indexes |
| Trigger/function correctness | All eight guards disabled/replica-only, ALWAYS accepted, wrong table/function/event/timing/scope, missing guard repair, changed verifier/guard, unreviewed trigger and changed/missing EXPERT prerequisite |
| Privacy/owner model | Direct/PUBLIC column/table/function repair; inherited table/column/function atomic rejection; SET ROLE without inheritance rejection; unexpected policy/FORCE/owner rejection |
| Repeat and locking | repeatPreservesSyntheticDataCorePrivilegesAndOwnerAccess; conflictingMigrationLockFailsWithinBoundAndLeavesCatalogUnchanged |
| Integrated regression | Existing Auth, ADMIN/OWNER farm scoping, EXPERT API/migration/Hibernate, IoT, alerts, agent and test-isolation suites; actual final counts below/in evidence |

Earlier this-task failures are retained as debugging history, never added to passing totals: deparsed-CHECK DDL equivalence, missing synthetic MQTT/server-port settings, Hibernate-generated equivalent constraints and composite-UNIQUE install ordering were corrected. An interrupted full run was incomplete. A later run failed when Docker Desktop had stopped during the conversation pause; the task-owned tmpfs database was recreated after identity checks. Strict rejection of unknown triggers invalidated the old K06 extra-trigger fixture; K06 now uses a repository spy to inject position 20 after DTO validation, causing the real PostgreSQL CHECK to fail after source/revision writes and during replacement of existing chunks; it counts both actual SQLState 23514 failures. The spy delegates to the original Spring Data proxy. The complete run then exposed the genuine suspension/save deadlock documented above; it was fixed in Governance's account-lock mode and given deterministic coverage. Those failures are not hidden as passes. The final run uses fresh JUnit reports; its build result and individual test cases are the sole current totals.

## Preservation, evidence and remaining gates

Original backend verification: feature/expert-role HEAD unchanged, 35 staged files, three unstaged instruction edits and six untracked templates unchanged. Its index SHA-256 remains `1773c2902115d99e34fecb3c737e9c21e07e7df7975f96ab788b323799ac0c47`; all 909 nonignored files match the preflight aggregate digest `eaa91308f87e9bf608d4628635222fa27d84f6634bb60731719e2d2eec166881`.

Shared docs verification: original checkout/branch/status unchanged, index SHA-256 `d2dac715b17e25a7b942b204161d5d01345407399db3e285888b2ba55e8c01e7`; all 26 nonignored files match preflight digest `2a4208e0136da13d8a1f6a2806e30c52b28a1fe7d5598447d05d4647be8534ec`. Protected 73dc/ebc8 contents were not accessed, reused or modified. Only the authorized new task branch/worktree was provisioned; no index staging, commit, fetch, push or remote operation occurred.

Local evidence package: `E:/CTU/LuanVan/worktrees/gov-001/DuriCare/target/gov-001/` contains refreshed R2 candidate.patch, included-files.json, tests.json/test-summary.json, review-verification.json and r2-full-01.log. `r2/` contains R1 archives, preflight/preservation evidence, final JUnit XML, per-scenario rejection evidence, changed-from-R1 inventory/diff, the finding-closure matrix, canonical EXPERT metadata and R2 lab/final-Git evidence. Raw generated evidence and runner/tool scripts are excluded from the 29-file candidate; retain this folder for review, since ignored output is not preserved by a future Git commit. Candidate SHA-256 is recorded outside this report to avoid self-reference.

Thesis evidence proposal (no shared thesis edit performed): record GOV-001 as isolated backend implementation/evidence, citing approved docs revision, unchanged v1.1 contract hash, K01–K09, current final test summary, migration-negative cases and preservation hashes. Keep 2026-10-18 historical reports distinct. Do not describe this candidate as merged, deployed, production-migrated or human-accepted.

| Remaining risk / severity | Dependency, stopping condition and next action |
| --- | --- |
| Production JDBC/catalog/data unknown — HIGH release blocker | Human-approved sanitized identity/catalog/data preflight and restore evidence; stop production migration on owner/RLS/prerequisite mismatch or unsupported partial objects; no guessed grants |
| Maintenance locks and data volume — HIGH operational risk | Approved stop-writer window and representative synthetic scale rehearsal; stop on timeout, duplicates/orphans or concurrent DDL/role changes; transaction rollback/close on error |
| Privileged database actors — trusted boundary | Owner/superuser can bypass RLS/guards; restrict operational identities outside this task; MD5 readiness cannot attest a hostile DBA |
| Existing app_user privileges — separate security follow-up | No grant or Data API change in this candidate; do not imply Governance privacy resolves unrelated account exposure |
| Unknown production minor/extension/catalog variants — MEDIUM | Test exact approved target version/catalog structure before maintenance; unknown constraint/function representations fail for review |
| Frontend and end-user acceptance — UNVERIFIED | Antigravity integration evidence and human acceptance required; preserve six-API contract |
| Local runtime interrupted — evidence limitation | Use the final successful complete run only; historical/incomplete runs cannot establish readiness |

R2 recommendation: READY FOR ARCHITECTURE RE-REVIEW, with both P2 findings closed by fresh offline evidence. This is not architecture acceptance, Git integration or production acceptance. Next gate: ChatGPT Planner reviews the exact revised candidate diff, the R1-to-R2 corrective delta, migration compatibility/privacy assumptions and current evidence. The human may then separately authorize staging/commit/push of a frozen diff. PR creation/merge remains manual. Production identity verification, rehearsal/backup approval, maintenance/migration execution, authenticated verification and final release acceptance each require their own human authorization. No production operation is approved by this implementation report.
