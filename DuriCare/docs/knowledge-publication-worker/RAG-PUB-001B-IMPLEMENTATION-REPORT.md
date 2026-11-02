# RAG-PUB-001B — publication worker implementation report

> Historical initial handoff below. Independent review requested F1/F2 recovery
> corrections; this initial35-file candidate and856-case run no longer bind the
> corrected working tree. The current diff, source-bound results, preservation
> checks and remaining gates are in `RAG-PUB-001B-REMEDIATION-REPORT.md` and
> `E:/CTU/LuanVan/verification/rag-pub-001b-remediation-2026-11-01/`.
> Initial sealed evidence remains unchanged at its original external location.

**RAG-PUB-001B WORKER READY FOR HUMAN REVIEW** — uncommitted backend candidate, 2026-11-01 Asia/Bangkok. Prompt03 only; no production/Git publication authority.

## Authority and immutable dependency

Latest HUMAN “oke bắt đầu” confirms the explicit Prompt03/worktree/main/offline/disposable scope question. Separate HUMAN-APPROVAL.json and SHARED-TASK-RECORD.json record authority; approved D01–D06 packet SHA256 `d8d3fc8685eb70e17de3b244a7cce390bf92e389717a38eb0705ff44e329043e` is unchanged. Disabled ADMIN JWT HTTP401/domain403 clarification is inherited, not rewritten into the packet.

Worktree `E:/CTU/LuanVan/duricare-worktrees/rag-pub-001b-worker`, branch `be/RAG-PUB-001B-worker`, fixed verified backend main `80ac19e3614d13ce8b86ed6a69742a282e561e43` (integrated A/PR18). The older A worktree and its original candidate/report are preserved; not copied as a dependency. GitHub MCP main observations and times are in remote-baseline.json/remote-final.json. FE main `d08482238f45d30d87a1f052bf7df84eb50479dd`; approved shared docs3903e3a3adc3e5a7dd74583012bdda32c618b995 from P0 verified packet. Docs13705fec and backend referenceac9bcae remain reference-only. Latest docs main does not approve new contracts. Baseline policy, relocated instructions, DuriCare/SKILL and shared/domain packet were explicitly loaded; instruction files unchanged.

## Implementation completed

- Separate explicit worker SQL bridge after unchanged A expansion: same five tables/entities/columns/FKs/indexes, extended canonical/guard/coherence functions, snapshot/point-ID/receipt helpers and authenticated pinned worker catalog. No backfill, new enum/REST contract, old GOV/IoT SQL rewrite or implicit migration. Preflight authenticates A/B verifier before execution, requires exact owner/catalog, locks publication tables transactionally and rejects unknown helpers/drift/partial prerequisites. Strict repeat, grants/RLS/security/body/options checks fail closed. Catalog expected definitions derive from pinned A plus reviewed templates; actual disposable PG independently compares them.
- Transactional worker store uses PG time,120s leases,30s renewal, owner/fence/run CAS and global source→revision→head→sorted publications→job→run lock order. Candidate hints are bounded100/refreshed under locks. Every claim creates fresh UUID/fence/run and append-only event. No network inside PG transactions (REQUIRES_NEW,10s timeout). Claims, proof and activation audit failures roll back atomically.
- Worker validates exact immutable APPROVED snapshot, embeds only exact allowlisted content, uses deterministic per-run point IDs, writes isolated governed namespaces and verifies complete IDs/set/count/payload/hashes/fingerprint/finite dimension. Independent PG verification seals canonical receipts. No HTTP200-only or collection-total proof. New run after lease loss prevents old workers overwriting accepted namespaces.
- Concrete Spring AI2.0.1 embedding and Qdrant SDK1.18.0 adapters compile against cached actual APIs and are tested with mocks. Native calls have30s deadlines, explicit wait/readback, null metadata and exact publicationId+indexRunId filters. No create-collection/delete-all/legacy VectorStore.add path. Adapters are deliberately not automatically bound to legacy/provider beans; unique explicit verified bindings are a startup/release gate, not proof of real model revision availability.
- Calls run in a bounded two-thread executor; timeout cancels the future, but uninterruptible external writes can still create orphans. Dedicated ready-event poll/reconciliation executors avoid blocking existing IoT/Agent scheduler; separate heartbeat. Reconciliation every60s handles expired claims, due retries and orphan cleanup after10min grace with100 hints/tick and one-live-job rule. Threads/resources close on shutdown, no new provider startup calls.
- Transient backoff30/60/120/240s, max5 persisted claims including expiry; permanent snapshot/privacy/fingerprint mismatch fails. Explicit ADMIN retry creates linked jobs and preserves manifest/history. Revoke commits PG first, clears target pointer/cancels/fences/seals in-flight runs and queues exact cleanup without waiting on network. Cleanup freezes finite run targets, verifies absence, rejects foreign/current/accepted/wildcard targets and repeats orphan reconciliation after stale repopulation.
- Activation transaction/replacement/event/outbox logic is implemented and exercised only with explicit fixture flag+gate overrides. **Real runtime activation and reader opt-in still fail startup; shipped gate always denies.** Both activation flag and gate must permit progress. Default verified result is WAITING_GATE/VERIFIED/PENDING, phaseACTIVATE, cleared lease, unchanged head.version. Gate opening requires a fresh run/rebuild; exhausted jobs fail instead of consuming a sixth claim. No governed consumer or GateA/B integration/evidence columns are added.

