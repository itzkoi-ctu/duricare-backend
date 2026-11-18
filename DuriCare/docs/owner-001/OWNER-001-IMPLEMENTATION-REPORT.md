# OWNER-001 IMPLEMENTATION READY FOR HUMAN REVIEW

18 November 2026. This is an uncommitted backend candidate. No stage, commit, push, PR, real migration, provider operation or deployment was performed.

## Approved scope and baseline

HUMAN approved “Duyệt MVP và worktree riêng” in reply to the identified OWNER-001 proposal/worktree question. Frozen contract manifest SHA256: `7d50034f4cb429ee97cd6b30c76458ecf7336a63eebc38b9445214dd1cb51da2`; all 13 frozen inputs verified unchanged. The pre-approval files retain their historical NOT_GRANTED marker; `APPROVAL-AND-BASELINE.json` records the later human reply rather than rewriting them.

- Backend base/main: `76ce8bde2b39550d1f17886c3b69d70a3cbe7e87`.
- Approved shared docs context: `69a5db9bcf0e7e284387b12b1e3afd58a560222b`.
- Frontend reference from initial discovery: `a78a8fa23a53eece5bd4e4ce4aea3f690437d9dc`.
- Final GitHub MCP backend/docs main check matched the pinned revisions; no automatic rebase/pull.
- Worktree: `C:/Users/default.LAPTOP-9T9UMS3I/.codex/worktrees/owner-001-account-management/duricare-backend`; branch `be/OWNER-001-account-management`.

The app provisioned this clean managed worktree following the explicit worktree approval. The original backend checkout was not reused. The farm/Zone visualization and MQTT editing idea remains a separate proposal; no new OWNER Zone permissions are granted.

## Actual implementation

Five ADMIN-only endpoints implement paged list, create, detail, enabled-status changes and event history. See [README.md](README.md) for exact DTOs, parameters, errors and role semantics.

- Fixed OWNER role and one existing Farm; immutable email/role/Farm through this API. No deletion, transfer, reset, public registration, invented profile fields or email delivery.
- Normalized/validated email, BCrypt initial password with both character and UTF-8-byte limits. Creation responses/errors/log-friendly DTO stringification omit credentials. Database uniqueness resolves simultaneous creates.
- Current enabled ADMIN is checked in the service as well as the HTTP security chain/controller. Non-ADMIN authorization precedes body parsing. Wrong-role target IDs are 404. Existing Farm/Zone authorization remains intact.
- Row lock plus expected version for state transitions; stale 409, no-op does not create an event/version. Immutable CREATE/ENABLE/DISABLE audit records commit atomically with state/epoch/refresh revocation; failure rolls everything back.
- OWNER JWT epoch checks prevent old access sessions from reviving after re-enable. Missing legacy claim is allowed only at epoch 0. Malformed/stale values fail. ADMIN/EXPERT JWT shape is preserved. Login resolves the ID before acquiring/loading the user lock and shares serialization with refresh/status. Already-authorized in-flight requests are not forcibly cancelled.

## Database and compatibility

Explicit template: `DuriCare/src/main/resources/db/owner-expand.sql`. Additive column `app_user.owner_auth_version BIGINT NOT NULL DEFAULT 0 CHECK >=0`; new append-only `owner_account_audit` with identity PK, two non-cascading account/actor FKs, constrained transitions, reason/time/version and owner/time/id index. RLS/no browser policies; direct PUBLIC/anon/authenticated grants removed, inherited/column access rejected. Update/delete/truncate guards preserve audit.

Preflight requires the existing app_user owner and normalized/non-duplicate historical emails. Existing values/IDs/password hashes/role/Farm/enabled/time are preserved in fixtures; no historical normalization or fabricated CREATE audit. Old SQL inserts omitting epoch retain default 0. Repeated expansion/postcheck and catalog-drift refusals are tested.

