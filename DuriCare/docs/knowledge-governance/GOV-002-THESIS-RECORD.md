# GOV-002 thesis traceability — local review candidate

<!-- GOV-NEXT-SYNC-20261029 -->

## Latest FE remediation and next-phase reconciliation — 2026-10-29

The latest R8.6 candidate passed independent local/mock review with no remaining blocking finding in the reviewed scope. Its exact tested sources are now committed on the remote task branch at `a2386d1c4f9df95e2f795aa8803745f98a28d092` (MCP verified); FE main remains `de1fec81d7e8a59a57762a48220cc8de37ca1caa`. Merge/deployed R8.6 acceptance is not established. Earlier integrated FE/main deployment and this remediation are separate milestones.

The earlier open-FE/no-manual-evidence statements in this document are historical. Latest scoped manual/mock results and limits are centralized in [deployment status](GOV-002-DEPLOYMENT-STATUS-2026-10-29.md).

See the local shared packet `DOCS_ROOT/KNOWLEDGE-NEXT-PHASES-2026-10-29.md` and `DOCS_ROOT/thesis/evidence/GOV-002/2026-10-29-R86-CLOSURE.md`. These new docs are local/unpublished; approved DOCS_REVISION remains 3903e3a3. No new contract approval or release permission.


## Integration and human deployment confirmation — 2026-10-29

The backend candidate is integrated through PR #17 at main
`b80d5ccf77dbdb4692b35730ff19b3bcbd353181`; FE-GOV-002 through PR #6 at main
`de1fec81d7e8a59a57762a48220cc8de37ca1caa`. The human reports GOV-ID-001 and
FE-GOV-002 deployed. See [deployment status](GOV-002-DEPLOYMENT-STATUS-2026-10-29.md),
evidence **EVD-GOV-RELEASE-20261029-01**, for dated chronology, the separate
test-project migration, historical test totals and two open FE P2 findings.
The unavailable Git/release statements below describe their original snapshot.
No new application tests, independent runtime acceptance or RAG publication are
claimed. The dirty shared thesis checkout was preserved; sync text is prepared
for a later reviewed documentation revision.

Date: 2026-10-27, Asia/Bangkok. Owner: CODEX_BE. Task authority: HUMAN's GOV-002 Complete Expert Knowledge Review Workflow attachment a6ebd456-cddd-45d4-ac3b-384ee5bfe8ee. Issue: NOT CREATED/NOT VERIFIED for GOV-002; do not reuse GOV-001 Issue #11 as a new task identity. Branch be/GOV-002-review-workflow, fixed baseline d986b69a47c79c460a1739649223eaaed94f0c79. Implementation commit/PR/merge: NOT AVAILABLE; this task does not stage, commit, push, create PRs, merge or update board status.

Requirement/motivation: complete the approved Governance v1.1 backend from existing DRAFT authoring through immutable submission, withdrawal, subsequent revisions, reviewer coordination and professional decisions. Initial main includes GOV-001, EXPERT and IOT-004; submission/assignment/decision endpoints were absent. The functional contract is byte-identical under LF normalization to GOV-001's approved ab6e8271cee5dd4100e69eb69cb58d8712c226889b20596a09aee30591a045be. Shared approved task-context docs revision 3903e3a3adc3e5a7dd74583012bdda32c618b995 is recorded separately from observed repository mains in GOV-002-task-baseline.json.

Implemented: submission validation and server actor/time/policy; immutable metadata/chunks; terminal-only sequential revision cloning retaining logical chunk IDs; administrator candidate/queue/assign/reassign APIs; scoped reviewer queues/snapshots and revocation; APPROVED/CHANGES_REQUESTED/REJECTED validation and atomic state/decision/audit persistence. PostgreSQL adds two UUID tables, SQL-owned uniqueness/FKs, immutable/deferred integrity guards, read-only readiness verification, RLS/privacy and explicit operator migration/preflight. No publication, Qdrant/embedding, LLM decisions, automatic URL fetching, file transfer, frontend, RAG ranking, IoT policy or farm-scoping change.

Decisions: reuse v1.1, CurrentUserContext, existing ExpertAuthorization, DTO/error/body-limit rules and original GOV-001 snapshot/audit guards. Reassignment uses the exact approved revision-version/activeAssignmentId request; no unapproved request field. Retain account SHARE/profile WRITE integration with fresh status refresh, deterministic account/profile/source/revision/assignment lock order and no provider calls inside transactions. Preserve validate/never startup and the global automatic-DDL guard; explicit migration must precede deployment even with source-identity flags disabled.

Challenges/evidence: actual enabled/verified reviewer checks must serialize with integrated profile-first suspension and account disabling; controlled lock tests, competing mutations and injected audit failure compare HTTP state with the disposable DB. Exact schema-body/constraint/index/trigger drift must fail rather than repair silently. An external IDE formatting operation altered 175 task-worktree files and broke SQL operators; all were snapshotted, HUMAN explicitly authorized restoration, 146 unrelated tracked files were restored from the pinned base and task SQL guard definitions/operators recovered. No protected checkout was used for cleanup. Corrective attempts remain in the evidence ledger and are not passed counts.

Verification: actual final outcomes and named suites are in GOV-002-IMPLEMENTATION-REPORT.md, GOV-002-K01-K46-EVIDENCE.md and target/gov-002/test-results.json. Package counts are overlapping checkpoints, not summed. Synthetic TEST fixtures and mocked external transports only; no agronomic quality or real reviewer/source authority is inferred from simulated Tier B approvals. HTTP evidence contains synthetic DTOs and DB assertions, no credentials. Existing seven live/browser opt-in gates remain excluded/skipped as declared; frontend K39–K44 and production verification/backup/restore/rollback remain NOT RUN.

Evidence IDs: EVD-GOV-002-01 baseline/contract hashes; -02 Package A checkpoint; -03 Package B; -04 Package C; -05 strict migration/startup/preflight checks; -06 complete offline suite/package; -07 HTTP/DB integrity comparisons; -08 exact diff/hash/protected-workspace verification; -09 HUMAN-authorized formatter recovery snapshot. Retain target/gov-002 independently before any future cleanup; ignored evidence is not carried by a source commit. Earlier GOV-001/IOT-004 test totals are historical and are not claimed as fresh GOV-002 evidence.

State: scope Planned/authorized, backend Implemented, accepted local checks Tested/Verified only as recorded in the final report; HUMAN code acceptance, frontend integration, Git publication and production release remain Unresolved. APPROVED is professional review under DURI-1B-v1, not PUBLISHED or scientifically validated. No shared dirty thesis/documentation checkout was edited. Academic conclusions require human review.

Final hardening: three regressions reproduced missing SET ROLE-only/indirect function/MAINTAIN privilege checks; the verified fix conservatively inspects reachable browser roles without silently revoking parent grants. Final run final-offline-03: 722 selected, 715 PASS, 0 FAIL, 0 ERROR, 7 SKIP; 278 PostgreSQL cases. Fixture cleanup left zero test schemas and stopped only the owned container, retaining volumes. Protection comparison records an outside-task IOT-004 SQL rendering change and an original raw-index hash change; staged contents/modes and 41 entries remain identical. No protected file/index was repaired or overwritten.
