# RAG-INT-001 readiness context remediation

**RAG-INT-001 READINESS FIX READY FOR HUMAN REVIEW**

Date: 2026-11-04, Asia/Bangkok. The supplied startup false rejection is corrected
in source and verified on final-source isolated fixtures. This is not a claim
that the new image has been deployed or accepted on Supabase.

## Outcome and scope

An exact publication catalog was rejected with `publication_schema_not_ready`
when the target schema was visible in the caller's search_path. PostgreSQL
deparsers omitted schema qualifiers, while the approved catalog used the
pg_catalog-only context. The supplied stack ends at
`PublicationCatalogReadiness.require`, matching the independently reproduced
case. This fix makes startup/API readiness independent of caller visibility
while retaining exact catalog, owner, privacy and function authentication.

There is **no additional schema migration for a database whose two evidence
columns are already present correctly**. The HUMAN supplied nullable/no-default
JSONB definitions for both agent_message and alert. That is reported target
evidence; Codex did not query or migrate Supabase in this remediation.

## Baseline and authorization

Dedicated branch `be/RAG-INT-001-readiness-context` uses the existing authorized
isolated worktree. Source base remains `960188eb21c5ffb3b81811db951cbe7e5c562564`.
Fresh GitHub MCP backend main was `a4c62331661ea8fa90f1f170204d1c11db058801`
(PR20 merge); every root tree/blob SHA equals the local base, so the complete
source trees match. No pull/rebase or merge was performed. FE main remains
`fda252e27b0ce8b97369d10ebbc7004e5c53925e`; docs main remains
`c7981df9ac6fe054d11449f7402141e7e9af2b0e` at discovery.

Approved shared packet remains revision
`3903e3a3adc3e5a7dd74583012bdda32c618b995`; nine-file contract aggregate remains
`d8d3fc8685eb70e17de3b244a7cce390bf92e389717a38eb0705ff44e329043e`.
Task instructions and approved workflow/thesis packet were loaded and hashed.
The HUMAN's ongoing startup/migration troubleshooting supplies the bug-fix
scope. Approval of the old candidate of 247 files does not approve publishing this new diff.

## Implementation

- New `PublicationCatalogContext` borrows one JDBC connection, uses transaction-local
  pg_catalog visibility and rolls back its own metadata-only transaction or a
  private savepoint in a caller-owned JDBC transaction. Earlier writes, caller
  savepoints, read-only state, autocommit, search_path and transaction deadline
  are preserved. Original query timeout/fetch-size/max-row settings are retained.
- `PublicationCatalogReadiness` runs its unchanged catalog/privacy comparisons
  through that scope. It still does not execute a stored verifier or repair DDL.
  Cleanup failure is rejected and JDBC abort is attempted rather than reporting
  successful restoration of a dirty connection; fault injection covers this path.
- The evidence SQL generator establishes transaction-local pg_catalog and
  normalizes both actual and embedded expected verifier body for CRLF equivalence.
  The schema change remains only the two previously approved nullable JSONB columns.
- A release generator produces `knowledge-publication-worker-apply.sql` and
  `governed-evidence-expand-apply.sql`. These normalize SQL Editor transport before
  parsing the original payload and establish the canonical catalog context.
  Foundation/worker bodies and catalog manifests are unchanged. New apply
  resources are LF-pinned; nothing runs them automatically.
- Release docs correct the legacy Qdrant initializer default: YAML defaults true,
  so a controlled release must explicitly set QDRANT_INITIALIZE_SCHEMA=false.
  App config, Docker/Compose, workflows, providers and credentials were not edited.

