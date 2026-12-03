# Proposed contract and D01–D08

KIA-1, C0, not implemented. Existing import and governance remain authoritative
for manual flow; this adds no implicit authority to the model.

## D01 — Scope and exact-excerpt semantics
Select source ranges; suggest title/topic/stage and bounded reasons/review flags.
No model-written originalExcerpt, locator, Tier, author/origin permission,
source URL, reviewer assertion, tools, chat history, publication or embedding.
An explicit user action starts AI; upload and reopening a preview do not.
Backend reconstructs every accepted excerpt using existing ImportChunking
content/locator rules from the frozen extraction. See SOURCE-BLOCK-MAP.
Only valid suggestions are selectable; null topic requires a human choice.
Null stage remains allowed by current confirm/governance, not a forced stage.
AI metadata is visibly provisional. Result success alone creates no source,
draft, revision, assignment, audit decision, vector or publication.

Alternative rejected for MVP: model rewrites text then claims exact provenance.
Split/merge is represented only as different continuous source ranges. Manual
edits can continue through existing UNVERIFIED/USER_VERIFIED semantics; never
label edited text EXACT_SPAN when the existing validator would reject it.

## D02 — Deterministic source blocks/ranges
Freeze extraction text/hash/segments/normalization/parser versions and ordered
block manifest KIA-BLOCK-1. IDs stable within that extraction; no normalization
beyond existing DURI-IMPORT-TEXT-1. UTF-16 half-open positions; surrogate-safe.
Model selects inclusive first/last block IDs, full blocks only. No model offsets.
Continuous source order, no skipping an interior block, no overlap/duplicates
between suggestions. Adjacent ranges remain distinct unless human explicitly
merges and the server-confirm path reconstructs a still-valid binding.
No automatic clipping, repeated-header removal or long-document summarization.
Tables/multi-column uncertainty is exposed, not repaired by a model.
Physical PDF page indexes (1-based) are not printed page numbers.

## D03 — Taxonomy and review
Topic: IRRIGATION, FERTILIZATION, GENERAL or null. Stage: KIEN_THIET_CO_BAN,
XIET_NUOC, RA_HOA, DAU_TRAI, PHAT_TRIEN_TRAI, TRUOC_THU_HOACH,
CHIN_THU_HOACH or null. GENERAL is an actual evidence-backed suggestion,
never a null-validation workaround. Flags: CONDITIONS_REVIEW, UNITS_REVIEW,
TABLE_REVIEW, EXTRACTION_REVIEW, STAGE_UNCERTAIN, TOPIC_UNCERTAIN,
CONTINUATION_REVIEW, HEADER_FOOTER_REVIEW. Backend may add flags, never remove
existing extraction warnings because the model says confident. User must
retain conditions, quantity bases and exceptions. No confidence score implies
reviewed status. Keep original excerpt, AI suggestion metadata and human notes
separate. Do not infer institutional authority/Tier from publisher names.

## D04 — Dedicated provider lane and finite budget
Dedicated DeepSeek model client, same existing configured model name
deepseek-flash at pinned BE, thinking disabled, no reasoning effort, temperature
0, JSON object response, max output4096 tokens. No chat client/advisors/tool
registry, URL fetch, shell, file upload, search or Gemini fallback. Copy only
suitable provider construction patterns, not configured conversation clients.
Use installed Spring AI2.0.1 types; no SDK/dependency upgrade.
Selection ≤16000 UTF-16, whole serialized messages ≤32768 UTF-8 bytes and
≤320 blocks; reject oversize explicitly. Max20 suggestions, each ≤8000 units,
≤100 existing import spans and locator≤500. HTTP body cap256KiB, parsed content
cap96KiB. Three actual HTTP attempts/job maximum, including repair. Detailed
dispatch, retry, time, job and money policies in BUDGET-PRIVACY-RECOVERY.

## D05 — Async jobs, cancel and recovery
One active job/actor across previews and replicas; one provider flight for this
feature globally. Durable same-DB row gates, short transactions; no JDBC
connection, transaction or advisory lock held during model HTTP. No job claim
queue built from imported content alone. Actor-scoped operation UUIDv4 is also
job key; same normalized request binding returns same job, no new dispatch.
Distinguish request replay from provider exactly-once: no such promise.
State transitions, unknown-after-dispatch quarantine and cancellation are
normative below. Restart does not blindly retry an unresolved reservation.

