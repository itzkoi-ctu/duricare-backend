# POSTGRES-IMPORT-CATALOG-COMPAT-002

## Problem and scope

PostgreSQL 17.6 → 17.12 logical restore changes the deparsed representation of four existing Import CHECK constraints. The old exact comparator rejects the restored catalog with `503 import_schema_not_ready`, although these four CHECK expressions retain their reviewed semantics. This follow-up only changes the binary comparator. It does not add a migration, change an API, modify feature flags, or change retention/receipt behavior.

`ImportCatalogRepresentations` copies the catalog and recognizes only four full restored definition strings, scoped to their table, constraint name and CHECK type. All remaining JSON fields still participate in the existing complete equality comparison. There is no runtime regex, cast stripping, expression rewriting, SQL evaluation or general SQL equivalence solver. Unknown representations remain refused. Function bodies, owner, ACL, RLS, validation, indexes, columns and trigger metadata are not normalized.

## Reviewed pairs

| Table | CHECK | Representation difference |
| --- | --- | --- |
| knowledge_import_document | knowledge_import_document_extracted_text_check | Flattened AND grouping; same 1–120000 character and 480000 byte bounds |
| knowledge_import_document | knowledge_import_document_parser_check | ARRAY varchar-to-text cast placement; same parser enum |
| knowledge_import_session | ki_session_shape | ARRAY cast placement; same receipt, preview, transition and retention conditions |
| knowledge_import_session | knowledge_import_session_state_check | ARRAY cast placement; same four states |

The exact pairs are in `src/main/resources/db/knowledge-import-catalog-representations.json`; canonical definitions must match the unchanged `knowledge-import-catalog.json`. The proposed aliases were captured from the isolated restored clone, not invented from a generic SQL transformation.

## Verification

New tests cover original/restored representations, non-mutating normalization, scope binding and refusal of semantic or metadata drift. PostgreSQL tests use a separate, explicit loopback database through `TestDatabaseGuard`; the runtime fixture role has no superuser, CREATEDB, CREATEROLE or BYPASSRLS powers. Real `pg_dump -Fc` on 17.6 and `pg_restore` on 17.12 are performed by the external test harness between the opt-in seed/verify phases. A retained, hash-bound pre-fix `ImportCatalog.class` is loaded separately to prove its source PASS/restored 503 behavior; the fixed comparator passes the same restored database. Source/target row counts and hashes are checked independently via psql.

Ordinary Maven test runs skip `ImportCatalogDumpRestoreIntegrationTest` unless explicitly enabled. To repeat the real round trip, supply separate test databases and `-Dpgimport.roundtrip=seed` or `verify`, `-Dpgimport.roundtripRecord=<synthetic record>`, `-Dpgimport.legacyClassFile=<reviewed old class>`. Between phases, dump/restore the generated schema from the source database to the target. Do not run both phases against the same database and call it a round-trip test. The old compiled class is external evidence and is not shipped in this repository or JAR.

Exact executed suites, individual cases, attempts and package hashes are in the task review packet under evidence ID `POSTGRES-IMPORT-CATALOG-COMPAT-002-20261202`. These are synthetic tests, not evidence of agricultural or AI accuracy.

## Rollout boundary

No SQL is required for this follow-up. The existing historical Import migrations, catalog JSON and catalog read-only query are unchanged; the prior origin/governance compatibility migration and verifier bodies are unchanged as well. After human code review and merge, the binary still needs independent acceptance against the VPS rehearsal database. Full application startup on that database and the final Supabase-to-VPS cutover require separate, reviewed runtime records. Do not infer their success from unit/fixture tests.

Rolling back this binary on a restored catalog can close Import readiness again. The fix does not change stored data, but that does not make rollback a proven service recovery. The live backend currently remains on Supabase for this task. No production DB operations, providers, deployment or cutover are part of this implementation.
