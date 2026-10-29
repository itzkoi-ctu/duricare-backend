# GOV-002 frontend handoff — Governance Contract v1.1

<!-- GOV-NEXT-SYNC-20261029 -->

## Latest FE remediation and next-phase reconciliation — 2026-10-29

The latest R8.6 candidate passed independent local/mock review with no remaining blocking finding in the reviewed scope. Its exact tested sources are now committed on the remote task branch at `a2386d1c4f9df95e2f795aa8803745f98a28d092` (MCP verified); FE main remains `de1fec81d7e8a59a57762a48220cc8de37ca1caa`. Merge/deployed R8.6 acceptance is not established. Earlier integrated FE/main deployment and this remediation are separate milestones.

The earlier open-FE/no-manual-evidence statements in this document are historical. Latest scoped manual/mock results and limits are centralized in [deployment status](GOV-002-DEPLOYMENT-STATUS-2026-10-29.md).

See the local shared packet `DOCS_ROOT/KNOWLEDGE-NEXT-PHASES-2026-10-29.md` and `DOCS_ROOT/thesis/evidence/GOV-002/2026-10-29-R86-CLOSURE.md`. These new docs are local/unpublished; approved DOCS_REVISION remains 3903e3a3. No new contract approval or release permission.


## Integration/deployment handoff update — 2026-10-29

BE PR #17 and FE PR #6 are merged; GOV-ID-001 and FE-GOV-002 are deployed per
human confirmation. [The current status record](GOV-002-DEPLOYMENT-STATUS-2026-10-29.md)
supersedes the original local-only availability statements below. Contract v1.1
is unchanged. Real combined acceptance remains unverified by this update; the
two R8.2 delayed-callback failures remain an open FE P2 follow-up. Mock browser
passes and deployment confirmation do not close those findings or K39–K44.

## Backend implementation verification — 2026-10-28

GOV-ID-001 backend verified in this local candidate: focused 99 PASS; broad
739 selected / 732 PASS / 0 FAIL / 0 ERROR / 7 SKIP.
The pre-existing UserSummary id mapping was preserved. Fresh real loopback HTTP
login and /me for ADMIN, OWNER and EXPERT match persisted app_user IDs; refresh
is token-only. This does not establish frontend integration or remote deployment.
FE should consume user.id **only after verifying the real finalized response**
from its intended backend, compare it to ownerUserId, and fail safely when absent.
ID09/frontend ID11/K39–K44 remain NOT RUN here. No frontend files or task messages
changed. See [implementation report](GOV-ID-001-IMPLEMENTATION-REPORT.md) and
[named acceptance](GOV-002-IDENTITY-ACCEPTANCE.md). Original Governance v1.1 remains unchanged.

## Additive identity handoff — 2026-10-28

Read [GOV-ID-001 addendum](GOV-002-IDENTITY-ADDENDUM.md),
[ID01–ID12 acceptance](GOV-002-IDENTITY-ACCEPTANCE.md) and the
[identity FE handoff](GOV-002-IDENTITY-FRONTEND-HANDOFF.md) with this document.
The target contract adds only user.id to login and id to /me; refresh remains
token-only. FE must remove userId and SourceResponse isOwner/canManage/canSubmit
assumptions. Verify actual backend JSON before claiming integration.

An id mapping was already present locally when this documentation task started;
this observation is not fresh auth-test or deployment evidence. The workflow API
contract below is unchanged. Previous GOV-002 test totals do not certify the
identity delta. Backend tests and frontend integration must be reported separately.


Task: GOV-002, CODEX_BE; backend fixed base d986b69a47c79c460a1739649223eaaed94f0c79. Approved functional contract is phase-1b-contract.md, canonical LF SHA-256 ab6e8271cee5dd4100e69eb69cb58d8712c226889b20596a09aee30591a045be, unchanged from GOV-001 bfe8492917c10a441059e2f4562f6844c58b86b0. Shared documentation packet: 3903e3a3adc3e5a7dd74583012bdda32c618b995. Observed frontend main 2f9aaba9b28d3d4af99a8a55095636e07dafd5c3 is an observation, not permission to rebase frontend work. Antigravity must explicitly load and verify the same task-baseline.json in DuriCare/target/gov-002 and this contract before implementation. No message was sent to another task.

These APIs are implemented in the local GOV-002 candidate; remote availability, frontend implementation and production rollout remain unverified. The final implementation report identifies actual test outcomes and any remaining gate. The six existing source/draft/history APIs retain their routes and request contract. New routes follow v1.1 exactly:

