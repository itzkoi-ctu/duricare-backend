# Finite policy KIA-BUDGET-1, privacy and lifecycle

All numbers proposed for HUMAN approval; not current runtime configuration.

| Limit | Proposed value |
| --- | --- |
| Preview TTL | Existing1800s from upload; never extended |
| Selected source | ≤16000UTF16, ≤320blocks; entire messages ≤32768UTF8 bytes |
| Source map | ≤4000blocks/extraction; original extraction120000UTF16 unchanged |
| Provider output | max_tokens4096; HTTP response≤262144bytes, content≤98304bytes |
| Suggestions | 0..20, each original/content≤8000UTF16, title≤200, reason≤300 |
| Calls | ≤3actual HTTP attempts/job, including any repair; no streaming |
| Concurrency | 1active job/actor, 1global feature provider flight, across replicas |
| New jobs | ≤3per preview, ≤6per actor/UTCday, ≤20feature/UTCday, ≤10queued globally |
| Timers | connect3s, total response60s incl body; job wall300s from acceptedAt |
| Queue | expiry min(acceptedAt+300s,preview.expiresAt); do not dispatch with <65sremaining |
| Worker | 10s fixed-delay idle claim; one attempt at a time; no tight busy loop |
| HTTP transport | no redirect, no automatic retry, no tool loop, SDK retry0 |
| Retry wait | 5s then10s; Retry-After bounded≤30s, otherwise fail finite |
| Estimate reservation | USD0.025/attempt,0.075/job,0.225/preview;0.45/actor/day,1.50feature/day |
| Retention | content unreadable at invalidation; scrub≤60s; summary30days; tombstone indefinite |
| Browser draft buffer | explicit opt-in, ≤2MiB/preview, ≤3previews/actor, expires at preview TTL |

Estimates are NOT a hard external billing cap. Current official price reference
(3December2026): deepseek-flash peak cache-miss input USD0.30/M and output1.20/M.
At a planning allowance50000input+4096output, estimate USD0.0199152/attempt;
reserve0.025, count all attempts, assume no cache discount. The50000 allowance
is a conservative estimate, NOT a verified tokenizer hard upper bound. The
byte input guard is exact but is not called a token count. Actual provider
usage/cost may differ; missing usage => UNKNOWN, never zero. Real pilot must
recheck model, price schedule and operator-approved exposure before dispatch;
application reservation alone cannot constrain other users of the same key or
server-side billing after timeout. No new tokenizer dependency is installed.

Retry only within this same job/key and reserved budget. Definitive full429
rejection may retry with bounded Retry-After. A full successful response whose
content is blank/invalid may get at most ONE repair request using the SAME
original scope plus constant schema correction (no raw previous output), counted
within3. All3 must fit remaining wall/preview budget and permission checks.
400/401/403fail final; unsupported model/config readiness fails before dispatch.
Timeouts, post-dispatch I/O disconnect,5xx or process death after reservation
are OUTCOME_UNKNOWN; no automatic retry/repair. Pure local pre-dispatch failure
can be retried only if no send was possible and that fact is established;
conservative unknown otherwise. No budget refund/reset through reload/cancel.

## Atomic admission and dispatch without a held DB session
Auth/owner first. In short READ COMMITTED transaction: lock current actor row
for role recheck; lock existing import session (never extend TTL); serialize
actor+UUID with unique immutable key; lock feature UTC-day budget → actor-day
budget → preview-budget → actor-gate rows in fixed ID order; validate active job,
reserve one job and full3-attempt planning exposure atomically and enqueue.
Same UUID/body readback returns existing job before reserving new budget.
Global dispatcher claims a due queued job then takes provider-slot row in one
short transaction; release transactions before HTTP. Dispatch transaction
rechecks current actor role/enabled and admitted actor/creating-role binding, preview owner/state/TTL,
model/prompt/budget pins and locks actor gate/provider slot consistently before
recording attempt RESERVED with fencing epoch. Immediately before send, local
generation/cancel checks; if cancellation races after reservation, assume
possibly dispatched. All completion updates use attempt+epoch CAS.
Implementation must finalize one lock-order graph for admission/cancel/claim/
completion/janitor and prove two-connection deadlock/rollback behavior; do not
invert actor/import/gate/slot locks in a helper. No session advisory locks.

Queue1active/actor includes QUEUED,RUNNING,RETRY_WAIT,CANCEL_REQUESTED and
OUTCOME_UNKNOWN until disposed. Definitive completion releases gates. A
RESERVED/DISPATCHED attempt orphaned at restart is UNKNOWN, not safe to resend.
No lease expiry alone proves provider has stopped; quarantine the global slot
and block new dispatch (readback/cancel/manual import remain usable). Local
late definitive response can settle slot by matching epoch. After process loss,
only separately approved operator reconciliation may mark the attempt abandoned
and release slot; no public bypass/reset endpoint in MVP. It cannot certify no
provider cost. This deliberately trades availability for bounded uncertain
retries; do not promise strict physical provider concurrency after network loss.

