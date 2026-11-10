# Test results delta
Task-only successor/delta proposal for HUMAN review; canonical dirty docs unchanged.
KNOWLEDGE-IMPORT-001, backend working tree on `be/KNOWLEDGE-IMPORT-001-multiformat-draft`, base `bacbff3d09136f4a0ee600a8ac23d0989ff9601b`.
Approved C0-v2 D01–D10: `f7f91ddbedd2dcf24dc31de3712c6ef951fa5442b3a71bbb25973ec075a3f6a8`. The normative packet is unchanged.
Import OFF. No real migration/provider/commit/push/PR/merge/deployment.

Final import run `E-import-final-08`: 120 PASS / 0 FAIL / 0 ERROR / 0 SKIP.
Broad offline run `E-broad-offline-final`: 1031 PASS / 0 FAIL / 0 ERROR / 2 SKIP.
The broad selection excludes import classes; overlapping earlier attempts are not added to either total.
Exact XML, input hashes, failure history and I01–I74 limitations are in `E:/CTU/LuanVan/verification/knowledge-import-001-implementation-2026-11-09`.

Import integration ran with the owned non-superuser/NOCREATEROLE/NOBYPASSRLS runtime
role. The final broad suite used a separate NOSUPERUSER/NOBYPASSRLS role with
CREATEROLE solely for historical role/ACL test fixtures. No real service or user database was used.
Exact JAR probes on Windows/Linux verify supported extraction, matching text hashes,
15s child deadline/reaping,0700/0600 or Windows ACL scratch and original-file cleanup.
Runtime response keyword checks are an offline supported-schema check, not a full
JSON Schema/OpenAPI metaschema certification. See HTTP-SCHEMA-final-source.json.
Earlier failed compile, fixture and runtime attempts are retained and not relabeled PASS.
SKIP and NOT RUN cases are named in TEST-SUMMARY/acceptance evidence.