The transaction-local setting follows PostgreSQL17 transaction/savepoint
semantics ([SET documentation](https://www.postgresql.org/docs/17/sql-set.html));
JDBC transaction and abort operations use the Java17
[Connection API](https://docs.oracle.com/en/java/javase/17/docs/api/java.sql/java/sql/Connection.html).
Actual local dependencies were inspected: Spring JDBC7.0.8 and PostgreSQL JDBC42.7.11,
with existing Spring Boot4.1.0. No dependency was installed or changed.

## Actual tests

| Final-source check | PASS | FAIL | ERROR | SKIP |
| --- | ---: | ---: | ---: | ---: |
| Context integration and cleanup-fault probes | 11 | 0 | 0 | 0 |
| Broad offline regression | 931 | 0 | 0 | 2 |
| Publication/governed subset of that same broad run | 197 | 0 | 0 | 1 |

These rows overlap; do not sum them as distinct tests. Maven compilation passed.
Final-source runs bind all456 main/test/pom inputs before/after and match the
working candidate. Named methods and raw XML are retained in
`E:\CTU\LuanVan\verification\rag-int-001-readiness-fix-2026-11-04/final/NAMED-TEST-RESULTS.md`, with per-run JSON and Maven logs.

Commands (synthetic config is set by the evidence runner; no real .env loaded):

```powershell
powershell.exe -NoProfile -File 'E:\CTU\LuanVan\verification\rag-int-001-readiness-fix-2026-11-04/final/Run-Tests.ps1' -Suite Unit
powershell.exe -NoProfile -File 'E:\CTU\LuanVan\verification\rag-int-001-readiness-fix-2026-11-04/final/Run-Tests.ps1' -Suite Regression
```

New coverage includes enabled-API startup for A and B with visible target schema;
same-connection pool reuse; SQL and domain failures; caller writes/savepoints;
read-only caller; inherited transaction deadline; abort on cleanup failure;
LF/CRLF transport; repeat migration; historical null evidence; old writer.
Existing publication, worker/fencing/recovery, GateA/B, original F1/F2 probes,
BE-002, IOT-003, source identity, authorization, Hard Alert and AI regressions
are included in the broad run, with synthetic/provider-mocked boundaries.

Final skips:

- `ctu.project.DuriCare.expert.ExpertPhase1AIntegrationTest#browserEvidenceUsesRealPilotAccountsWhenExplicitlyEnabled`: No skip reason supplied in XML; retained as SKIP
- `ctu.project.DuriCare.knowledge.governance.PublicationMigrationTest#capturePristineDisposableCatalogOnlyWhenExplicitlyRequested`: System property [publication.capture-catalog] does not exist

Earlier source before the deadline addition passed10 context cases,
196 focused cases/1skip and930 broad cases/2skip. Those results are retained
under the packet's initial runs, but do not substitute for final-source results.
The first generator verifier attempt compared Windows catalog JSON bytes to Git
LF bytes and failed that harness assertion. The check was corrected to follow
the existing JSON resource LF/CRLF policy; pinned SQL remains byte-exact and
working input bytes did not change. Repeatability/payload checks now PASS.

## Exact diff, docs and protection

Full candidate, exact manifest, strict apply/reverse/reconstruction and final
source-binding evidence live in `E:\CTU\LuanVan\verification\rag-int-001-readiness-fix-2026-11-04`. `CHANGED-FILES.md` lists all files;
`candidate.patch` is the complete review diff. The task-owned thesis follow-up
records motivation, root cause, implementation, evidence IDs and limitations;
the dirty shared docs checkout is untouched.

Original backend feature/expert-role and its41 staged entries are protected;
staged binary diff SHA-256 must remain
`9b6792890c3a7820667852e85a204f30ea69603af2e794abae1bc43b5890f4bb`.
Final preservation, retained96 fixture table hashes, contract hashes and container
closure are recorded in packet final checks. No stage, commit, push, PR creation,
merge, production migration, provider call or deployment is performed here.

## Rollout and remaining gates

1. HUMAN reviews this new exact diff and test evidence, then separately authorizes
   commit/push. HUMAN creates/merges the fix PR under the existing CI/CD policy.
2. Build/release an image containing this fix. Existing correctly expanded DBs
   need no further SQL for the Java fix. Keep Hibernate validate and SQL init never.
3. Confirm the configured publication API starts against the verified target,
   then perform existing health/auth and read-only publication smoke checks.
   Keep worker, activation and governed reader OFF; this fix registers no providers.
4. Real provider bindings/shared fingerprint/collection acceptance, actual-image
   migration/rollback rehearsal, live activation/retrieval and consumer acceptance
   remain separate NOT RUN gates. No zero-data-loss or live-RAG accuracy claim.

If availability is required while awaiting a fixed image, a HUMAN-controlled
temporary KNOWLEDGE_PUBLICATION_API_ENABLED=false release configuration avoids this enabled-API
startup path while the other gates stay OFF. It disables publication API access
and is not a code fix; no runtime configuration was changed by this task.

Overall RAG-INT-001 remains partially implemented with named external/live gates.
This readiness fix is ready for source review, not a production-release approval.
