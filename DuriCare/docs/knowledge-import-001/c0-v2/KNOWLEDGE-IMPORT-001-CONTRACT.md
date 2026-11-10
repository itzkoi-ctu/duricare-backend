# KNOWLEDGE-IMPORT-001 — C0 contract v2 — P1 successor

**PROPOSED / NOT_GRANTED / NOT IMPLEMENTED.** 2026-11-09 Asia/Bangkok.
Owner CODEX_BE; FE Antigravity; HUMAN approves this exact packet before backend
API/schema/dependency implementation. Frozen publication/governance packet stays
unchanged. This is a concrete additive import contract, not approval to deploy.

## 1. Chosen design and decisions to approve together

| Decision | Exact proposal |
| --- | --- |
| D01 | Synchronous bounded upload/extraction; persist a private READY preview only after full extraction and successful temporary-file cleanup. No async import queue. |
| D02 | Keep original bytes only in generated private temporary files; delete before returning a successful preview. No original file download, object storage, public URL, OCR or external fetch. |
| D03 | READY preview TTL30min from PG creation time, never sliding; one successful confirm creates exactly one new source/DRAFT. No import overwrite of an existing revision. |
| D04 | Seven additive bearer routes in API-ADDENDUM/OpenAPI. Session is strictly creator-owned, including ADMIN. Durable revision provenance follows existing source-read authorization. |
| D05 | Three new JDBC-only tables and append-only provenance guards in SCHEMA-PROPOSAL.sql. No new JPA entity; OFF startup must work before expansion. Preserve Hibernate validate/SQL-init-never and existing catalog checks. |
| D06 | Full normalized extraction/segments plus file metadata/hashes retained in private provenance on confirm; original file bytes not retained. Immutable normalized saved-draft hashes and per-chunk lineage snapshots on create/save/next revision. |
| D07 | UTF-8 TXT/Markdown, text-layer PDF and bounded Transitional OOXML DOCX. Deterministic paragraph/page/line chunks; topic/stage/type chosen by user, no authority inference. Exact parser/format policies below. |
| D08 | PDFBox3.0.8 core/io/fontbox plus commons-logging1.4.0, Apache-2.0, in a credential-free bounded child JVM. DOCX uses JDK ZIP/StAX, no POI/Tika/CommonMark/OCR/LLM. Pin dependencies as DEPENDENCIES.json; acquire only reviewed artifacts after C0, not now. |
| D09 | Hard child wall deadline15s; reap process after forced kill before cleanup/success. Heap256MiB/direct32MiB/metaspace128MiB are JVM bounds, not total RSS/sandbox guarantees. Concurrency2/JVM, direct connections2/JVM and1 authorized admission-lock holder per actor on the same primary; explicit loss/fencing semantics in ADMISSION-CONNECTION.md. |
| D10 | Opt-in import OFF. Conditional multipart limits and private root are explicit application configuration; no CI/Compose/JVM/deployment change here. Missing effective limits/storage/schema/worker capability or verified direct admission topology fails readiness when ON. Required post-C0 tests and rollout gates remain NOT RUN. |

## 2. Existing behavior reused, not bypassed

Verified main bacbff3d09136f4a0ee600a8ac23d0989ff9601b has
IKnowledgeDraftService/KnowledgeDraftService.create/save/nextRevision with
transactional actor/ownership/version checks and shared GovernanceValidation.
Existing JSON write limit2MiB; max20 chunks, content8000 UTF-16 units,
originalExcerpt12000, locator500, title300/chunk title200. Draft creation currently
allows empty chunks/content; import confirm adds a nonempty1..20 requirement
without changing manual draft API. Submission/review requirements stay unchanged.

ADMIN and enabled VERIFIED EXPERT may upload/confirm. OWNER/system forbidden.
Existing JWT invalid/disabled401 and domain recheck403 remain distinct. EXPERT
PENDING/SUSPENDED may read/cancel their own already-created preview, matching
existing own-draft read behavior, but cannot upload/confirm. ADMIN may read an
existing source's durable provenance because it can read that source; it may
never read another actor's temporary preview merely by being ADMIN.