## Actual compile and test evidence

Final exact-candidate run: `runs/20261101-133350-Regression`; metadata UTC start `2026-11-01T06:33:50.8795125Z`, finish `2026-11-01T06:40:54.0313006Z`. Command:

```powershell
powershell.exe -NoProfile -File E:/CTU/LuanVan/verification/rag-pub-001b-worker/Run-Tests.ps1 -Suite Regression
```

Maven `-o`, `*Test,!DuriCareApplicationTests,!*LiveTest`; synthetic fixtures/mocked providers, localhost HTTP and disposable PostgreSQL17 database `duricare_rag_pub_001b_test` at127.0.0.1:55449. Test role is non-superuser/non-bypass; no real .env loaded/copied. No production IoTLab/MQTT/Telegram/LLM/embedding/OCR/Qdrant service test. Final container inspection confirms PostgreSQL17.11, non-superuser/non-bypass test role and only public schema remaining after fixture cleanup. Only the verified task-owned container was stopped; its container/volume are retained (disposable-final-state.json).

**856 total = 854 PASS / 0 FAIL / 0 ERROR / 2 SKIP.** Named class/case results and skips: NAMED-TEST-RESULTS.md, test-results.json and raw XML/native logs. Final source binding: 424 main/test/pom inputs identical before/after and match current exact files; docs/evidence finalized afterward. Overlapping targeted/regression runs are not added as unique coverage.

Coverage includes packageA/GOV/identity, existing BE-002/IoT/IOT-003/IOT-004/Hard Alert and legacy Agent/RAG/fallback/scheduler regressions. New worker assertions cover competing/independent claims, stale owner/fence/lease/progress, backoff/budget, ambiguous upsert, crash before/partial/full upsert and after verification/activation commit, wrong/private/extra/nonfinite readback, independent forged-proof/history/event rejection, gated rebuild/replacement rollback, revoke while external call is blocked, cleanup outage/retry and orphan repopulation/reconciliation. A separate unit test waits for the actual30s timeout and cancellation; no real provider is used.

Lease/grace tests explicitly backdate timestamps in disposable fixtures with exact triggers temporarily disabled/restored, then exercise real CAS/recovery. They are not120s/10min elapsed-time or process-kill/soak evidence. Positive activation tests override both flag and gate only in fixtures; no real consumer/release gate is installed. Worker PG values and selected detail responses are observed; not every run/job assertion is a separate HTTP polling request.

