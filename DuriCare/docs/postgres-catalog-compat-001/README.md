# POSTGRES-CATALOG-COMPAT-001

Scope: reviewed finite catalog representation compatibility after logical restore. No business/API/DTO/schema-table/role/flag changes; no automatic migration runner.

## Behavior

The binary accepts exactly the historical and compatibility korg/korg2 function bodies, authenticated from packaged resources. All other function attributes, owners, ACLs, RLS, trigger inventories and catalogs remain checked. The compatibility SQL uses a finite map of 29 complete definitions/expressions generated from reviewed source contracts. Java publication catalog comparison applies the same whole-string aliases only to constraint/index definition fields. It never strips arbitrary casts, edits literals, ignores predicates, or normalizes function bodies.

Historical SQL/resources stay byte-identical. `tools/generate_postgres_catalog_compat.py` regenerates three new resources without querying a database. Its regex is an OFFLINE generation step over checked-in trusted strings, not a runtime parser of catalog input. Database tests verify valid originals and deparsed/reparsed variants, plus rejection of malformed schemas. Unlisted representations continue to fail closed; this is not a general SQL-equivalence solver.

## Explicit operator rollout (not executed on live DB)

1. Review the full diff, test evidence, exact script hashes and target. Preserve the tested source snapshot and backups. Production migration and cutover require their own approval.
2. Deploy the new binary FIRST on the existing DB: it accepts historical verifier bodies, so a schema migration is not needed merely to run on the original representation. Old binaries do not accept the new bodies.
3. On an approved target only, substitute the reviewed lower-case schema for `__SCHEMA__` in `src/main/resources/db/postgres-catalog-compat-expand.sql`. Keep a transaction-capable direct connection. Owner-only preflight authenticates the two existing verifier bodies, attributes and private ACLs; unrecognized bodies abort. No business rows are changed. Two CREATE OR REPLACE replacements and postchecks are atomic; any error must roll back.
4. Verify OriginSchema, GovernanceSchemaCheck, GovernanceWorkflowSchema and PublicationSchema worker readiness with the new binary. SQL postcheck covers korg/korg2; it does not replace all Java catalog checks or application smoke testing. Validate data/privileges and the actual required runtime role separately.
5. On the isolated migration rehearsal, boot/smoke the application only under a separately approved no-provider configuration. Do not treat passing schema tests as full application startup or production acceptance.
6. Production cutover still needs a fresh write-stop snapshot, consistent three-datasource/TLS/topology changes, post-copy validation and an explicit rollback boundary before reopening writes. This patch performs none of those actions.

## Rollback

`src/main/resources/db/postgres-catalog-compat-rollback.sql` authenticates reviewed old/new bodies, requires the owner, and restores exact historical bodies in one transaction. It does not delete data or alter tables/grants. On a restored catalog it can intentionally make readiness fail again; do not roll back the binary expecting an old verifier to accept new representations. Restore old DB/schema state or remain closed until a separately reviewed plan resolves that state. After opening writes on a new database, merely switching URLs back can lose intervening writes and is not a complete rollback plan.

## Verification boundaries

The new focused tests use loopback PostgreSQL disposable containers and synthetic schemas/rows without starting Spring. Related HTTP regression suites can start a guarded local Spring test context with mocked providers. No production DB or real external MQTT/IoTLab/Qdrant/LLM is used. `PostgresCatalogCompatibilityTest` covers original/round-trip forms, exact legacy-body rollback, idempotence, negative schema and untrusted verifier rejection. `PostgresCatalogRepresentationsTest` covers complete-definition aliases and unknown-string preservation. `PostgresCatalogDumpRestoreTest` is opt-in via `-Dpgcat.roundtrip=seed|verify`, retains TEST-prefixed synthetic schemas for an external pg_dump/pg_restore driver, and is disabled in ordinary regression. The test datasource guard always applies.

Actual run counts, version/dump bindings, limits and full evidence are recorded in the human review report; historical logs are not fresh results. No new dependency or application flag is introduced.
