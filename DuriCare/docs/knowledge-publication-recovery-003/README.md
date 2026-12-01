# Publication retry handoff and owned-worker contention

Status: candidate implementation; runtime recovery requires separate post-merge acceptance.
Base: 2daf2ed538be50505a0d8af217aa83160d4c7465 (human PR48 merge).
Approved behavior proposal: 0e03b138c4649d587036133100b88ef626c5e129d344b812f7b1f62567bb198b.

## Retry admission

POST /api/admin/knowledge/publications/{id}/retry retains its route, request,
response, role, version and idempotency contract. When the prior INDEX failed
and the publication is still eligible to retry, an unleased CLEANUP in QUEUED
or RETRY_WAIT may yield its slot to the explicit ADMIN retry. This changes the
previous live_job_exists behavior for those two cleanup states only.

The existing source/head/publication mutex is held while the live job is locked
and rechecked. Pending cleanup is retained as CANCELLED, its fence increases by
one, and the new INDEX, head increment and original ADMIN retry receipt commit
atomically. Any enqueue, audit or deferred commit failure rolls all of them back.
Cleanup targets and failed/expired runs are not deleted or rewritten. No worker
CANCELLED event is fabricated for a cleanup that has no cancelled run; the
retained job state and ADMIN retry receipt are the existing audit representation.

RUNNING cleanup, a lease/current run, WAITING_GATE, another live INDEX or unknown
state still produces409. Claiming workers recheck stale hints and cannot claim
the cancelled cleanup. Reconciliation retains its late-write rotation and cannot
enqueue another cleanup while the replacement INDEX is live. Accepted ACTIVE
namespaces remain protected. RETRY_CLEANUP behavior is unchanged.

## Owned work and transient locks

SKIP LOCKED remains appropriate for candidate claims, heartbeat probes and
reconciliation. It is not proof of lost ownership. In the old foreground path,
a temporarily locked source/job made snapshot/progress/complete/fail return
false; execute could then stop and cancel heartbeat while its job remained
RUNNING. Fixture-controlled expiry demonstrated the later EXPIRED symptom.

An owning worker now waits for source/job locks inside the same existing10s
transaction budget, then rechecks status, owner, run, fence and current lease
before any mutation. Heartbeat cadence30s, lease120s, provider call deadline30s
and job maxClaims5 are unchanged. Expiry or cancellation while waiting still
rejects the old owner. A prolonged lock wait still times out; this is not a
promise that sustained contention can never exhaust a lease.
The configured timeout bounds SQL lock waits; it is not a hard end-to-end
latency guarantee for connection acquisition, deferred commit checks or poolers.

## Verification and limits

Two tests first fail on the unchanged application baseline: a cleanup inserted
between client GET and retry POST, and a worker abandoned at progress contention.
The same two pass with the candidate. Additional PostgreSQL protocols cover
rollback through deferred commit, concurrent ADMIN requests, reconciliation and
claim ordering, queued/retry-wait history, real scheduled renewals across three
bounded mock embedding calls, waiting-lock expiry/fence rechecks and the unchanged
transaction deadline. Providers in these tests are local doubles, not Gemini.

Final named results, test attempts, full source/contract/thesis proposal patches
and artifact hashes are in the task review report under:
C:/Users/default.LAPTOP-9T9UMS3I/.codex/visualizations/2026/11/13/01a1d4ac-c8c0-7b03-95c4-cc66c914340c/publication-admission-heartbeat-20261201/

No SQL resource, schema migration, dependency, env flag, CI/CD or MQTT change.
No live retry, new ingestion/model call or deployment is performed by this
implementation. Reproduced local contention explains a possible runtime failure
path; the exact cause of every historical VPS lease failure is not established.
Neither scientific AI accuracy nor whole-corpus activation is accepted here.
