# Thesis follow-up — OWNER-001

Sanitized candidate record, 18 November 2026. Canonical docs/thesis checkout is not edited here. Integrate this delta only in an approved docs workspace after backend review; do not present uncommitted code as merged/deployed.

## FEATURE_LOG candidate entry

**F-OWNER-001 — Administrative OWNER account lifecycle.** Requirement: manage farm-scoped OWNER accounts before implementing the visual farm-management UI. Existing source had app_user role/farm/enabled checks and Expert administration, but no OWNER administration endpoints. Simply toggling enabled would allow a still-valid old access JWT to return after re-enable.

Implemented candidate: five ADMIN-only endpoints for paged list/create/detail/status/audit; fixed OWNER role and existing-Farm binding; BCrypt and redacted DTOs; expected-version checks and transactional audit. An additive OWNER epoch prevents pre-disable sessions from reviving after unlock; login/refresh/status serialization handles concurrent issuance. Account metadata/history/role/Farm scope and existing knowledge/IoT behavior are preserved within the named implementation scope.

Database impact: explicit new owner_auth_version column and append-only audit table with FKs/checks/index/RLS. Default schema generation remains forbidden. Existing rows bridge at epoch 0; legacy JWT without the claim is allowed only at epoch 0. No account removal, Farm transfer or password reset is implemented.

Challenges/results must cite the final named result file: isolated PostgreSQL concurrency and rollback, wrong-role/anonymous denial, stale forms, legacy/malformed JWT, audit failure atomicity, catalog/RLS/privilege drift, CRLF equivalence and JPA validation before/after expansion. Initial failed attempts are retained; do not replace them with final PASS totals or count overlapping focused/broad runs as separate datasets.

Status: Implemented candidate; Tested only as recorded in final report. Integration/production migration/actual-image rollout and old-image security rollback are NOT RUN. No performance, usability, representative user-study or comprehensive security certification claim. A prior image that ignores epoch is explicitly unsafe to treat as a transparent auth rollback.

## Stable evidence mapping

| ID | Evidence |
| --- | --- |
| EVD-OWNER-01 | Human-approved OWNER-001 proposal/manifest and pinned backend/docs baseline; source before-state; worktree approval. |
| EVD-OWNER-02 | API/role/validation named results and safe response assertions. |
| EVD-OWNER-03 | Access/refresh epoch and row-lock race tests with actual PostgreSQL; atomic audit-failure rollback. |
| EVD-OWNER-04 | Explicit migration preservation, guard/drift/privilege and pre/post JPA startup evidence. |
| EVD-OWNER-05 | Exact candidate diff/changed-file/source hashes and preserved original index/workspaces. |

Candidate base `76ce8bde2b39550d1f17886c3b69d70a3cbe7e87`; branch `be/OWNER-001-account-management`; shared context `69a5db9bcf0e7e284387b12b1e3afd58a560222b`. Commit/PR/deployment references remain absent until they actually exist and are verified. Do not add placeholder dates or fabricated links.

## Docs integration targets

CURRENT_STATUS: separate Implemented/Tested/NotDeployed and remaining migration/auth-rollback gates. API_CONTRACT/API_SCHEMAS: the five actual endpoints/records and error/role contracts from OwnerDtos/Controller. DATABASE/SECURITY/BACKEND_GUIDE: epoch, row locks, audit, explicit expansion and legacy compatibility limits. FRONTEND_GUIDE: future ADMIN UI uses the approved OWNER contract, immutable Farm/email/role and reason/version status requests; no extra OWNER Zone permission is implied. thesis/FEATURE_LOG, DESIGN_DECISIONS, TEST_RESULTS, PROJECT_CHRONOLOGY and evidence/README: link EVD-OWNER01–05 plus the exact final test/patch records, without private fixture credentials.

## Final measured candidate evidence

1402 PASS / 0 FAIL / 0 ERROR / 8 SKIP across the disjoint final offline partitions. Focused: 94 PASS, overlapping coverage. OWNER-specific PostgreSQL-backed cases: 65; actual loopback HTTP receipt sequence retained. Offline JAR package PASS. See OWNER-001-IMPLEMENTATION-REPORT.md and the exact review packet at E:/CTU/LuanVan/verification/owner-001-implementation-20261118. Live/real-target/image rollback remains NOT RUN. These are implementation-candidate facts, not a production completion entry.
