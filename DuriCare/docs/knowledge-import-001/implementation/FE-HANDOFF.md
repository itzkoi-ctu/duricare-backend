# FE handoff — implemented backend candidate, review pending
Task-only successor/delta proposal for HUMAN review; canonical dirty docs unchanged.
KNOWLEDGE-IMPORT-001, backend working tree on `be/KNOWLEDGE-IMPORT-001-multiformat-draft`, base `bacbff3d09136f4a0ee600a8ac23d0989ff9601b`.
Approved C0-v2 D01–D10: `f7f91ddbedd2dcf24dc31de3712c6ef951fa5442b3a71bbb25973ec075a3f6a8`. The normative packet is unchanged.
Import OFF. No real migration/provider/commit/push/PR/merge/deployment.

Use unchanged `../c0-v2/API-ADDENDUM.md`, API-SCHEMAS.json, openapi.json and examples.json
under the exact approved aggregate. No frontend files were edited or agent dispatched.

Show capability OFF without attempting upload. On supported deployments: one file
upload → complete private preview/warnings → user editing → explicit confirm →
existing DRAFT screen. Topic/source type are explicit user choices; authority is
never inferred from a filename. Display extracted text/Markdown as text, including
HTML syntax; do not use trusted HTML rendering. No automatic OCR fallback.

Use the approved 5MiB file/6MiB request/2MiB confirm,100page/120000UTF16/20chunk
limits and named error/warning fixtures. Successful previews are never truncated;
MANUAL_REQUIRED keeps the full text and requires manual chunk selection.

Preserve unsaved edits on navigation. Upload is synchronous, without a fabricated
job/progress percentage. Browser abort is best effort; DELETE cancels only a known
READY preview/version. Recover uncertain upload results through the own-session list.
Retry uncertain confirm with the SAME requestId and exact original body; a replay
returns the frozen initial receipt. Do not generate a new retry key or re-import to
edit a consumed source; use the existing DRAFT save API.

ADMIN can read durable source provenance under existing source visibility but may
not read another actor's temporary preview. PENDING/SUSPENDED EXPERT can read/cancel
own old previews, while upload/confirm remain forbidden. Handle401 separately from403,
404 ownership privacy,410 expiry,409 conflicts and429 retry-after5.
