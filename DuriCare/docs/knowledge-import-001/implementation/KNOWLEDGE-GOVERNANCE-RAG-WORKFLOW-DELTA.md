# Workflow delta — import to DRAFT
Task-only successor/delta proposal for HUMAN review; canonical dirty docs unchanged.
KNOWLEDGE-IMPORT-001, backend working tree on `be/KNOWLEDGE-IMPORT-001-multiformat-draft`, base `bacbff3d09136f4a0ee600a8ac23d0989ff9601b`.
Approved C0-v2 D01–D10: `f7f91ddbedd2dcf24dc31de3712c6ef951fa5442b3a71bbb25973ec075a3f6a8`. The normative packet is unchanged.
Import OFF. No real migration/provider/commit/push/PR/merge/deployment.

1. Eligible ADMIN/VERIFIED EXPERT uploads one bounded supported file.
2. Backend extracts complete text in a private child, deletes original/scratch,
   rechecks actor and persists an owner-private READY preview (30min PG TTL).
3. User reviews full extraction/warnings, selects title/type/topic and edits chunks/spans.
4. Explicit confirm atomically creates one source/DRAFT, private immutable provenance,
   safe audit metadata and frozen retry receipt. It never overwrites another revision.
5. Subsequent draft saves/revisions append provenance snapshots. Changes invalidate
   chunk assurance; OFF/old-writer gaps are reported STALE_SNAPSHOT.
6. Existing submit/assign/review/decision/publication/indexing/activation contracts still apply.

Successful extraction, user draft confirmation, expert approval, publication,
indexing, reader admission and semantic quality are distinct evidence states.
Full private extraction/upload metadata are not appended to publication/AI DTOs.