## States and cancellation
QUEUED→RUNNING→SUCCEEDED or NO_SUGGESTIONS; definite failure→FAILED;
eligible rejection/one repair→RETRY_WAIT→RUNNING; uncertain→OUTCOME_UNKNOWN.
QUEUED with zero RESERVED/dispatch attempts cancels→CANCELLED_BEFORE_DISPATCH
with possiblyDispatched=false. RETRY_WAIT after any completed provider request
cancels→CANCELLED_AFTER_DISPATCH, preserving all prior attempts/usage; it only
prevents the next retry. Never claim sent=false or no cost merely because no
request is currently in flight. RUNNING
cancel→CANCEL_REQUESTED, try local HTTP cancellation, never claim remote cancel;
late response discarded→CANCELLED_AFTER_DISPATCH (or UNKNOWN if not settled).
Terminal successful results can be discarded, never dispatched again. Preview
invalidation makes result STALE/EXPIRED to consumers; active provider slot still
quarantined until disposition if outcome uncertain. State response includes
contentAvailable, applyEligible and safe reason separately from transport state.
Every HTTP read/apply eligibility check requires fresh valid auth and current
eligible actor. Same-actor JWT refresh or re-login can recover owned result and
apply while preview/map/policy/result remain valid; no new job/call/cost or TTL
extension. Actor switch/current-role loss and preview invalidation deny content.
Background consent delegates this one finite job until its original wall/preview
deadline, not an indefinite session. Do not invent general session revocation.

Readback0result404 before admission commit is nonterminal. Browser retains the
same create body/key; GET then POSTsamebody is permitted, no new UUID recovery.
A completed result replay does not call model. Unknown never auto-restarts.

## Content lifecycle and privacy
Store only selected provider input in transient private content row (≤65536bytes
structured payload), not whole extraction/binary. Validated reconstructed result
≤262144bytes; do not retain raw model response. Reason strings/model output may
contain source text: no logging, traces, exception body or request-body capture.
Hashes/session IDs are support-only and not UI main flow. Disable body logging
and framework prompt observations in the dedicated lane. Do not store or expose
chain-of-thought. Provider-returned unexpected sensitive fields reject, not log.

New janitor every30s, batches100, bounded SQL; expiry deny reads immediately
independent of physical cleanup. Crash/restart sweep before dispatch; purge
still runs with featureOFF when schema exists. Absence withOFF requires no new
DDL/query. Purge failure marks privacy readiness unavailable and stops dispatch;
manual import unaffected. After cancel/consume/expiry, transient input/result
cleared within60s. Minimal receipts contain actor+UUID/import UUID, request hash,
status/times/version pins/counters/model and digest only (no selected text).
Summary usage30days then scrub to≤2048byte immutable tombstone; never reuse key.
Tombstone growth is unbounded over time despite daily admission caps; capacity,
private backups and recovery retention require operator planning, not hidden TTL.
Existing30day import preview persistence and confirmed document retention remain
unchanged and must be explained separately from AI-only retention.

Browser buffer opt-in uses IndexedDB keyed by opaque actor/import/map with a
persisted scopeEpoch and instance; no jti in the buffer key. Persist via atomic
shared KIA-EDITOR-CAS-1, ≤2MiB INCLUDING ledger, TTL=original preview expiry.
Include manual chunks/notes/metadata and apply-key journal, no access/refresh
token or original file. Clear on sign-out/actor switch/expiry; on reload reauth
before restoring, and server rechecks owned preview READY. Storage unavailable
means memory-only mode with clear warning; AI apply disabled until user explicitly
accepts nonrecoverable mode or storage recovers. No claim memory survives reload.
Same-origin storage is not protection against XSS; no fabricated encryption claim.

## Exact lock/session protocol supplement (normative)
All mutating paths use the following order; preliminary selectors are unlocked
hints only, followed by fresh READ COMMITTED statements after waiting:
actor app_user FOR SHARE → expert profile FOR UPDATE if applicable → owned import
session FOR UPDATE if present → FEATURE_DAY budget → ACTOR_DAY budget → PREVIEW
budget → actor_gate → job keys (actor,UUID ascending) → provider_slot → attempts
(ordinal ascending) → transient content. Order matches the current governance
actor/profile lock direction; existing profile guard takes compatible account
SHARE. Do not acquire stronger account locks as a new mutex. Missing gate/budget
rows INSERT ON CONFLICT DO NOTHING then lock in this same order. No waiting lock
and membership recheck combined in one CTE snapshot. If record invalidated while
waiting, stop with zero dispatch. Cancel/janitor/recovery use same order for a
single job; batch cleanup processes one actor/import/job transaction at a time,
never locks global slot then another actor/import. Current no-session minimal
receipt reads are read-only and do not lock provider slot. Use transaction timeout
3s, lock timeout1s and statement timeout2s for this new lane; no bound applies to
external HTTP through an open transaction. Deadlock/timeout returns retryable
same-key error without new reservation; uncertain transaction commit needs GET.