Confirm uses the existing create service through its transactional proxy inside
one outer REQUIRED PG transaction. It must not call an internal HTTP create route
or duplicate draft validation. Actor/profile recheck/locks precede import-session
row lock; then draft create and provenance inserts. Failure of any provenance/
snapshot/audit/receipt insert rolls back source/revision/chunks/session transition.
No filesystem commit is involved: original bytes were already deleted at preview.

## 3. State and retries

Request-local RECEIVING/EXTRACTING are not persisted states. Admission occurs
before multipart parse: JWT/role/write eligibility -> flag/schema/storage/permit
-> bounded body parsing -> isolated extraction -> cleanup -> actor recheck ->
READY insert. Rejected upload leaves no draft or session row. Diagnostic logs
contain request ID/safe code/counters only, never document/filename/token/path.

READY(version0,expiresAt) -> CONSUMED(version1) on successful confirm;
READY -> CANCELLED(version1) on DELETE; READY -> EXPIRED(version1) by lazy access
or cleanup. PG server clock at locked transition decides expiry. Expired access410 while tombstone
exists; foreign/absent404. Retained tombstone30days then404. CONSUMED never expires
back to READY. Confirm cannot extend TTL. GET never mutates governance state.
Lazy expiry may scrub session text as a privacy operation, independently of draft.

POST upload has no idempotency key: replay may create another bounded READY
preview, not another draft. Identical bytes do not merge sessions or reveal other
users. GET own list recovers uncertain upload responses. At most3 unexpired READY
sessions per actor; competing inserts serialize on actor advisory lock/count.
The session-level actor lock uses one fresh physical **direct PostgreSQL**
connection per upload, outside Spring/Hikari/application transaction pooling;
DIRECT is the sole supported admission mode. PgBouncer session/transaction/statement
and unknown modes are refused on this channel. An explicit hash-pinned operator
topology proof is required; JDBC handle ownership or stable backend PID is not proof
of topology. See ADMISSION-CONNECTION.md and its config/proof schema for readiness.
Heartbeat/loss fencing, exact unlock/physical close and quarantine apply on every
exit. The short READY count/recheck/insert transaction runs on this same physical
connection; no check-on-one/write-through-another gap. No long transaction holds
user/source rows during reception/parsing. Per-JVM2 slots cover connecting, child,
cleanup and quarantined work, with at most2 direct connections; replicas multiply
physical capacity. One authorized lock holder is guaranteed on a healthy single
primary; a faulted old parser may briefly overlap cancellation after session loss
but has no valid replacement-connection READY write path. No zero CPU-overlap or
instant remote-lock-release guarantee under partitions is claimed.

Confirm carries requestId UUID, version, metadata, edited chunks and bindings.
Unique(owner,requestId) plus locked importId enforces one winner. First commit201
with Location and frozen initial CreatedResponse+import receipt. Same actor/key/
canonical body replay200 with replayed=true, original IDs and original snapshot,
even after later draft edits. Different body/target with same key409; another key
on consumed session409 import_consumed. Concurrent duplicates return same receipt,
not a second source. Auth/write eligibility/flag/schema rechecked before replay.
After30day receipt retention GET/confirm404, but original durable provenance stays;
the old importId cannot be recreated by a client or produce a second draft.

Disconnect: stop work if observable, otherwise bound child time and cleanup. If
READY committed but response lost, list/get recovers it. If confirm committed but
response lost, repeat exact requestId/body; never auto-generate a retry key. A
browser cancel can abort its request, not promise server cancellation; DELETE only
cancels a known READY session. No progress stream or background-job claim.

## 4. File and extraction semantics

