# KNOWLEDGE-PUBLICATION-RECOVERY-001 — READY FOR HUMAN REVIEW

Date: 2026-11-30, Asia/Bangkok. Branch: `be/KNOWLEDGE-PUBLICATION-RECOVERY-001`.
Base: `56f844d2a7441c5a0c00bb3a26a5b02deaf341bb`. Approved docs revision: `8a3115ee23976b13f48b54662ed18940917a8d4f`.

## Outcome and limits

Reproduced and corrected the local heartbeat defect: `SKIP LOCKED` no longer
irreversibly marks an otherwise live lease as lost. Added sanitized Qdrant operation/
gRPC-status diagnostics and native production-sized synthetic batch checks.
**The historical KB07 VERIFY failure is not proven fixed. No live retry was run.**
The live corpus has not been re-read or frozen by this implementation report.

## Changes and safety

- `PublicationWorkerStore`: internal RENEWED/BUSY/LOST result. A nonlocking exact
  owner/run/fence/unexpired-job check distinguishes contention from actual loss.
  BUSY does not extend lease timestamps or bypass any later fencing checks.
- `PublicationWorkerService`: scheduled heartbeat continues after BUSY; actual loss
  and database exceptions remain fail closed. The existing phase/progress/completion
  guards, expiry recovery, claim limits and provider-call deadlines are preserved.
- `QdrantPublicationVector`: warning contains only a closed operation and gRPC
  status enum for failed asynchronous calls; no upstream description/cause or private
  payload is logged. External error codes remain unchanged, with no automatic retry.
- Tests: source/job-lock contention, unchanged lease timestamp, expired/wrong-owner
  under contention, heartbeat state/error handling, three injected gRPC error codes
  and log privacy, native 12/14-point batches with 3072 dimensions and large synthetic
  text, exact ID/payload/vector readback plus namespace counts.
- API/schema/env/dependencies/CI/Compose: no changes; no migration required.

## Actual verification

| Run | Result | Scope |
|---|---|---|
| baseline-contention | 1 PASS | Baseline defect reproduction, not a success claim for the old behavior |
| lease-regression | 50 PASS / 0 FAIL / 0 ERROR / 0 SKIP | Intermediate complete worker unit/integration suites, including 101 namespaces and late writes |
| final-focused | 114 PASS / 0 FAIL / 0 ERROR / 0 SKIP | Final source-bound selection; 6 worker PostgreSQL cases, 8 native Qdrant cases, adapter/binding/startup/migration/manifest/unit tests |

Do not add these counts: suites overlap between runs. Final run selection and per-
suite counts are in `final-focused.json`; JUnit XML and before/after input hashes are
preserved. The complete 32-case worker integration suite passed before the final
diagnostic/native-test additions. The final selection reran the modified contention
tests and fencing/coherence cases; it did not rerun that entire expensive suite.
Packaging's first reconstruction attempt hit Windows MAX_PATH before apply. The
second detected only automatic CRLF conversion (normalized bytes equal), not a
source delta. Both scratches are retained. The final reconstruction uses a new
short temporary directory and command-scoped autocrlf=false for apply, without
changing system settings or the task's source files.
Repository-wide regression, deployed image, live runtime recovery and AI semantic
evaluation: **NOT RUN**. Maven used cached dependencies and compiled application/
test sources; no dependency installation occurred.

The native Qdrant fixture used existing image 1.17.1 and the project's real Java SDK
adapter. Injected transport errors used client-future stubs; they prove controlled
error/log behavior, not an observed VPS network cause. Synthetic vectors are not
Gemini results. No Postman HTTP simulation was used for the gRPC/SQL boundaries.

## Investigation and remaining work

Read-only historical evidence found five new ACTIVE publications (45/71 chunks),
KB04 LEASE_EXPIRED (14 chunks), KB07 VECTOR_UNAVAILABLE during VERIFY (12 chunks).
The reproduced heartbeat bug is compatible with KB04, but no historical exact lock
holder is established. KB07 failed with a still-valid lease; its old error does not
identify which gRPC call/status failed. Local native batch success must not be
represented as proof of production recovery.

Persistent contention, or contention in unchanged phase/progress/completion guards,
can still prevent completion and require normal fenced recovery. BUSY does not
promise eventual success. A later guarded live retry should identify the transport
operation/status if it fails again, then verify the two exact publication manifests.
Only after all seven new publications are independently ACTIVE/verified should old
corpus cutover and evaluation snapshot freezing proceed under reviewed scope.

## Review packet and protected work

`candidate.patch` includes tracked and new task files; `docs-thesis.patch` is an
unapplied proposal against the approved docs revision. Dirty shared docs and frontend
checkouts were not edited by this task. The 41 protected backend staged paths and
their binary diff hash match baseline; task index remains empty, HEAD unchanged.
Own PostgreSQL/Qdrant fixtures are stopped after tests; volumes retained. No provider
call, live mutation, retry, deployment, staging, commit, push or PR was performed.

See `INVESTIGATION.md`, `CANDIDATE-MANIFEST.json`, `VERIFICATION.json` and
`FINAL-SEAL.json`. Human review is required before staging/commit/push under the
repository policy. Merge and deployment remain human-controlled.
