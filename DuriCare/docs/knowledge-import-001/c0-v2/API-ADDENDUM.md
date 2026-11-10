# Import API addendum1 — PROPOSED / NOT_GRANTED

All routes below new; existing manual Knowledge DTO/routes unchanged. Bearer auth,
no-store responses. No new CORS/custom idempotency header. API-SCHEMAS.json and
openapi.json plus examples.json are the wire packet; CONTRACT takes precedence
for lifecycle/transaction rules. No endpoint exists yet at C0.

| Method | Path | Input | Success |
| --- | --- | --- | --- |
| GET | /api/knowledge/imports/capabilities | none |200 Capabilities, enabled false if OFF; static limits/formats, never filesystem diagnostics |
| POST | /api/knowledge/imports | multipart one file part only |201 PreviewSession, Location /api/knowledge/imports/{id} |
| GET | /api/knowledge/imports | page default0,size default20,max50 |200 own SessionPage, metadata summaries only |
| GET | /api/knowledge/imports/{id} | UUID |200 PreviewSession incl full extraction only READY; terminal Tombstone/consumed receipt |
| DELETE | /api/knowledge/imports/{id} | query version integer>=0 |204 READY cancellation; already-CANCELLED replay204, consumed409, expired410 |
| POST | /api/knowledge/imports/{id}/confirm | ConfirmRequest JSON |201 ConfirmReceipt first commit;200 same key/body replay; Location existing /api/knowledge/sources/{sourceId} |
| GET | /api/knowledge/revisions/{id}/import-provenance | UUID |200 ProvenanceView or200 origin MANUAL with document/snapshot null |

No list of other actors' sessions, import polling job endpoint, original file
download, remote URL upload, existing-revision import or activate endpoint.
No eager multipart parse before authorization/admission. Upload request has no
additional text metadata; edit/confirm follows preview.

## Permission matrix

| Actor | Capabilities / own preview list/get/cancel | Upload / confirm | Durable provenance GET |
| --- | --- | --- | --- |
| anonymous/invalid/disabled JWT |401 |401 |401 |
| OWNER / system identity |403 |403 |403 |
| enabled ADMIN |own only; foreign404 |own only; current domain recheck |any source already visible by existing governance rules |
| enabled VERIFIED EXPERT |own only |own only; verified rechecked after extraction and at confirm |own source only; foreign404 |
| enabled PENDING/SUSPENDED EXPERT |own previously created session; foreign404 |403 before body parse/lookup |own source only, consistent with existing draft read |

Enabled role/actor changed after JWT filter ->domain403 (the next invalid/disabled
JWT request still401). ADMIN does not override temporary-session ownership.
Capabilities remains available when flag OFF to eligible roles; every other new
route503 import_disabled while OFF. Existing manual routes keep existing behavior.
ON with bad schema/config/storage must fail startup readiness; runtime failures503.

## DTO rules

All version/sequence/counts are JSON integers, no coercion; UUID lowercase canonical;
UTC timestamps ISO-8601. Unknown/duplicate/repeated singleton query keys400.
All documented nullable keys present as null; collections arrays. Page stable
createdAt DESC,id DESC, repository-filtered actor scope, page>=0,size1..50.
No field/raw parser messages expose server path or original document in errors.

PreviewSession returns id/version/state/timestamps/file/extraction/proposals/
chunkingStatus/receipt. READY has extraction and proposals (possibly empty only
if MANUAL_REQUIRED), receipt null. Terminal states have extraction null, proposals[];
CONSUMED has frozen confirm receipt, CANCELLED receipt null. EXPIRED is a summary
state only; own GET returns410 Error, not PreviewSession. File summary
contains sanitized display name/media/bytes/SHA, never raw filename/path.

ConfirmRequest = requestId, version, reviewConfirmed literal true, metadata,
chunks, bindings. metadata uses existing Metadata shape and validation; imported
title/sourceType/topic must be chosen explicitly. Each chunk has clientChunkKey,
title/topic/stage/content/originalExcerpt/locator/applicabilityNotes/measurementNotes;
no chunkId/server state/tier assessment/hash/model fields. The adapter calls
existing draft create with chunkId=null. Server maps resulting ordered chunkIds
back to clientChunkKey; no invented pre-saved UUID.

bindings exactly one per clientChunkKey, selectedSpans[], locatorStatus requested
EXACT_SPAN/USER_VERIFIED/UNVERIFIED. Spans identify segmentId and0-based UTF-16
start/end, end exclusive, valid/surrogate-safe; max100 spans/binding. Empty spans
allowed for fully edited/new text but cannot get EXACT_SPAN. Backend verifies
EXACT_SPAN against actual normalized stored text/locator, otherwise400
invalid_binding; never silently upgrade status. USER_VERIFIED explicit actor
assertion not expert review. File lineage retained with UNVERIFIED when inaccurate.

Canonical confirm digest = SHA256(DURI-IMPORT-REQUEST-1 compact fixed-key JSON of
route importId, actorId, requestId, version, reviewConfirmed, original submitted
metadata/chunks/bindings). Arrays retain order, null explicit, UTF-8, no NFC;
keys ordered as schema, reject lone surrogates. Existing DURI-PUB-C14N-1 remains
unchanged; new digest is a separate version. Store post-validation normalized
metadata/chunks digest separately for saved-state snapshots. Retry digest compares
original inputs, not a newly normalized/reordered body.

