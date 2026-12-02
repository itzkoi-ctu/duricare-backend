# KNOWLEDGE-PUBLICATION-RECOVERY-005 — atomic revoke cleanup handoff

Implemented/tested candidate on `codex/knowledge-publication-revoke-cleanup-005`, base `967811f03601568ee952b3b95e4a831855393282` (main PR50).
No fix commit/PR yet. Human review, merge/deploy and live acceptance remain.

## Problem and resulting behavior

An ADMIN revokes an ACTIVE publication after a clean jobs preflight. The orphan
reconciler can enqueue a CLEANUP between that GET and the POST. REVOKE previously
enqueued another live cleanup unconditionally, violating `kp_one_live_job` and
returning HTTP500 with a rolled-back transaction.

REVOKE now invokes the existing cleanup handoff helper inside its current
source/head/publication-locked transaction, before enqueueing its full cleanup.
Only unleased QUEUED/RETRY_WAIT cleanup can yield: its history/target remain and
its fence increments. A new cleanup covers every INDEX namespace of the revoked
publication. RUNNING/leased, WAITING_GATE or unexpected work returns existing409
`live_job_exists`; the whole mutation rolls back. A clean client GET is no longer
relied on as a write guarantee. The shared lock order excludes the reconciler
and claims during the handoff. No constraint or proof check is removed.

Request UUID/hash/replay, ADMIN authorization, head CAS, accepted run history,
source/revision/review/chat history and atomic receipt are retained. API/DTO,
schema/SQL resources, flags/env, MQTT, provider dependencies and CI/CD unchanged.

## Verification

- Identical HTTP/PostgreSQL reproduction: baseline500 / candidate200. Test hash
  is bound in PAIRED-REPRODUCTION.json; baseline failure is expected evidence.
- Final relevant checks: 148PASS / 0FAIL / 0ERROR / 0SKIP,
  including18new cases once. See named results and exact suite selections in
  the review evidence. These are local guarded PostgreSQL fixtures with
  synthetic embedding/vector adapters, not live provider or AI quality tests.
- The first related run had147PASS/1ERROR: an origin replacement case hit a
  SNAPSHOT transaction deadline, then its fixture namespace read failed. The
  whole28-case origin suite passed on unchanged source in a follow-up. Final
  counts use the latest case result once. Initial error remains in the packet;
  the timing cause is unresolved and this patch does not claim to fix it.
- New cases exercise queued/retrywait handoff, accepted+orphan cleanup coverage,
  neighbor preservation, historical target/run retention, running409 rollback,
  stale/OWNER/EXPERT refusal, enqueue/audit/deferred-commit rollback, two ADMINs,
  concurrent same UUID replay/hash mismatch, and reconciler/claim exclusion.
- Defense-in-depth unit cases cover WAITING_GATE/INDEX/lease/current-run states
  not all constructible through normal worker transitions.
- Offline JAR package and full patch/hash/reconstruction checks are recorded
  in the review packet. No live REVOKE/retry, migration or deployment.

## Limitations

Full repository broad suite NOT RUN. Historical failures are not fresh results.
No claim that this fixes every transaction timeout or500. Running cleanup may
still legitimately cause409 and server resource contention may still fail.
The initial live log did not expose its exact SQL constraint/SQLSTATE; inference
from its DuplicateKeyException and job history is corroborated by the local
application reproduction, not a capture of that hidden live constraint.
The previous operator is not rerun automatically. After human deployment, read
exact receipt/head/job state and prepare an independently reviewed recovery of
the existing four request UUIDs. Corpus freeze and Chapter5 evaluation remain
separate. Legacy disposition is unchanged.