Only one file part named `file`; no other parts, fields, compressed batch or URL.
Allow .txt/.md/.markdown/.pdf/.docx (case-insensitive extension). Declared MIME must
match the extension's normalized format; `application/octet-stream` or missing
part MIME is accepted only if signature/structural detection establishes a
supported format. Reject mismatched PDF/ZIP/OLE/binary regardless filename/MIME.
TXT/MD accept only strict UTF-8 and reject NUL/C0 controls except TAB/CR/LF;
neither guesses encoding. Markdown is **raw Markdown source as plain text**:
headings/lists/code/HTML/link text preserved, never rendered/fetched/executed.

Normalization DURI-IMPORT-TEXT-1 removes one leading UTF-8 BOM, maps CRLF/CR to LF,
and uses explicit LF separators between extracted segments. No NFC/NFKC,
accent/number/unit rewriting, whitespace collapse, translation or LLM. Original
file SHA256 covers exact bytes before decoding. Extracted hash covers UTF-8 of
normalized full extraction. Saved chunk hashes cover actual governance-normalized
stored content after its existing strip(), not raw extraction. No hash aliasing.

PDF: PDFBox Loader + PDFTextStripper in child, one page at a time, sortByPosition.
Reject all encrypted/password-protected files, including empty-password encryption;
no password input/decryption attempt. Corrupt structure distinct from no text.
No text-layer characters ->422 pdf_no_text with OCR_REQUIRED warning/hint; it does
not assert every such file is definitely scanned. No raster rendering/image OCR.
Page count retained; reading order, tables/columns and font mapping can be imperfect.
Always PDF_READING_ORDER_REVIEW. No active action execution, attachment extraction,
external content/file reference resolution, signature or PDF/A validation. Active
Launch/JavaScript/embedded file actions rejected; ordinary link annotations ignored
without fetching. Resource/parser failure never becomes an empty success.

DOCX: only non-macro Transitional OOXML word-processing package, allowlisted main
document/styles/relationships. Process visible w:body paragraphs/headings and
table rows/cells in document order; cells TAB-separated, rows LF-separated with
explicit table/row/cell locators. w:ins text included, w:del excluded with
TRACKED_CHANGES_VIEW warning; this is current-view text, not an exact visual copy.
Headers/footers/comments/footnotes/endnotes/drawing text/text boxes/fields are
not extracted; emit specific unsupported-part warnings when present. Field
instructions never execute; cached visible result may be text with warning.
No nested packages, macros, OLE, altChunk or embedded objects; reject their presence.
External hyperlink relationships ignored with warning; external templates/images/
other resource relationships rejected. XML DTD/entities/XInclude/external resolver
disabled; custom resolver always refuses. ZIP names/targets never become OS paths.
Bound every entry including ignored parts, actual inflated bytes and XML events;
reject traversal, duplicate names, symlink entries, encryption and ZIP64 profile.

## 5. Preview and chunk editing

Preview returns complete normalized text and segments with 0-based UTF-16 offsets,
1-based proven line/page/paragraph/table coordinates, warning codes/counters,
parser/version, file SHA/text SHA and deterministic proposed chunks. Segments have
stable ordinal IDs within this extraction, not invented physical/page identities.
Display filename is Unicode basename max180 units; reject slash/backslash/NUL/
control traversal names rather than using raw name as a path. No local client path,
server path, credential-bearing/signed file URL enters durable locators.

Deterministic chunk target6000/max8000 units: pack complete paragraphs/lines/pages
in order; prefer boundaries without splitting a surrogate pair or numeric token.
Long indivisible span without a safe boundary -> MANUAL_REQUIRED proposal status,
full preview retained, no silently cut content. More than20 proposals ->
MANUAL_REQUIRED, no partial chunk list masquerading as complete. Extraction limit
overflow ->413, no READY session and no partial preview. Preview truncated=false
is invariant for successful extraction. Cross-page chunks name exact page range.

Proposed title is neutral `Đoạn 01` or a verified heading within200 units; topic
null, stage null, source type null, proposed tier UNKNOWN. These are suggestions,
not source authority. Confirm requires user-selected valid topic for each chunk,
source type/title,1..20 nonempty edited chunks and explicit review acknowledgement.
Existing optional authors/evidence metadata may remain incomplete in DRAFT; submit
still enforces the old richer requirements. Import never auto-submits or assesses.

