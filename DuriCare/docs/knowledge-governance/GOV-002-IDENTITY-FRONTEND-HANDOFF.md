# GOV-ID-001 frontend reconciliation handoff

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

Date: 2026-10-28, Asia/Bangkok. Target response contract:
[GOV-002-IDENTITY-ADDENDUM.md](GOV-002-IDENTITY-ADDENDUM.md).
Owner: Antigravity for FE implementation, Codex for BE implementation.
This is a handoff document; no message was sent to another task and no FE code
was modified by this documentation update.

## Single agreed identity field

POST /api/auth/login returns the existing envelope with user.id added.
GET /api/auth/me returns the same account's id with email, role and farmId.
POST /api/auth/refresh remains token-only; restoration must resolve /me.

Use the persisted account id, not ExpertProfile.id. Once the addendum's backend
is verified, the current-user TypeScript model uses id as required; an absent id
from an older deployment is an integration/identity-not-ready state, not proof
of ownership. Mocks must use the actual response contract and be labeled mock.

Remove user.userId and SourceResponse isOwner/canManage/canSubmit assumptions.
The backend target does not introduce these fields. Do not guess from name,
email, the word admin, null labels or a role. Keep source.ownerUserId unchanged.
Do not change existing JWT, cookie, storage or refresh behavior to obtain id.

## Owner controls

After resolving a valid positive safe-integer user.id and source.ownerUserId,
compare them exactly. A matching ADMIN may act as author on their own source.
A matching EXPERT must additionally be VERIFIED for mutations. ADMIN cannot
mutate another owner's source; ADMIN review coordination remains available
according to its own role rules. Keep each action's state/latest/version checks.
The backend remains authoritative even when the UI offers an action.

## Integration sequence

1. Read the same task baseline, Governance v1.1 and identity addendum as Codex.
2. Verify real isolated login and /me JSON against the finalized backend candidate.
3. Update FE types, restore flow and mocks to that one shape; do not infer runtime
   availability from a TypeScript declaration or this document.
4. Test own ADMIN, other ADMIN, VERIFIED owner EXPERT, restricted EXPERT and
   missing identity. Assert no unauthorized mutation is dispatched by the UI;
   separately confirm backend denial using synthetic direct HTTP requests.
5. Resolve existing timeout/committed-state and source/revision isolation findings
   from GOV-002-IDENTITY-ACCEPTANCE.md. Identity alone does not close them.
6. Run K39–K44/integration and existing auth/FE-003 regressions. Preserve entered
   reasons during conflicts, reload actual state and require explicit confirmation.

## Evidence and gates

Current status for this addendum: backend id mapping was observed as a pre-existing
local edit; complete backend auth tests, FE reconciliation and live local
integration were NOT RUN by this documentation task. Production availability is
UNKNOWN. Do not mark the old mock suite as evidence of new integration.

Record the exact backend candidate/hash or commit, FE candidate, contract hash,
auth JSON fixture shape, synthetic actors, test names/results and environment.
Never export tokens, cookies, passwords or real credentials. Do not mutate
production, stage/commit/push/merge/deploy or edit backend from the FE task.
