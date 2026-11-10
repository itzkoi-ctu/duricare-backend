# FE handoff draft — C0 PROPOSAL, do not implement or dispatch yet

HUMAN must approve the exact aggregate listed in SHARED-TASK-RECORD.json first.
Backend and Antigravity must read that same immutable packet/hash plus approval
reference; latest docs main is not its approval. Backend base bacbff3d09136f4a0ee600a8ac23d0989ff9601b;
observed FE main fda252e27b0ce8b97369d10ebbc7004e5c53925e. No FE edits made here.
This proposed handoff is prepared for C0 review; a later approval reference will
be recorded separately, never changing approved normative bytes to mark approval.

1. Read capabilities. When disabled, keep existing manual draft entry available.
   Eligible writers: enabled ADMIN or VERIFIED EXPERT; other roles/statuses cannot
   upload/confirm. A pending/suspended expert may inspect/cancel their own older
   preview. No ADMIN bypass for another user's temporary preview.
2. Pick one TXT/MD/PDF/DOCX. Display5MiB/100PDFpages/120000textunits limits, no OCR.
   Use multipart file only, bearer auth, no new custom header or remote URL option.
   Upload byte progress is browser transport progress, not extraction progress.
3. Wait for complete preview response; show original display name, extraction
   text, plain-text warnings, locators and suggestions. Reading order/layout and
   current-view DOCX limitations need user review; extraction is not expert approval.
   Do not render extracted Markdown/HTML as trusted markup or load its links/images.
4. PROPOSED chunks can be edited/split/merged. MANUAL_REQUIRED has complete preview
   and no partial proposal list; user builds1..20nonempty chunks. Require explicit
   title/sourceType/topic; stage remains nullable; no tier/authority guess. Request
   shape/limits/errors/examples come from API-SCHEMAS.json/API-ADDENDUM.md.
5. Keep one clientChunkKey UUID per edited chunk; bindings align exactly with keys.
   EXACT_SPAN only when actual text/excerpt/locator still matches extracted spans;
   edited attribution uses UNVERIFIED or explicit USER_VERIFIED with locator.
   Do not invent page numbers. reviewConfirmed=true acknowledges preview/omissions.
6. Generate requestId once for confirm; retain exact submitted body for retry.
   First success201, exact replay200 with original receipt even after later edits.
   Navigate to existing source/DRAFT using receipt.created/source IDs; no automatic
   submit/approve/publication/embedding. The original governance editor continues.

Persisted READY expires30minutes from server time; no sliding refresh. GET own list
can recover an upload response lost after commit, but a repeated upload can create
another preview, never another draft. Keep unsaved edits in page memory and warn on
navigation; server preview does not autosave them. Do not silently auto-confirm or
generate a new requestId after ambiguous failure. Reuse exact body/key or inspect
own session. Do not put private document text into URLs or browser analytics logs.

Browser abort cancels transport, not guaranteed server extraction. DELETE needs
known READY id/version, returns204; CONSUMED409, own EXPIRED410, foreign404. Display
expiry/consumed/stale-version distinctly. Busy429Retry-After5 can be retried by user;
parsing timeout422 is not a background job to poll. No streaming/cancel-job API.
Capabilities/readiness errors must not expose filesystem paths. Existing JWT401
and domain403 retain existing auth UX. New error codes localizable; no raw parser
exception content. No automatic OCR/provider fallback when pdf_no_text is returned.

Source provenance is a separate authorized view. CURRENT means hashes match the
saved revision, not correctness of expertise. STALE_SNAPSHOT identifies retained
historical lineage after old/OFF edits; show it honestly. Full extraction stays
private to allowed source readers and never becomes a public original-file link.

Post-C0 FE acceptance is a separate task assigned by HUMAN; nothing is dispatched
to Antigravity, committed, published or implemented by this draft handoff.
