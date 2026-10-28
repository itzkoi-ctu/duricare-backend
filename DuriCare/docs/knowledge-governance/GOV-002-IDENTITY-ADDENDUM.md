# GOV-ID-001 — Current-user identity response addendum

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

Date: 2026-10-28, Asia/Bangkok. Scope: the smallest additive response contract
needed for GOV-002 / FE-GOV-002 ownership display. HUMAN requested the standard
implementation prompt and related documentation in this conversation. This turn
updates documentation only; it does not certify code/tests or authorize Git,
production operations or publication. Apply this addendum together with Governance
Contract v1.1; the original workflow, permissions and K01–K46 definitions remain
unchanged. This file is a local target contract, not a claim of remote availability.

## Why this is needed

The approved baseline UserSummary exposes email, role and farmId; Governance
SourceResponse exposes ownerUserId. An ADMIN has no ExpertProfile to supply a
current user ID. Guessing from ownerDisplayName, role or email is invalid. Adding
optional fields in a frontend interface or mock does not change backend JSON.

At entry to this documentation task, the existing backend worktree already had
UserSummary(Long id, String email, Role role, Long farmId) and from(User) mapped
user.getId(). That pre-existing code was preserved. Implementation completeness,
tests and runtime deployment must be established by the implementation owner.

## Exact response delta

Add one field, named **id**, to the existing authenticated UserSummary response:

```json
{
  "id": 42,
  "email": "admin@example.invalid",
  "role": "ADMIN",
  "farmId": null
}
```

The example is synthetic. id is the non-null positive persisted app_user.id of
the authenticated account, serialized as a JSON number under the existing Long
user-ID convention. It is not ExpertProfile.id, a Governance UUID or a farm ID.
Resolve it exclusively from the server-authenticated account, never from request
parameters, client state, display names or a new JWT claim.

| Existing endpoint | Exact effect |
| --- | --- |
| POST /api/auth/login | Existing response envelope/accessToken retained; nested user gains id |
| GET /api/auth/me | Existing UserSummary gains the same id for the same account |
| POST /api/auth/refresh | Token-only response unchanged; session restoration gets identity from /me |
| POST /api/auth/logout; GET /api/auth/csrf | Responses unchanged |

Keep email, role and farmId semantics, null handling, no-store headers, existing
errors, cookies, CSRF, refresh rotation, disabled/stale-token checks and JWT
generation/validation. The new field grants no permission. Do not add userId as
an alias or isOwner/canManage/canSubmit to SourceResponse for this task. No new
endpoint, entity, schema migration or infrastructure change is required by this
identity delta. Existing GOV-002 SQL rollout remains a separate requirement.

## Consumer rule

FE obtains the current account from real login or /me, then compares user.id
with source.ownerUserId. An author mutation is available only for an enabled
session representing an ADMIN owner or a VERIFIED EXPERT owner, in a state where
the original contract permits that specific action. Backend ownership/status/
version checks remain authoritative on every mutation. ADMIN coordination and
professional review authority are unchanged.

Missing/invalid identity means ownership is unknown: resolve /me, otherwise keep
author mutations unavailable and show a recoverable identity/integration state.
Never fall back to a name, email, profile ID, role-wide ownership or fake
capability. Use positive safe-integer checks for the existing numeric FE IDs;
do not compare rounded values or silently change the wire representation.

Older frontend consumers may ignore the additive id; the new FE must not treat
an older backend response without id as a completed integration. Do not silently
auto-retry a pending mutation after refreshing identity.

## Acceptance, evidence and release boundaries

Use GOV-002-IDENTITY-ACCEPTANCE.md (ID01–ID12) and the unchanged Governance matrix.
The old final-offline-03 evidence (722 selected / 715 PASS / 7 SKIP) belongs to
the prior GOV-002 candidate and does not verify this new auth delta. Record fresh
tests and regenerate the full candidate manifest/diff after implementation.

GOV-002-IDENTITY-FRONTEND-HANDOFF.md defines the FE reconciliation. Shared dirty
docs/ai was not edited. During a later authorized docs sync, update API_CONTRACT.md
and API_SCHEMAS.md with this single field, and record implementation/integration
status in CURRENT_STATUS.md and thesis evidence using actual results. Do not
rewrite historical observations or mark deployment complete from source alone.

Existing migration-before-deployment, exact SQL approval, representative restore,
human merge and rollout gates remain. Source identity metadata/scoped-writer
flags and RAG publication are outside this change.