## Errors and precedence

401/403 -> existing {error:unauthorized|forbidden}. Others use
{error,code,message,fieldErrors}; fieldErrors[] may be empty; codes stable for FE.
No extraction/body snippets in message. Auth/role ->flag/readiness ->ownership for
known ID ->state/expiry ->version/key ->body/domain validation. Upload checks
permission/readiness before multipart; malformed route UUID400 only after auth.
Session ownership failure404 before expiry/consumed details. Max-body middleware
may413 before semantic JSON errors; never before authentication/admission.

| HTTP | Codes / semantics |
| --- | --- |
|400 |invalid_request,invalid_multipart,missing_file,empty_file,multiple_files,unsafe_filename,invalid_utf8,invalid_binding,validation; field paths for confirm |
|404 |import_not_found/revision_not_found; foreign indistinguishable from absent |
|409 |stale_version,import_consumed,idempotency_conflict,invalid_transition |
|410 |import_expired for own retained tombstone only |
|413 |file_too_large,request_too_large,extracted_text_limit,page_limit,segment_limit,docx_expansion_limit |
|415 |unsupported_format,media_mismatch,unsupported_docx_profile |
|422 |pdf_corrupt,pdf_encrypted,pdf_no_text,docx_corrupt,unsafe_document,extraction_timeout,chunk_boundary_unsupported only if no complete usable extraction; successful full extraction may instead be MANUAL_REQUIRED |
|429 |import_busy,too_many_previews; Retry-After5 seconds |
|503 |import_disabled,import_schema_not_ready,import_storage_not_ready,import_worker_unavailable,import_cleanup_failed |
|500 |internal_error safe generic; zero partial draft/session commit |

No-text PDF response code pdf_no_text with fieldErrors[0].code OCR_REQUIRED:
the UI explains manual text/OCR outside this feature; no automatic provider call.
Parser memory/process crash ->422 unsafe_document if deterministic input refusal,
503 import_worker_unavailable if worker capability/circuit failed. Internal root
cause recorded by class/safe code only. No retries of parsing inside same upload.

## Exact edge rules and digest encoding

No non-whitespace extracted text in TXT/MD/DOCX =>422 no_extractable_text; PDF
keeps pdf_no_text/OCR_REQUIRED. Successful extraction must meet serialized2MiB
child/result bounds as well as text/segment limits; overflow413 segment_limit.
TXT declared MIME text/plain; MD text/markdown or text/plain normalize to
text/markdown; PDF application/pdf; DOCX only its full OOXML media string.
All allow missing/application/octet-stream only with positive supported-content
validation. No text/html,application/zip,application/msword or macro-enabled MIME.
TXT versus MD is syntax-indistinguishable: after strict UTF-8/binary checks the
extension selects the adapter; never claim content sniffing proves authorship.

EXACT_SPAN uses selected spans in extraction order, no duplicates/overlap; join
with LF, apply only existing GovernanceValidation.strip(), then require actual
saved content AND originalExcerpt equal the resulting text, and locator equal
the server-generated locator/range. A span covers selected UTF-16 code units in
one segment, using absolute full-text offsets within that segment's bounds.
USER_VERIFIED requires nonempty locator; UNVERIFIED may have empty locator.
Full-document extraction coverage need not be exhaustive: omissions are derived
from selected intervals and recorded as omittedUtf16Units in snapshot metadata,
not hidden or passed as a claim that saved chunks reproduce the full file.

Canonical digest bytes are ASCII `DURI-IMPORT-REQUEST-1` + LF + compact JSON UTF-8,
no trailing LF. Outer key order importId,actorId,requestId,version,reviewConfirmed,
metadata,chunks,bindings. Nested key order is properties order in API-SCHEMAS.json;
arrays preserve input order, all nullable keys explicit. UTF-8 non-ASCII characters
are literal; escape quote/backslash and JSON control characters using lowercase
\\u00xx, with short escapes \\b/\\t/\\n/\\f/\\r for their values, no solidus escaping.
Integers base10, no exponent/leading zero/-0; reject lone surrogates. This is a new
import digest only. Snapshot metadata digest uses prefix DURI-IMPORT-METADATA-1
and normalized Metadata keys; chunks digest DURI-IMPORT-CHUNKS-1 and ordered stored
ChunkResponse keys. Include ALL stored metadata/chunk fields, not content alone.
Content/excerpt/file/extraction hashes are plain SHA256 of their own UTF-8/bytes,
without these JSON prefixes. No digest is a source-authority or expertise rating.

Consumed replay lookup precedes comparing current version1 with request version0:
same requestId and original digest returns200, no re-normalization against changed
draft. Same key/body on different import target409; key reserved only by commit.
On READY, mismatched expected version409; consumed other key409. CANCELLED repeat
DELETE accepts original version0 or retained current version1 and returns204;
other version409. GET own EXPIRED returns410, not a200 PreviewSession; the expired
state appears only in list summaries/error examples. Terminal transitions scrub preview and
set purgeAfter=transitionAt+30days; READY purgeAfter=expiresAt+30days.

Provenance Snapshot chunks permits0 because existing manual draft save may clear
all chunks; import initial confirm still requires1..20. STALE_SNAPSHOT is returned
when no matching live draft-save sequence or normalized metadata/chunks hashes
exist, including when hooks were disabled with import OFF. Existing revision
status/version changes alone do not fabricate a new extraction or assessment.