Owner readiness is read-only. Missing expansion refuses JPA startup, including when the feature is unused; explicit expansion is required before the new image. Hibernate validate / SQL initialization never and existing early DDL blockers are preserved. No YAML, dependency, deployment, CI/CD or existing verifier SQL/fingerprint was changed; 26 tracked historical DB resources match baseline. CRLF/outer-whitespace normalization applies to the new immutable-body comparison. Explicit timestamp precision 6 and PostgreSQL default microseconds are equivalent; lower precision is refused.

**Rollback gate:** an old auth image ignores epoch and can revive old sessions after re-enable. Additive SQL compatibility is not secure old-image rollback acceptance. Coordinate every auth writer/reader, retain the column/history, and separately rehearse the actual image/target and session invalidation strategy. Never reset epochs to 0 or use Hibernate update to bypass startup.

## Final measured checks

| Run | PASS | FAIL | ERROR | SKIP |
| --- | ---: | ---: | ---: | ---: |
| `focused-source-final` | 94 | 0 | 0 | 0 |
| `import-source-final` | 128 | 0 | 0 | 0 |
| `weather-source-final-02` | 57 | 0 | 0 | 0 |
| `broad-source-final` | 1217 | 0 | 0 | 8 |

The Import, Weather-integration and broad runs are disjoint class partitions: **1402 PASS / 0 FAIL / 0 ERROR / 8 SKIP**, 1410 cases. Focused overlaps the broad partition and is not added. Named cases and XML hashes: `NAMED-TEST-RESULTS.md`, `named-test-cases.csv`, `named-suites.csv`, `test-results.json` in the review packet.

OWNER-specific: 38 integration/security/concurrency cases, 26 migration/readiness cases and one actual loopback HTTP sequence (65 PostgreSQL-backed cases). Focused total 94 also includes existing Auth/Farm/Expert checks. The retained restricted-role HTTP receipts cover create/login/403 ADMIN API denial/disable/401 old token and disabled login/re-enable/401 old token/fresh login/detail/version 2/three audit events. JVM/Tomcat ran locally; browser/live UI was not exercised.

Offline Maven package PASS; runnable JAR includes OWNER service/readiness/SQL entries (see `package-check.json`). It was not deployed or started as a release container image.

### Exact SKIP

- `ctu.project.DuriCare.expert.ExpertPhase1AIntegrationTest#browserEvidenceUsesRealPilotAccountsWhenExplicitlyEnabled` — org.opentest4j.TestAbortedException: Assumption failed: Set EXPERT_BROWSER_VERIFY=true with Vite localhost:5176 for real browser evidence
- `ctu.project.DuriCare.knowledge.governance.PublicationDisposableQdrantTest#unsupportedCollectionShapesRejectBothAdapters(String)[1]` — org.opentest4j.TestAbortedException: Assumption failed: Explicit disposable Qdrant fixture not configured
- `ctu.project.DuriCare.knowledge.governance.PublicationDisposableQdrantTest#unsupportedCollectionShapesRejectBothAdapters(String)[2]` — org.opentest4j.TestAbortedException: Assumption failed: Explicit disposable Qdrant fixture not configured
- `ctu.project.DuriCare.knowledge.governance.PublicationDisposableQdrantTest#unsupportedCollectionShapesRejectBothAdapters(String)[3]` — org.opentest4j.TestAbortedException: Assumption failed: Explicit disposable Qdrant fixture not configured
- `ctu.project.DuriCare.knowledge.governance.PublicationDisposableQdrantTest#unsupportedCollectionShapesRejectBothAdapters(String)[4]` — org.opentest4j.TestAbortedException: Assumption failed: Explicit disposable Qdrant fixture not configured
- `ctu.project.DuriCare.knowledge.governance.PublicationDisposableQdrantTest#nativeLifecycleAndQueryPreserveOtherNamespacesAndLegacy` — org.opentest4j.TestAbortedException: Assumption failed: Explicit disposable Qdrant fixture not configured
- `ctu.project.DuriCare.knowledge.governance.PublicationDisposableQdrantTest#foreignMalformedPayloadCannotPassWorkerReadback` — org.opentest4j.TestAbortedException: Assumption failed: Explicit disposable Qdrant fixture not configured
- `ctu.project.DuriCare.knowledge.governance.PublicationMigrationTest#capturePristineDisposableCatalogOnlyWhenExplicitlyRequested` — System property [publication.capture-catalog] does not exist

