# Thesis follow-up: catalog readiness context — 2026-11-04

Evidence ID: `RAG-INT-001-RDY-20261104`. Status: implementation/review candidate;
runtime deployment and scientific/agronomic conclusions are not established.
This is a task-owned proposed addition for the shared thesis feature log, test
register and evidence catalogue. The dirty canonical documentation checkout was
not edited.

## Requirement and observed problem

The system must authenticate the approved publication catalog before enabling
the API or governed consumer. A correct database must be accepted independently
of whether its schema is visible in a connection's `search_path`. The supplied
startup stack ends at `PublicationCatalogReadiness.require` with
`publication_schema_not_ready`. Earlier disposable probes reproduce rejection
of an exact worker B catalog when the target schema is visible; changing only
query context to `pg_catalog` makes that same catalog pass. PostgreSQL deparser
output can otherwise omit schema qualifiers and break exact string comparison.

Initial source: feature commit `960188eb21c5ffb3b81811db951cbe7e5c562564`, whose
complete tree equals backend main merge `a4c62331661ea8fa90f1f170204d1c11db058801`
observed through GitHub MCP on 2026-11-04. Dedicated fix branch:
`be/RAG-INT-001-readiness-context`. No Issue/fix commit/PR is invented.

## Implementation and decisions

`PublicationCatalogContext` runs the unchanged catalog/privacy queries on one
borrowed JDBC connection with transaction-local `pg_catalog` visibility. It
rolls back its own metadata transaction, or uses and rolls back a private
savepoint inside a caller-owned JDBC transaction. Earlier caller writes and
local settings remain intact. Cleanup failure is rejected and the connection
is aborted rather than returned as successfully restored. No stored verifier
is executed by application readiness and no database schema is repaired at startup.

The evidence generator pins the same deparser context and normalizes both sides
of the approved body comparison for LF/CRLF equivalence. Generated SQL Editor
apply resources normalize transport before parsing the original SQL payload.
The previously approved foundation/worker function bodies, catalog manifests,
roles, API, DTOs, publication state machine and permission rejection rules stay
unchanged. No source selection, IoT interpretation, Hard Alert, AI algorithm,
model provider binding or firmware behavior is changed.

## Verification and evidence distinctions

The named results and exact commands are recorded in
[READINESS-CONTEXT-FIX.md](READINESS-CONTEXT-FIX.md) and the local evidence packet
`E:/CTU/LuanVan/verification/rag-int-001-readiness-fix-2026-11-04`.

Verification uses a separate PostgreSQL 17.11 database, non-superuser test role,
randomly named schemas, synthetic data and mocked providers. The initial ten
context/fault probes passed; startup cases explicitly cover enabled API and a
visible target schema for A and B. Final focused/regression results must be read
from that report rather than summed across overlapping runs.

The HUMAN separately reported two nullable/no-default JSONB evidence columns
on the target database. This is HUMAN-supplied schema evidence, not an agent
query of Supabase or proof of the new image's runtime acceptance. Earlier
LF/CRLF and ACL/search-path failures remain historical evidence; they are not
deleted or recategorized as successful migration attempts.

## Limits and next traceability update

No live provider calls, target database migration, deployment or actual-image
rollback rehearsal is performed by this remediation. Startup success in
isolated fixtures is technical compatibility evidence, not a measurement of
RAG answer accuracy, data-loss guarantees or agricultural validity. Worker,
activation and reader stay disabled by default. Add real fix commit/PR/image
and runtime acceptance references only after those events occur and are verified.
