# RAG-PUB-001B — worker bridge and recovery review

Scope: approved Prompt03; immutable contract packet SHA256
`d8d3fc8685eb70e17de3b244a7cce390bf92e389717a38eb0705ff44e329043e`.
HUMAN approval is recorded separately under
`E:/CTU/LuanVan/verification/rag-pub-001b-worker/`; normative packet unchanged.
Backend base: integrated package A main `80ac19e3614d13ce8b86ed6a69742a282e561e43`.
No real database/vector migration, provider invocation or release is authorized.

## Explicit bridge, no automatic migration

`src/main/resources/db/knowledge-publication-worker.sql` is a separate reviewed
candidate after the unchanged foundation expansion. It adds no tables/columns,
does not backfill publications and retains all rows/history. It extends only
publication canonical/guard/coherence functions and adds snapshot/receipt/point-ID
helpers. Existing GOV/identity/IoT guards, keys and migrations are unchanged.

Preflight requires exact owner, authentic foundation-or-worker catalog verifier
body/options/ownership and a clean catalog before replacing any function. Unknown
helpers, partial foundation, policy/grant/index/trigger/function drift fail rather
than being overwritten. Transactional table locks serialize the bridge with
writers; lock timeout5s/statement timeout60s. Exact repeat is validated, not repair.
PUBLIC/browser function grants are closed and inherited privilege drift denies
readiness. No cloud role/credential changes. Generator derives expected definitions
from pinned A catalog and reviewed templates; disposable PG compares actual catalog
independently. Never recapture a production catalog as its own approval.

API readiness accepts only exact A or exact B catalog. Worker readiness accepts
only B. Hibernate stays `validate`, SQL init `never`; startup never runs either SQL
resource. No new mappings are added beyond A. All four default flags remain false.
Reader/activation true overrides still fail startup. API=false +worker=true fails.
Enabled worker also requires explicit, unique embedding/vector adapters with exact
fingerprint, isolated collection and authentic bridge. Adapter constructors and
worker startup do not initialize a collection or call an embedding/vector service.

## Processing and authority

Lock order: source, immutable revision, head, affected publication IDs sorted,
job, run. Candidate IDs are hints; authoritative state is refreshed after locks.
Store transactions are REQUIRES_NEW with10s timeout, using PG time for lease,
renewal, retry and grace. No network is enclosed by these transactions.

Every INDEX claim mints a fresh run UUID/fence, increments the persisted claim
budget and has120s lease. Heartbeat renews every30s with owner/fence/run/state/time
checks. Progress and final proof/activation recheck current lease; deferred guards
reject proof that expires before commit. Failed claim audit rolls back the run,
job/fence and event. Worker never impersonates ADMIN or creates professional decisions.

Only exact reviewed content is embedded. Points use the approved deterministic
per-publication/run/chunk UUID, flat allowlist, explicit nulls and authoritative
hash/fingerprint. Readback verifies exact IDs/set/count, every payload field and
finite configured vector dimension. HTTP acknowledgement/count alone is insufficient.
Java proof and independent PG receipt/hash/snapshot validation must agree.

The shipped activation gate always denies and runtime activation/reader opt-in is
rejected. Verified jobs become WAITING_GATE, clear lease and remain PENDING. Positive
activation/replacement tests inject a fixture-only gate; they do not install GateA/B,
enable a real environment or prove real governed retrieval readiness. Future gate
opening requeues for a fresh run/rebuild/reverification; a stale sealed receipt is
never reused. Exhausted five-claim jobs fail and require explicit ADMIN retry.

## Revoke, cleanup, crash and retry

Revoke commits PG state first, clears only its head pointer, cancels/fences INDEX,
seals its running/verified runs and queues exact cleanup atomically. Approval,
professional history and original operation receipt survive. Vector outage cannot
restore eligibility. New PENDING/retry failure leaves an existing ACTIVE pointer
unchanged; verified replacement swaps it atomically and queues old cleanup.

Transient backoff uses PG due times30/60/120/240s and at most5 claims, including
expired leases. Permanent snapshot/privacy/hash/config mismatches fail immediately.
INDEX/CLEANUP explicit ADMIN retry creates a new linked job, never rewrites history.
Unknown raw provider errors are reduced to controlled codes, not logged or returned.