Apply is client-buffer-only in MVP, with CAS/generation and local apply UUID;
no new server apply endpoint or durable server editor. It cannot certify
current unsaved browser edits. All durable edits/apply/undo use KIA-EDITOR-CAS-1:
read persisted version+hash, compare and write buffer+mutation ledger in ONE
IndexedDB readwrite transaction, commit before success. In-tab reducer alone is
insufficient. Same-actor JWT refresh does not stale the result; new requests use
fresh valid auth, owned preview/map and result rechecks. Actor switch/ownership,
role eligibility loss, preview invalidation or hash change still fence apply.
Confirm remains the actual server-validated write.

## D06 — Privacy, TTL and retention
Before dispatch show DeepSeek identity, exact selected text, character scope,
external processing and unreviewed AI nature; explicit consent for that scope.
Do not send account names/IDs, farm data, original binary, filenames, private
origin/admin evidence or notes. Block IDs are opaque to provider.
Preview's original expiresAt is unchanged (30min from upload). New AI content
becomes unreadable/unapplicable on expired/consumed/cancelled preview and is
physically scrubbed within60s by the new janitor, including when flag OFF.
Existing import's retained extraction/snapshots are not silently purged or
shortened by this task. AI summary receipts30days, then minimal indefinite
actor+UUID/hash tombstones prevent reuse; no source text in tombstones.
No DB FK forces preview retention; store preview UUID without FK and verify
owner against existing import before revealing details. See API tombstone
readback access after import disappearance (own identity only, no content).
Local recoverable editor buffer requires explicit browser-storage consent;
actor-scoped shared persisted CAS buffer, expires at preview TTL, no credentials
or original binary. Auth refresh does not shorten TTL; explicit logout/switch
rotates a persisted scope epoch and wipes local content when storage is available.

## D07 — API/schema/authorization
New routes under actor-private /api/knowledge/imports/{importId}/ai-suggestions.
Existing ADMIN/EXPERT eligibility/current verified expert rules retained.
ADMIN has no cross-actor preview read. Owner/anonymous prohibited. Ownership
before feature/schema/provider information, rechecked in admission, immediately
before dispatch and before accepting completion. Current HTTP401/403 auth
distinctions retained. No relaxation of origin validation or user attestations.
JDBC-only explicit additive private schema duricare_import_ai; no JPA DDL.
Chosen KIA-ROLE-1 uses the existing primary DataSource, explicit approved
PRIVILEGED_COMPAT_V1 role inventory, NO new DB credentials/pool/SET ROLE and NO
ALTER ROLE. Historical runtime BYPASSRLS is admitted honestly: RLS protects
nonprivileged browser roles, NOT backend tenants. Application ownership is the
tenant boundary. Role/profile/ACL verifiers and risk acceptance are release gates;
no false no-bypass guarantee. Schema proposal is inert and not execution-ready.

## D08 — FE/design, rollout and measurement
Extend existing import editor, preserve manual flow and layout shell; complete
Stitch design brief precedes FE code. C0 supplies a full surface matrix, not
fabricated screen IDs or visual approval. FE-RAG-ORIGIN-002 was unmerged at initial discovery, then HUMAN merged PR31
during C0. Chosen FE investigation baseline is now728bee149b14b683cfba9044a4444b56f566ffa3,
whose src matches reviewed task headb4a4997. Preserve its origin wiring, never
silently copy another pending branch or bypass validation. Reconcile any later
source drift before implementation without rewriting an approved packet.
New KNOWLEDGE_IMPORT_AI_ENABLED=false; worker dispatch also requires a separate
operator-reviewed price/model/credential readiness and existing import ready.
AI OFF does not disable or alter manual import/confirm/chat/embedding gates.
Pilot separate exact document/model/budget/data-write approval. No percentage
improvement claim before the paired human evaluation protocol is executed.
Stop after this C0 for HUMAN exact packet approval; A–F not authorized here.