Each confirmed chunk has selected segment/span lineage and locator status:
EXACT_SPAN only when backend verifies actual stored text and generated locator
against the extraction; USER_VERIFIED only on explicit actor assertion with a
nonempty locator; otherwise UNVERIFIED with locator_review warning. User verification
means attribution assertion, not expert approval. Split/merge/edit/omission can
retain file provenance without claiming an exact page. Record omissions and
reviewConfirmed=true; full extraction remains in private provenance after confirm.

## 6. Durable provenance, edits and audit

knowledge_import_document stores immutable file metadata, parser/normalization,
full normalized extraction/segments/warnings/hashes and the initial source/import
binding. It contains no original file bytes or remote access URL. Confirm's
knowledge_import_revision_snapshot binds actual normalized metadata/chunks digest
and chunk lineage/locator assurance to revisionId+draftSaveSequence.

Existing imported-source save and nextRevision get small transactional provenance
hooks, without changing their request/response DTO. Unchanged chunkId+content hash+
originalExcerpt hash+locator inherit lineage/assurance. Changed/new chunks become UNVERIFIED unless
verified in the import confirm itself; never copy extractedTextHash onto edits.
Later snapshots append; earlier ones never update/delete. Current record digest
is compared to live revision/chunks on provenance GET: missing/mismatched sequence
returns status STALE_SNAPSHOT, never a false VERIFIED claim. Old backend rollback
may produce this condition; retained lineage is historical, not silently current.

Keep existing audit actions SOURCE_CREATED/DRAFT_SAVED/REVISION_CREATED (DB has a
fixed action CHECK). Extend only their metadata with importId/documentId/snapshotId,
hash references and safe counts when applicable. Do not add unreviewed audit action
literals or modify publication manifests. Preview/cancel/expiry are operational
session events, no fabricated governance source audit before a source exists.
Provenance tables private RLS/revoked browser grants. Explicit projections prevent
raw extraction/upload filenames from entering existing publication/embedding/AI
evidence. New provenance GET is authenticated, no-store and owner/ADMIN scoped.

## 7. Limits, readiness and acceptance

ADMISSION-CONNECTION.md and ADMISSION-CONFIG-SCHEMA.json address review P1: direct-only topology/config, same-session preview finalization, finally release/fencing and I66–I74, pending independent review.
The v1 packet remains immutable under its original hash; this is a separately hashed successor, not an approval. API/DTO/schema/parser/dependency bytes are unchanged.

PARSER-LIMITS.md is normative for all numeric bounds, format/error precedence,
child termination and honest sandbox limits. API-SCHEMAS/OpenAPI and examples
define exact DTOs. RETENTION-ROLLOUT.md defines deletion, expansion compatibility,
conditional multipart configuration and rollback. ACCEPTANCE-MATRIX.json lists
required tests; all implementation/runtime cases are **NOT RUN at C0**.

When import is OFF, manual draft writes never query import tables or run snapshot
hooks. Imported-source edits during OFF/old-backend operation therefore yield
STALE_SNAPSHOT on re-enable until a later authorized save appends a fresh snapshot;
unproven lineage stays UNVERIFIED. This preserves pre-expansion startup and manual
entry. Metadata/chunks digests, strict format MIME mapping and edge-case replay
rules are specified in API-ADDENDUM; no publication canonicalization is changed.

Approval applies to D01–D10 and the aggregate exact packet, not a mutable folder.
After approval CODEX_BE implements A→E on this worktree without another design
phase, tests disposable PG, verifies startup before/after expansion and produces
new exact source/diff evidence. Fresh dependency acquisition, effective child kill/
filesystem permissions/parser no-fetch and catalog/privacy tests are release gates.
If implementation cannot meet a bound, leave import OFF and report the named gate;
do not weaken limits, replace a hard kill with Future cancellation, or relabel a
partial preview as complete. FE gets the same approved hash; no dispatch now.
