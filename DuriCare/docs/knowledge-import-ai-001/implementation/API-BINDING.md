# Backend binding notes — KIA-1 / C0-v3

This is implementation guidance for the approved API, not a frontend design or
new contract version. Routes/DTOs/error fields remain those in approved c0-v3.
All five routes require current ADMIN or VERIFIED EXPERT, own preview only.
ADMIN does not gain another actor's import/job visibility.

1. Read the existing owned READY extraction preview. AI OFF leaves manual import
   unchanged; neither upload, preview nor source-map reads create a model job.
2. GET `.../imports/{importId}/ai-suggestions/capabilities`, then `/source-map`.
   Show the exact selected source text, excluded scope and external processing
   consent. No inferred permission/Tier/origin confirmation.
3. Select one continuous interval of selectable blocks. KIA-CANON-2 selection
   preimage uses object `{blockMapHash,firstBlockId,lastBlockId}` with those exact
   keys; `selectionHash=SHA256(UTF8('KIA-1:SELECTION\n')+canonicalUTF8(object))`.
   Canonical ordering/escapes/integers are fixed by the approved shared vectors.
4. Persist one operation UUIDv4 plus the frozen approved create body BEFORE the
   explicit POST. The backend derives provider text from its own frozen preview,
   never from client-provided excerpt/prompt/model. 202 is new admission;200 is
   same-key replay. A precommit404 lookup is nonterminal, not failure proof.
5. GET the same job for status/readback; max60 reads at5s while visible, pause
   hidden, back off on429/503. Never silently allocate a new UUID after timeout.
   OUTCOME_UNKNOWN requires operator reconciliation; it is not an invitation to retry.
6. Review source, flags/title/topic/stage. Null topic needs a human selection;
   null stage is allowed. Validated result proves source binding, not semantic
   correctness, source completeness, agronomic validity or permission.
7. Apply only through the approved shared IndexedDB transaction CAS protocol
   (still a separate FE implementation). It changes a local buffer only. The
   existing confirm endpoint creates DRAFT under original validation/provenance;
   it does not automatically submit/review/publish/embed/activate.

Same-actor JWT refresh/re-login uses fresh auth to retrieve the SAME job before
the original preview expiry. No new call, budget, jti identity or TTL extension.
Different actor/current-role mismatch/revoked verification/invalid preview fences
content. Backend cannot detect an unreported logout as a global auth epoch.

Request body reading occurs after a short ownership/readiness transaction has
released its connection, then authority/source pins are rechecked in the admission
transaction. A slow HTTP upload/body therefore does not retain actor/import locks.
Model HTTP also executes after reservation transaction/connection release.

Result hash is KIA-1:RESULT over `{provider:{name,requestedModel,returnedModel},result}`;
provider name is DEEPSEEK and missing returnedModel is explicit null. This binds
actual model metadata with the frozen reconstructed result, excluding current
eligibility/progress. Server-created suggestion/client keys and exact spans must
stay paired. Editing/splitting/merging follows existing import invalidation rules;
never carry EXACT_SPAN across an altered excerpt. Review/origin confirmations
bound to content must be invalidated by FE as specified in C0-v3.

Usage may be incomplete. `costEstimateUsd=0.075000` / RESERVATION_ONLY is reserved
planning exposure for one job, never actual billed price. Missing usage is not zero.
The original access-token jti/expiry audit columns are optional/UNKNOWN in this
bridge; no bearer token is stored or sent to a worker. Actor/current role and
consented source/model/policy hashes provide the bounded authorization binding.

The four new configuration variables and release gates are in RUNBOOK.md.
No production flag, credentials or primary role are changed by this candidate.

## F1–F3 remediation

Cancellation transport now carries the current authorized actor ID plus operation
UUID. Local registrations also carry the provider epoch and are removed by exact
registration/value, so another actor's same UUID or an older completion cannot
cancel/remove this flight. API shape, actor-private DB key and scopes do not change.

CREATE checks an existing accepted actor/key/kind/import/body against its original
stored policy before new preview version/map/65second admission checks or budget
reservation. A changed body conflicts. New jobs retain all original admission
limits. Replay uses the same private GET view: current role/map/expiry still fence
content/apply; an expired accepted key is not permission to disclose its result.
No replay extends TTL, clears quarantine, reserves money or dispatches another call.