CLEANUP resolves whole-publication requests to a finite immutable INDEX-run list
at claim. Explicit orphan targets are same-publication INDEX runs only. The database
rejects accepted ACTIVE/current leased/foreign/wildcard targets. Native SDK deletion
uses the conjunction publicationId+indexRunId; there is no delete-all/create-collection
method on the port. Absence is checked before success. Legacy collection is excluded.

Recovery handles expired claims, due retries, and orphan runs after10-minute grace,
at most100 run hints per reconciliation. The one-live-job rule delays orphan cleanup
while another job is live; it is never bypassed. Reconciliation repeats after an
earlier deletion because an uninterruptible old provider call can repopulate an
orphan namespace. Fencing/PG authority protects eligibility; immediate orphan-free
vectors or exactly-once external side effects are not promised.

### Independent-review recovery corrections, 2026-11-01

F1: source-wide deferred coherence checks structural run/job/fence/lease equality,
without demanding that unrelated RUNNING siblings still have unexpired leases.
Elapsed PG time alone can expire a structurally valid lease; each job can then be
recovered in its own short transaction. Claim, progress, renewal, run proof and
activation retain their time checks, including the deferred proof-at-commit check.
Owner/fence/run CAS, retry budget and source-first lock ordering are unchanged.
The SQL template, generated bridge and pinned expected catalog change together.

F2: orphan hint ordering now uses persisted cleanup scheduling history, with the
original INDEX run lease time as the initial position. An exact cleanup job target
counts as an attempt; whole-publication cleanup counts only the finite namespaces
actually frozen in its run receipt. Failed attempts rotate too. One candidate per
publication is selected before the global100-row limit, ordered by the oldest
position then run UUID. The existing live-job exclusion remains authoritative and
is checked again under the source lock. No in-memory cursor, new schema, rewritten
history or permanently excluded namespace is introduced. A fresh store sees the
same traversal state, and completed targets remain eligible for later revisits.
For a finite eligible backlog with progressing jobs, previously attempted targets
sort after untouched older targets, including those beyond the first100 rows.
This is not a measured production throughput or unbounded-arrival latency claim;
query-plan/load testing and backlog monitoring remain release gates.

The corrected bridge authenticates only the exact foundation or corrected-worker
verifier. The superseded pre-review worker catalog is intentionally not treated as
a trusted compatible target. No real worker bridge installation was authorized by
this task. If such a catalog exists in a target, stop for a separately reviewed
upgrade procedure; do not bypass preflight or silently repair it. Keep matching
corrected application/SQL/catalog together for later rollout.

Concurrency tests use separate DB transactions/latches. Lease/grace age tests
explicitly backdate timestamps in their disposable fixture while temporarily
disabling and restoring exact triggers before testing the actual CAS/recovery
paths. They are not claims of120s/10-minute wall-clock rehearsal. A separate test
waits for the actual30s call deadline and verifies cancellation. Crash cases stop
between real store/provider-mock boundaries and then exercise expiry/restart.

## Future release and rollback gates

1. HUMAN reviews exact B SQL/catalog/code/test diff, target owner/engine/grants,
   operator identity and backup/restore/image rehearsal; no such real action here.
2. Deploy a B-compatible image with flags false while still on A schema if desired;
   API remains compatible with A. Separately apply the explicit B bridge under
   reviewed operational authorization. Never use Hibernate generation as a shortcut.
3. Provision the isolated governed collection and exact indexes/model revision
   outside application startup. Explicitly bind the provided Spring AI2.0.1 and
   Qdrant SDK1.18.0 adapters only after provider/fingerprint/licensing acceptance.
   No automatic binding to legacy VectorStore or unverified mutable model revision.
4. A separately authorized worker opt-in may reach WAITING_GATE. Activation remains
   blocked until separately implemented/reviewed governed consumer GateA/B and its
   evidence schema/compatibility gates pass. Prompt04/FE remains independent.

Rollback retains B SQL tables/functions, jobs/runs/receipts/events and isolated
collection, stops activation/new work coherently and uses a B-compatible image.
Old A image only recognizes its A verifier and will fail its enabled publication
API on B catalog; do not call it a compatible revocation/diagnostic rollback image.
There is deliberately no destructive/down SQL or function downgrade that pretends
worker history never existed. Legacy readers still use legacy collection, but
actual deployed old-image/backup restore/real provider operations are NOT RUN.
No zero-data-loss, operational rollback safety, scientific quality or anti-DBA claim.
