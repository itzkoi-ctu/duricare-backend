# KNOWLEDGE-IMPORT-001 implementation operations

Working-tree implementation of HUMAN-approved C0-v2 D01–D10, aggregate
`f7f91ddbedd2dcf24dc31de3712c6ef951fa5442b3a71bbb25973ec075a3f6a8`.
Approval is recorded separately in the implementation evidence directory; the
38 normative files, including their original proposal status, remain unchanged.
This document does not approve a real migration, enablement or deployment.

Import defaults OFF. No new environment variable is required while OFF. Keep
`KNOWLEDGE_IMPORT_ENABLED=false`; worker, activation and governed retrieval remain
under their existing independent flags. The feature creates no import runtime,
root, direct connection, child process or janitor while OFF. Manual draft writes
have no import hook/table queries while OFF.

The following settings are required only for a separately approved ON release:

| Environment variable | Meaning |
| --- | --- |
| KNOWLEDGE_IMPORT_ENABLED | Explicit opt-in; default false |
| KNOWLEDGE_IMPORT_PRIVATE_ROOT | Absolute private local root outside application/static paths; distinct per replica |
| KNOWLEDGE_IMPORT_ADMISSION_CONNECTION_MODE | DIRECT only |
| KNOWLEDGE_IMPORT_ADMISSION_JDBC_URL | Credential-free direct PostgreSQL primary URL, no query parameters; no main-datasource fallback |
| KNOWLEDGE_IMPORT_ADMISSION_USERNAME | Explicit admission role, matching the reviewed normal-channel principal |
| KNOWLEDGE_IMPORT_ADMISSION_PASSWORD | Private operator reference; never place its value in chat or topology evidence |
| KNOWLEDGE_IMPORT_ADMISSION_TOPOLOGY_FILE | Local regular JSON file conforming to the approved admission proof schema |
| KNOWLEDGE_IMPORT_ADMISSION_TOPOLOGY_SHA256 | SHA-256 of exact proof bytes |

The operator must verify the real direct route, cluster/database/schema/role,
capacity and TLS trust. A stable PID, successful advisory lock, vendor hostname
or a file containing DIRECT is not independent topology verification. Neither
PgBouncer session nor transaction/statement pooling is accepted for admission.
The normal application datasource may remain pooled. Production topology has
not been probed by this task. Do not reuse the synthetic test proof.

ON readiness checks the existing trusted GOV/GOV002 baseline and exact new catalog,
private-root ownership/ACL/modes and exclusive lock, installed lazy multipart and
Tomcat policy, pinned topology, same-primary session continuity and a credential-free
child probe. Storage is allowed only on the local filesystem types verified by
the implementation; unknown/network filesystems fail closed. Parser limits are
fixed policy, not arbitrary environment overrides. Heap bounds are not total RSS
or an OS network/filesystem sandbox.

Seven routes are defined by the unchanged approved API addendum. New responses are
no-store, and only creator-owned temporary sessions are visible, even to ADMIN.
The dedicated upload channel has two slots per JVM and one healthy-primary actor
lock. Recovery list/get/confirm/cancel use the normal transaction channel; a failed
upload channel does not itself prevent recovering a previously committed preview.

Original bytes are deleted before READY insertion. Native parser timeout, memory
failure, malformed input and observed disconnect produce no partial preview/draft.
Unconfirmed cleanup/connection/child work quarantines admission. Shutdown retains
the root lock while scratch cleanup is unconfirmed. Do not manually delete a root
or take over its lock while a process/child may still own it.

## Explicit expansion procedure for later operator review

No SQL resource is a startup initializer. Keep Hibernate `validate` and SQL init
`never`. New tables are JDBC-only. Never point the fixture commands at a real DB.

1. Separately approve the exact target, runtime/schema owner, backup/restore plan,
   artifact and new SQL hashes; keep import OFF and preserve current application flags.
2. Validate the lowercase schema identifier before substituting `__SCHEMA__` in the
   three new operator SQL files. Never interpolate an untrusted identifier.
3. Inventory historical rows/catalog/function bodies. Run
   `knowledge-import-precheck.sql` with stop-on-error. It verifies the existing
   catalog verifier bodies before invoking them; it does not repair a baseline.
4. Run `knowledge-import-expand.sql` explicitly under that separately approved
   schema-owner connection. It uses one transaction with timeouts, creates three
   private tables/four guards and validates the exact catalog before COMMIT.
   Existing import objects cause refusal; this is not an automatic partial-schema repair.
5. Run `knowledge-import-postcheck.sql`; compare historical row hashes and all
   old catalog/guard bodies against the target-specific pre-expansion inventory.
6. Review startup/rollback evidence and the exact JAR/platform results. An ON
   release additionally needs verified direct topology, TLS, connection capacity,
   private storage and operator enablement approval. No FE or provider gate is implied.

The SQL files are under `src/main/resources/db/knowledge-import-*`. The read-only
catalog JSON/SQL belong to this feature and do not replace publication catalogs.
Only disposable PostgreSQL execution is authorized by the current HUMAN approval.

## Compatibility rollback

Disable import through an explicitly approved configuration/restart operation;
drain admission, cancel/reap children, verify physical connections/locks and clean
owned scratch before shutdown completes. Retain all three tables and their data.
Do not DROP durable provenance or delete Docker volumes. Old/OFF manual writes may
continue without hooks; later provenance reads compare the live save sequence and
all stored metadata/chunk fields and return STALE_SNAPSHOT where appropriate.
Subsequent authorized saves append snapshots; changed or unproven chunks remain
UNVERIFIED. Frozen confirm receipts preserve their original IDs/content despite
later edits. No production backup/restore or zero-data-loss claim is made here.

The execution report, final manifest/patch and I01–I74 evidence are delivered under
`E:/CTU/LuanVan/verification/knowledge-import-001-implementation-2026-11-09/`.
Earlier failed attempts remain evidence; only explicitly identified final-source
runs may support readiness. Commit/push, real migration and deployment remain NOT GRANTED.
