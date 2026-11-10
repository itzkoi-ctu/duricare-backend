# Evaluation scope delta
Task-only successor/delta proposal for HUMAN review; canonical dirty docs unchanged.
KNOWLEDGE-IMPORT-001, backend working tree on `be/KNOWLEDGE-IMPORT-001-multiformat-draft`, base `bacbff3d09136f4a0ee600a8ac23d0989ff9601b`.
Approved C0-v2 D01–D10: `f7f91ddbedd2dcf24dc31de3712c6ef951fa5442b3a71bbb25973ec075a3f6a8`. The normative packet is unchanged.
Import OFF. No real migration/provider/commit/push/PR/merge/deployment.

Final import run `E-import-final-08`: 120 PASS / 0 FAIL / 0 ERROR / 0 SKIP.
Broad offline run `E-broad-offline-final`: 1031 PASS / 0 FAIL / 0 ERROR / 2 SKIP.
The broad selection excludes import classes; overlapping earlier attempts are not added to either total.
Exact XML, input hashes, failure history and I01–I74 limitations are in `E:/CTU/LuanVan/verification/knowledge-import-001-implementation-2026-11-09`.

Measurements demonstrate fixture-specific parser/lifecycle/privacy behavior and
regression compatibility. They do not measure domain truth, semantic retrieval
quality, OCR, immutable served provider revisions or live production data quality.
The child JVM is bounded-process isolation, not an OS filesystem/network sandbox;
same-OS-user/privileged operators are outside the scratch privacy boundary.
No zero-data-loss, instant remote lock release during partitions, total RSS bound
or production restore claim is supported. Retained tables and stale-snapshot
detection are compatibility behavior, not a tested production backup policy.