## Refresh-compatible authority and hash binding (replaces jti apply fencing)
Baseline has no general ADMIN/EXPERT logout/session epoch. Do not invent one.
Create validates a current JWT/account+eligible expert status. Store actor ID,
creating role, consent scope, and audit-only SHA256(jti)/exp if present; no bearer
token. Missing jti is recorded UNKNOWN for audit, not an AI eligibility failure.
job.deadline=min(acceptedAt+300s,preview.expiresAt), NOT creatingJWT.exp. Require
≥65s of job/preview time before attempt. Worker acts on finite consent to this
job and rechecks current actor/account/creating-role/expert status and ownership
immediately before dispatch and completion. No provider wait holds DB resources.
An access token expiring mid-job is not a command to duplicate or abandon model
work; next HTTP read requires successful refresh/auth, same actor, owned result.

clientRequestHash binds actor ID + normalized create body + ORIGINAL server
policy pins. admissionBindingHash binds consent/input digest/model/options and
creating actor/role; it EXCLUDES rotating jti/exp, which remain audit-only columns.
Replay same actor+UUID/body uses stored policy pins and existing job, not new
credential hash or default model. Fresh same-actor credentials can read/apply
owned valid results, different actor gets no details; changed body/kind/import409.
GET eligibility rechecks current role/account, READY preview, map/result hash,
feature content-read policy and TTL; it does not use JWT identity as browser CAS.
Different creating/current role denies with actor_changed even if both roles are
normally allowed, requiring manual/new explicitly budgeted workflow after gate
settles; account disabled/unverified denies. No session_near_expiry error; only
preview/job near-expiry can block start. Refresh never extends preview/job TTL.

Logout clears local actor UI/storage and sends best-effort cancel for active job;
server cannot instantly observe unreported logout/browser close or distinguish
token theft from valid same-actor credentials. Finite job may finish until300s/
preview expiry, even if creating JWT expires. Re-login same eligible actor may
recover server result before TTL (explicit user action, no automatic apply).
Short HTTP JWT lifetime/current account checks/cancel/finite delegation are the
chosen security boundary; no global auth-epoch or credential/policy change.
Scope consent remains exact, and new actor/source selection requires new consent.

Content denial after preview invalidation is exact at request-time; ≤60sphysical
scrub assumes janitor healthy. No process can guarantee physical deletion while
all instances/DB are down: expose overdue cleanup as unavailable, sweep before
dispatch on restart, require backup/privacy operational plan. Reads still denied.
After30days delete disposable content/attempt/job summaries in dependency order
and compact key receipt through a guarded monotonic operation; identity fields
actor/UUID/kind/import/request hash stay immutable. Unknown active slot/gate keeps
minimal recovery linkage until reconciled, never keeps source text beyond TTL.
Key tombstones have no expiry. Cancellation has its own key receipt bound to
target job/version and same actor; cannot overwrite create key.

## Terminal and local-apply boundary
EXPIRED/STALE is a terminal job state only before dispatch or after definitive
flight disposition. If preview expires/cancels during an unresolved flight, keep
OUTCOME_UNKNOWN/CANCEL_REQUESTED and actor/provider gates occupied; contentAvailable
and applyEligible are false with safeReason=import_expired. Do not release a
quarantined slot just by changing the UI-facing expiry status. A definitive
NO_SUGGESTIONS has zero result items, applyEligible=false and no fabricated draft.
Already explicitly copied human editor text cannot be remotely erased on cancel;
AI eligibility fencing does not claim to revoke manual authorship of copied text.
The existing server confirm validates owned READY preview, metadata/origin and
source binding; it does not pretend to certify an unsaved browser-generation CAS.

Refresh-compatible delegation controls all auth wording: rotating jti/exp are
audit-only, never grant cross-actor access or automatically stale an owned result.
There is no general logout epoch; no promised instant background revocation on
unreported logout. Hashes are support-only private identifiers, not anonymous data.

## Cancel dispatch-truth refinement KIA-CANCEL-1
Before-dispatch classification requires zero attempts ever RESERVED for dispatch
and no possible send. A reservation with no observed response is conservative
possiblyDispatched=true, even if actual send is unknown; cancel attempts transport
abort then keeps unknown/quarantine until settled. RETRY_WAIT has known earlier
HTTP responses; cancellation prevents future attempt only, prior calls/counts/
possible cost stay recorded. Proposed cancel response adds
cancellation: {nextAttemptPrevented:boolean, possiblyDispatched:boolean,
priorAttemptsUsed:integer, remoteCancellationConfirmed:false,
providerCostStatus:UNKNOWN|PROVIDER_USAGE_PRICELIST}. No claim endpoint cancels
DeepSeek server execution or refunds cost. Readback/replay retains same disposition.
