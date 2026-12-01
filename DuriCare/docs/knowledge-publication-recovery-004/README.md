# KNOWLEDGE-PUBLICATION-RECOVERY-004 — completion DB budget

Candidate after HUMAN-approved continuation. Base:
2b1156ed4fb16fdb26acd1015fe5dfae41ddefb1 (main/PR49).
Branch: codex/knowledge-publication-completion-budget-004.
No schema/API/env/dependency/CI/CD or live configuration change.

## Reproduced problem

Independent KB07 read/log evidence recorded failures at COMPLETE with
TransactionTimedOutException after vector verification returned, before an
accepted receipt/activation committed. The generic VECTOR_UNAVAILABLE mapping
does not establish a Qdrant failure. All five claims eventually failed and the
publication remained PENDING; no extra live retry belongs to this task.

The same exception reproduces on unchanged main with complete origin/worker
catalogs, the actual activation gate, valid local verification receipts and
350 ms artificial delay per JDBC statement, for both 1 and 12 chunks.
This is a synthetic sensitivity test, not a hosted performance measurement or
proof that every historical failure had the same underlying slow SQL.

## Change

PublicationSchema and PublicationCatalogReadiness evaluate the existing verifier
authentication, origin expansion count, exact origin and publication catalogs,
and table/column/function/role/RLS/privacy predicates in one read-only statement.
The statement runs in the existing restored pg_catalog context with the caller's
deadline. OriginSchema shares only the comparison implementation. Every call
executes fresh checks; there is no readiness cache or untrusted verifier call.

MATERIALIZED CTEs retain the authentication/body hash and expansion count within
one statement snapshot. Partial origin expansion and every original validation
remain fail-closed. Foundation callers can accept the authenticated foundation
or worker contract; worker callers still require the worker hash. Packaged
SQL/catalog resources and their pinned hashes are unchanged.

Both schema checks in completion (initial and activation gate) still run.
Ownership, locks, lease/fence rechecks, snapshot validity, receipt validation,
atomic activation/deferred guards and event writes are unchanged.
Transaction timeout 10s, lease 120s, heartbeat 30s, per-provider call 30s and
maxClaims 5 are unchanged. Timeout is not a hard end-to-end acquisition/commit
limit. Slower servers or lock contention can still exceed it.

## Verification and limits

OriginWorkflowIntegrationTest contains the identical paired 1/12-chunk
completion test; PublicationBatchedReadinessIntegrationTest covers foundation,
worker, origin/no-origin, partial expansion, drift and privacy rejection.
PublicationSqlLatency is test-only and never measures hosted PostgreSQL.
See the separately sealed report for exact final named test results/skips,
source binding, package, protected workspace and fixture closure.

No external provider, chat benchmark, live retry, production migration or
deployment was run for this candidate. Human exact-diff review, commit/push
authorization, human merge/deployment, then independent runtime acceptance remain.
The result is not proof that all seven corpus publications are ACTIVE and is
not a Chapter 5 AI quality/entailment result.