### NOT RUN

Production/restored-target migration; real image rollout/old-auth rollback; live ADMIN/OWNER and frontend/browser acceptance; real provider/IoTLab/MQTT/Telegram/LLM; load/UX/security certification. The explicit ImportSchemaCapture regeneration helper is outside the normal regression selection. No live correctness or zero-data-loss claim is inferred from fixture PASS.

### Historical FAIL and corrections

All earlier logs/XML remain in `verification/owner-001-contract-20261118/runs`; `run-history.json` separates them from final results. Early focused failures exposed test compile imports, body-authorization ordering, CRLF/outer-whitespace handling, timestamp precision and startup assertion wording; each was corrected and rerun. Earlier broad failures included missing fake normal datasource placeholders, wrong database/role/browser-role setup, an overly broad trigger count, deliberate capture helper inclusion and the blank default context schema. The first Weather partition lacked CREATE-schema permission for its owner fixture. No expectation was weakened to grant runtime superpowers or accept automatic DDL.

Evidence-attribution correction: the initial two-second XML-copy tolerance carried 26 OWNER cases into the Import artifact directory and 9 Weather cases into the broad directory. Raw files were retained. Final aggregation selects only suites named in that run's Maven log and independently matches its final aggregate totals; partitions have no class overlap (`xml-attribution.json`). The earlier intermediate Import count154 was corrected to128, not treated as additional coverage. Log bytes remain unchanged; Windows console encoding is decoded only for ASCII test-summary matching.

Test fixture changes are limited to scalar-login mocks, explicit OWNER expansion in the current model fixtures, reuse of a guarded prepared schema for the default context smoke, exact three named EXPERT triggers, and LF canonicalization when the Import HTTP fixture reads reviewed SQL. The EXPERT expected count remains 3; original governance/catalog resources remain unchanged.

## Fixture isolation and retention

OWNER-focused and Import use `owner001_test` with no SUPERUSER/CREATEDB/CREATEROLE/BYPASSRLS. Legacy broad migration tests need a separate `owner001_migration` with CREATEROLE, but no SUPERUSER/CREATEDB/BYPASSRLS. Weather runs in a separate container with its existing runtime/owner/legacy-role test model; its deliberately elevated legacy postgres role is confined there. Bootstrap permissions are test administration, not runtime acceptance.

- `owner-001-pg-b47571d96b`: exited; duricare_owner001_test: 20 schemas / 550 tables retained / 0 other clients, knowledge_import_test: 7 schemas / 211 tables retained / 0 other clients, duricare_owner001_broad_test: 1 schemas / 33 tables retained / 0 other clients. Volume retained.
- `owner-001-weather-c6c17e2fea`: exited; weather_history_test: 60 schemas / 711 tables retained / 0 other clients. Volume retained.

Both task-owned containers stopped; volumes/history retained. Other containers were not stopped or reused. Test-generated tracked verification outputs were archived then restored only for the named files; their two generated untracked HTTP evidence files were archived/removed from the candidate. No broad clean/reset/stash was used. See `generated-artifact-restoration.json` and `fixture-final-check.json`. Private random fixture credential files are not in the candidate or delivery seal.

## Exact candidate and workspace protection