SKIP: opt-in browser evidence and opt-in pristine A catalog capture. NOT RUN: excluded DuriCareApplicationTests/live suites, frontend/browser visual suite, actual Qdrant server/real providers, real lease/grace soak, old deployed image/backup restore, real DB migration, governed reader/GateA/B acceptance and deployment. Expected injected/startup exceptions in logs are assertions, not hidden test failures. All actual run attempts are retained with status; no assertion was reduced to obtain green.

The foundation test's former worker-unavailable case is intentionally updated for B: worker requires API and verified startup bindings/bridge, while activation/reader rejection assertions remain. All other existing test method bodies are preserved (fixture-preservation.json). Production changes are restricted to publication readiness/config/revoke plus new worker classes/resources; legacy ingestion/retrieval/security/IoT/business logic and deployment/dependencies are unchanged.

## Exact review artifacts

Root: `E:/CTU/LuanVan/verification/rag-pub-001b-worker`.

- changed-files.json: exact changed/new repository paths/raw byte hashes; candidate.patch includes tracked/untracked files from fixed base; candidate-stat.txt summarizes actual diff. diff-validation.json binds whitespace/apply/reverse/reconstruction checks. No staging/commit/push/PR/merge/Project/deploy action.
- preservation.json:16 workspace snapshots compared. Original backend HEAD/source/status and41 staged entries/patch remain unchanged; raw index byte hash drift is recorded, without assigning a cause. Concurrent content changes in fe-rag-publication and canonical docs are observed against entry and left untouched. Raw per-workspace FAIL checks remain visible; overall core-preservation status explicitly carries this external-drift caveat, not an all-workspace byte-identity PASS. Approved packet/A/P0 artifacts remain unchanged and only the authorized worktree is added. Preexisting protected whitespace findings remain separate from clean task diff.
- acceptance-evidence.json / ACCEPTANCE-EVIDENCE.md conservatively map all66 approved cases. Supporting PASS assertions are not full release acceptance; RET/FE/later integration remain NOT RUN. Normative matrix unchanged.
- per-run raw XML/log/HTTP/source manifests; artifact-manifest.json and deliverable-hashes.json bind external evidence independently from repository code. Generated legacy regression outputs are retained externally; tracked reading-display output restored to baseline.
- docs-task-only.patch/docs-follow-up-manifest.json append task/thesis register entries and sanitized summary against immutable reference13705fec. Dirty canonical docs and prior P0/Prompt01/A patches are unchanged; reconciliation is a separate docs review.

Executable review SQL, migration/recovery limits and adapter/FE handoff are in this directory and src/main/resources/db/knowledge-publication-worker.sql. No real SQL executed. All four YAML defaults remain false; Hibernate validate/SQL init never preserved and exercised before/after expansion/bridge. No two nullable knowledge_evidence columns or new public provenance DTOs in B.

## Release/rollback limits and proposed HUMAN commits

Required future gates: exact target/PG engine/owner/role graph, backup/restore/image rehearsal, compatible operator rollout, isolated collection/index provisioning and real model revision/credentials/licensing acceptance; explicit adapter bindings; backlog/soak monitoring; separately implemented/reviewed governed consumer GateA/B/evidence schema before activation. Prompt04 is not authorized/dispatched. No real provider availability or scientific validity is inferred from mocks/professional approval.

Rollback retains B schema/functions/jobs/runs/events/receipts and uses B-compatible code with coherent flags. Old A enabled publication API recognizes only A verifier and fails closed on B catalog; it is not a compatible revocation/diagnostic rollback image. No destructive down migration/function downgrade is offered. Old image/restore/operational rollback NOT VERIFIED; no zero-data-loss, anti-DBA or exactly-once external-effect guarantee. P0 historical manual16 stays7PASS/6PARTIAL/1SKIP/2NOT_RUN; deployed artifact/datasource NOT VERIFIED.

Suggested later HUMAN commit decomposition: (1) explicit worker bridge/catalog/generator and migration/readiness tests; (2) transaction store/worker/adapters/default-deny lifecycle and PG/concurrency/recovery tests; (3) implementation/handoff/migration/evidence and docs/thesis follow-up. Review full cohesive diff before splitting; no commits or PR created. Commit/push requires separate post-report approval.
