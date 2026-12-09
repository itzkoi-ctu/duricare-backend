# Thesis proposal — canonical verification efficiency

EVD-RAG-C14N-20261210; local date 10 December 2026, Asia/Bangkok. Status Implemented/Tested in
isolated fixtures; production Verified and complete care feature acceptance remain Unresolved.

Requirement/motivation: retain source/receipt integrity while allowing bounded care adoption and
activation to finish. Initial merged base df7ebbc43f86580e0b9c850a9328747319302f5b (PR79) used repeated
UTF-8 string slicing in kp_canonical. The observed live adoption503 was tied by exact SQL/function
stack to canonical work; independent readback found no adoption, plan, receipt or task from that attempt.

Design/decisions: ordered one-pass string escaping, same DURI-PUB-C14N-1 bytes/hashes; two exact coherent
catalog bindings; explicit transactional apply/rollback and exact origin/privacy/catalog checks.
No API/schema shape or care decision rule changed. Code modules: knowledge/catalog and publication
SQL bindings. Tests bridge actual care services to actual governed repository on one datasource.

Challenges retained: memory-limited Windows compilation; CRLF transport normalization; pg_get_* visibility
under search_path; Spring/JDBC deadline versus PostgreSQL GUC; missing dependency in historical worker
fixture; role separation for privileged operator-only fixture seeds; UTF-8 runner result decoding.
These were diagnosed and corrected in source/tests/harness without modifying production settings.

Exact methods/results and named case evidence are in README.md and VERIFICATION.json. New scope 20/20
PASS includes function/catalog tampering, round-trip rollback, full canonical objects, representative
three-publication snapshots and actual adopt/activate/revoke rollback. Expanded latest class results
are composed only from disjoint named case IDs and explicitly distinguish corrected retests from the
initial failed run. Local timing is neither a production benchmark nor agronomic/semantic accuracy.

Stable evidence IDs: EVD-RAG-C14N-ROOT-20261210 (prior diagnosis/approved plan),
EVD-RAG-C14N-MIGRATION-PG-20261210 (19 cases), EVD-RAG-C14N-CARE-GATE-20261210 (real care/gate fixture),
EVD-RAG-C14N-REGRESSION-20261210 (named disjoint class outcomes), EVD-RAG-C14N-BUILD-20261210 (JAR binding).
Task branch codex/rag-canonical-efficiency-001. No new commit/PR yet. Shared immutable docs input
8a3115ee23976b13f48b54662ed18940917a8d4f; this is a task-local proposal, not a canonical docs publication.

Remaining: reviewed merge/deploy, separately approved production migration/readback and fresh bounded
successor where permitted. Numeric fertilizer, real irrigation, reminders and semantic quality are
not accepted here. Human approves academic conclusions. No sensitive raw production source/log data
or credentials are included in the review packet.