**30 files**. `candidate.patch` contains tracked and new files; `changed-files.json` records raw/LF/base SHA256. `candidate-checks.json` records git diff --check, whitespace/apply/reverse and LF reconstruction plus 594 raw tested-input hashes. Full source is bound to the test inputs; docs changes are listed separately in the complete candidate. Do not confuse LF reconstruction with an untested raw-line-ending rewrite.

The first reconstruction attempt was LF-equivalent but failed a raw-byte comparison because global core.autocrlf converted its output to CRLF. That directory/evidence was retained. The passing check uses a separate directory and per-command core.autocrlf=false only for reconstruction; source/config/index were not rewritten. The three archived legacy outputs were restored using HEAD's checkout filters, including their original CRLF, so Git status and the candidate manifest agree.

Original branch `feature/expert-role`: **41 staged entries**, index-diff SHA256 `9b6792890c3a7820667852e85a204f30ea69603af2e794abae1bc43b5890f4bb`, matching baseline; full status hash also matches. Task index is 0 and HEAD remains the pinned base. No FE or dirty docs checkout was edited; worktree inventory was read only. No claim is made that another agent's concurrent work was frozen.

- `DuriCare/docs/owner-001/OWNER-001-IMPLEMENTATION-REPORT.md`
- `DuriCare/docs/owner-001/README.md`
- `DuriCare/docs/owner-001/SHARED-TASK.json`
- `DuriCare/docs/owner-001/THESIS-FOLLOW-UP.md`
- `DuriCare/src/main/java/ctu/project/DuriCare/auth/AuthService.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/auth/JwtAuthenticationFilter.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/auth/JwtService.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/auth/RefreshTokenRepository.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/auth/SecurityConfig.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/auth/User.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/auth/UserRepository.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/owner/AdminOwnerController.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/owner/IOwnerService.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/owner/OwnerAccountAudit.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/owner/OwnerAccountAuditRepository.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/owner/OwnerDtos.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/owner/OwnerExceptionHandler.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/owner/OwnerSchemaCheck.java`
- `DuriCare/src/main/java/ctu/project/DuriCare/owner/OwnerService.java`
- `DuriCare/src/main/resources/db/owner-expand.sql`
- `DuriCare/src/test/java/ctu/project/DuriCare/DuriCareApplicationTests.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/auth/AuthEndpointsTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/auth/RefreshTokenRotationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/expert/ExpertHibernateMigrationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/GovernanceHttpFixture.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/knowledge/governance/ImportHttpIntegrationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/owner/OwnerHttpSmokeTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/owner/OwnerIntegrationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/owner/OwnerMigrationTest.java`
- `DuriCare/src/test/java/ctu/project/DuriCare/testing/HistoricalJpaFixture.java`

## Documentation and next gates

Backend docs contain the actual API/session/migration/rollback contract, shared task record and [THESIS-FOLLOW-UP.md](THESIS-FOLLOW-UP.md), with EVD-OWNER-01..05 mapping. Canonical shared docs/thesis are not edited or presented as synchronized/merged. Their prepared follow-up identifies CURRENT_STATUS/API/DATABASE/SECURITY/FRONTEND_GUIDE and thesis FEATURE_LOG/DESIGN_DECISIONS/TEST_RESULTS/CHRONOLOGY/evidence targets.

1. HUMAN review exact diff and named results; independent security/migration review before release.
2. Separate permission for stage/commit/push. Recommended cohesive commit: `feat(owner): administer farm-bound accounts and invalidate stale OWNER sessions`, including schema/auth/API/tests/docs together. HUMAN creates/merges the PR.
3. Restored-target rehearsal and explicit expansion approval before image startup; verify target PostgreSQL/catalog, normalized emails, runtime role/RLS and all auth writers.
4. Actual image/rollback/live ADMIN-OWNER acceptance, then frontend OWNER management against this contract. No automatic deployment follows this report.
5. Farm visual layout/Zone/MQTT configuration gets its own approved data/permission/routing/history contract; it is not part of OWNER-001.