| Method and route | Request / query | Result and authority |
|---|---|---|
| GET /api/knowledge/sources/{id}/revisions | page,size | 200 Page<RevisionSummary>; ADMIN or source owner read |
| POST /api/knowledge/revisions/{id}/submit | {version} | 200 RevisionDetail; writable owner |
| POST /api/knowledge/revisions/{id}/withdraw | {version,reason} | 200 RevisionDetail; writable owner; SUBMITTED/IN_REVIEW only |
| POST /api/knowledge/sources/{id}/revisions | {baseRevisionId,baseVersion} | 201 RevisionDetail + Location; writable owner, latest terminal only |
| GET /api/admin/knowledge/submissions | page,size,status? | 200 Page<RevisionSummary>; ADMIN only; default SUBMITTED/IN_REVIEW, DRAFT invalid |
| GET /api/admin/knowledge/revisions/{id}/reviewer-candidates | page,size | 200 Page<{userId,fullName,affiliation,specialties}>; ADMIN only; eligible candidates filtered in database, no email |
| POST /api/admin/knowledge/revisions/{id}/assign | {version,reviewerUserId,reason} | 201 AssignmentDetail + Location; ADMIN only |
| POST /api/admin/knowledge/revisions/{id}/reassign | {version,activeAssignmentId,reviewerUserId,reason} | 201 AssignmentDetail + Location; ADMIN only; different eligible reviewer |
| GET /api/knowledge/reviews/assigned | page,size,status? ACTIVE/COMPLETED | 200 Page<AssignmentSummary>; current VERIFIED reviewer only |
| GET /api/knowledge/reviews/{assignmentId} | none | 200 AssignmentDetail; ADMIN or eligible scoped reviewer |
| POST /api/knowledge/reviews/{assignmentId}/decision | DecisionRequest v1.1 | 200 {decision,revision,assignment}; current assigned VERIFIED EXPERT only |

Reassignment deliberately follows the approved DTO: expected revision version plus activeAssignmentId. It does not introduce assignmentVersion in that request. The assignment row's optimistic version and locking remain internal. DecisionRequest requires both version (revision) and assignmentVersion, outcome APPROVED/CHANGES_REQUESTED/REJECTED, reason, conflict declaration and all three checks. Optional assessedTier absence is UNKNOWN; approval requires A–E, nonblank rationale and all three checks true. Declared conflict blocks every decision and directs the user to ask ADMIN for reassignment. No LLM supplies a decision or tier.

Decision fields: assessedTier, tierRationale, conflictOfInterestDeclared, checkedSource, checkedFaithfulness, checkedApplicability and chunkComments [{chunkId,comment}], in addition to identifiers, outcome/reason and server timestamp. Comments are limited to 20 unique logical chunk IDs from that exact revision, 4000 UTF-16 units per comment. Reasons/rationales are limited to 4000. Missing required checks are rejected rather than treated as false confirmation. Empty optional chunkComments means no comments.

Page envelope is {content,page,size,totalElements,totalPages}, page >=0 and size 1..100. UUID business IDs and Long user IDs remain distinct. Assignment responses include version, status, closedBy/closedAt/closureReason and replacesAssignmentId. RevisionDetail includes assessed tier/decision and current activeAssignment when present; no source latest pointer or other revisions are embedded in reviewer detail. COMPLETED reviewers can read their decided snapshot while enabled/VERIFIED; REPLACED/CANCELLED immediately lose assignment access. Suspended reviewers receive 403; disabled/stale-token accounts follow existing 401 authentication behavior. ADMIN reads/coordinates and cannot decide or edit/withdraw someone else's draft.

The workflow is DRAFT -> SUBMITTED -> IN_REVIEW -> APPROVED / CHANGES_REQUESTED / REJECTED, with withdrawal from SUBMITTED/IN_REVIEW. Submitted metadata/chunks never reopen for editing. A terminal latest revision can produce a subsequent DRAFT with preserved logical chunk IDs and fresh row IDs, sequential revisionNumber and baseRevisionId; assignments and decisions are never cloned. SubmittedAt/submittedBy and DURI-1B-v1 are server supplied.

Mutation responses return actual current versions. Capture versions when a dialog opens, keep unsent reason/comments on 409, reload state/history and require explicit confirmation before another mutation. Never auto-retry on timeout or invent incremented versions. Use 201 Location for new revision/review assignment. Expected errors: 400 safe fieldErrors (invalid_reviewer is generic), 401 existing auth, 403 forbidden, 404 private/missing resource, 409 stale_version/invalid_transition/active_revision_exists/assignment_changed/decision_exists, 413 >2 MiB, 503 schema_not_ready, sanitized 500. No rejected text or account metadata is included in validation errors.

K39–K44 remain frontend/browser responsibilities. Real two-session version dialogs, replaced/suspended reviewer UX, loading/error/empty states, 375/768/1440 and light/dark evidence are NOT RUN by the backend task. APPROVED is professional workflow approval under the thesis policy, not publication or scientific validation. No embedding, Qdrant, publication, automatic URL fetch or upload API is added.
