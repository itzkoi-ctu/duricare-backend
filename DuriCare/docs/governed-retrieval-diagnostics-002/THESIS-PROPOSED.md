# Thesis proposal — governed retrieval fallback diagnostics

Evidence ID: EVD-GOVERNED-RETRIEVAL-DIAGNOSTICS-002-20261207. Status: Implemented / Offline Tested; Runtime cause Unresolved.

Motivation: a successful UI answer masked a failure of the governed knowledge branch and used a source-null legacy entry. The trace confirmed seven inspected candidates, but the catch-and-fallback implementation discarded its exception and made rejectedCount ambiguous. Source-path evidence does not establish agronomic validity of the65% recommendation or an ADMIN/OWNER ownership defect.

Base/main `969d24bbcb98a6b678bea69bab5a00e6f6044f9a`, branch `codex/governed-retrieval-diagnostics-002`, continuing in the previously approved clean task-owned checkout. Eleven shared docs were freshly hash-verified through immutable git show at approved `8a3115ee23976b13f48b54662ed18940917a8d4f`, including thesis/FEATURE_LOG.md and thesis/evidence/README.md. Dirty shared docs are not modified; this is a task-local proposal for later reviewed integration.

Design: preserve fallback/authorization/source ranking and all API/schema/env semantics; add safe diagnostics immediately at the three swallowed-error stages. Log phase, fixed exception/domain identifiers, SQLSTATE, elapsed stage time, requestId and counter reliability. Never log raw exception text or mark a fallback collector as rejected. The prior diagnostics remain; this update closes an earlier observability gap at pre-answer retrieval.

Testing method: real retrieval algorithm with mocked Qdrant/PG/gate faults. Three-stage injections reproduce legacy-only fallback and verify correlation/privacy/no extra retries/no changed collector state. Successful retrieval remains unchanged. Known domain errors, untrusted/null domain-code privacy and seven-candidate SQL timeout are tested. No new external dependency is required. Named results and final counts are in the implementation report; new counts are included in its regression total, not added again.

Runtime observation: bounded Docker logs read over SSH around the supplied request;42 backend and3 PostgreSQL lines, no listed SQL/pool/timeout markers. No SQL query, provider/model request, business write, container exec/restart or credential/configuration change. Lack of an error in that narrow window does not establish system health. The actual production exception remains unobserved until the new logger is deployed and a bounded reproduction is authorized. No academic quality, benchmark or correctness conclusion follows from fallback successfully generating an answer.

Unresolved: exact historical failure, production effectiveness of the new log, actual governed publication/vector readiness, UNKNOWN-source advisory policy and claim-level agronomic support. Human review/commit/push/merge/deploy are separate steps; no task commit/PR exists yet.
