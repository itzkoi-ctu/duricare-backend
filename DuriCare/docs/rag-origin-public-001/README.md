# RAG-ORIGIN-PUBLIC-001

Fix the origin rollout failure observed on Supabase PostgreSQL17.6/public on2026-11-29. The original expansion/verifier migrations committed but exact catalog acceptance failed. Separately approved recovery preserved four new tables and five functions in a private holding schema, removed only the three new base hooks, and restored the existing backend. This change does not apply live SQL or change the running service.

## Scope and implementation

- Keep schema-qualified identifier normalization. Never replace bare public inside publication or publication_id.
- Compare all five origin function bodies with the exact packaged SQL after validated schema substitution. The metadata resource stores deterministic template-body hashes; OriginCatalogBridge computes the schema-bound expected hashes at runtime. Actual catalog hashes normalize only CRLF to LF. No deparsed function body is rewritten into a schema-neutral string.
- Read catalog metadata through the existing PublicationCatalogContext. It pins search_path to pg_catalog on the same connection, restores the caller transaction/savepoint/context and retains timeouts. It does not commit caller writes or change role/session defaults.
- Revoke inherited/default ACL grants on the four newly created private tables and five new functions, preserving owner privileges. Global default privileges, unrelated objects and existing legacy function bodies stay unchanged. The owner-only deployment profile remains required; a distinct application role still needs its reviewed profile.
- The operator renderer uses the same exact source binding. It rejects superseded resources, generates SQL only and never connects to a database.

No API/DTO, source attribution/public projection hash, embedding input, vector payload, ranking, model/provider setting, environment flag, MQTT behavior or CI/CD change.

## Verification surfaces

OriginPublicSchemaIntegrationTest uses a separate, marker-guarded loopback database for public; it never resets public in the shared integration database. Its PostgreSQL17 fixture reproduces Supabase-style table/function defaults under a non-superuser/non-BYPASSRLS owner. It checks public identifiers, exact readiness, default grants, preservation of unrelated defaults, caller transactions/context, and rejection of ACL/body/trigger drift and normalization-token substitution.

The populated legacy integration scenario also rehearses the observed private hold state, predecessor readiness and fresh forward expansion while comparing revision/publication rows and both preserved/new legacy inventories. This is local fixture evidence, not a successful live rollout.

The task report records fresh commands/results and historical failed attempts separately. Full provider-free regressions, operator SQL checks, packaging, protected-workspace checks and limitations belong in REPORT.md. Runtime Supabase/PgBouncer and live origin/corpus acceptance remain separate gates.
