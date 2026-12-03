# KIA-BLOCK-1 source map, reconstruction and canonical binding

Algorithm is a proposed specification, not application implementation.

1. Read exact extraction text plus ordered segment map from owned READY preview;
   verify textSha256=SHA256(UTF8(text)), valid Unicode and segment index/offset
   invariants. Existing CRLF/CR→LF normalization only. Never NFC/NFKC, collapse
   whitespace, strip accents, replace dashes, reorder PDF columns or remove
   headers. Original file bytes are never needed by AI.
2. Within each segment, scan complete lines including trailing LF. Greedily pack
   consecutive lines to blocks ≤1000 UTF-16 units. A line >1000 and ≤8000 is
   a single LONG_LINE review block; a line >8000 is one unselectable OVERSIZE
   block, no cut/truncation. Empty segments yield no block. Blank lines remain
   in their segment block. Max4000 blocks/extraction; fail AI map explicitly if
   exceeded, retain manual flow. Table cells DOCX_CELL preserve cell boundaries.
3. Each block stores ordinal, segmentId, global start/end and SHA256(UTF8(slice)).
   ID='b'+six-digit global ordinal+'-'+first16hex of block hash; full hash is
   retained/compared; collisions are invalid, not treated as equal. No split
   inside surrogate pair. No word-level model boundaries in MVP. Inter-segment
   separator gaps are recorded with global offsets/bytes in gapMap, not lost.
4. blockMapHash hashes canonical object with extraction text hash, parser/
   parserVersion/normalization, exact segment/locator list, algorithm version,
   ordered blocks (full hashes/flags) and gapMap. Extraction identity includes
   metadata/map, not only text hash. IDs repeat only within the same bound map.
5. User selection is one continuous interval of selectable whole blocks; payload
   carries firstBlockId/lastBlockId, no text. Show exact text/provider envelope
   before submit. Whole document allowed only if all limits fit; otherwise show
   untouched portions and ask explicit smaller scope, never silent sampling.

Model returns one [firstBlockId,lastBlockId] per suggestion. Both must be in
sent selection and indices ordered. Every intervening block must be selected,
selectable and retained. Suggestions source-ordered and mutually nonoverlapping;
duplicate/overlap/unknown IDs reject the entire output, no partial silent success.
Noncontiguous merge or reverse range rejects; split uses adjacent whole blocks.
A >8000-unit atomic paragraph/line cannot be AI-selected; manual review required.
At most20suggestions and100consolidated spans per suggestion. No model locator.

Reconstruction: intersect selected range with each segment, then consolidate
touching same-segment block slices into one span per segment. Feed spans in
source order to existing ImportChunking.validateSpans/content/locator. Its
newline joining and Java String.strip semantics define exactness; do not claim
an unmodified original-binary byte substring across segments. Missing interior
source blocks/gaps are never intentionally removed to meet the limit. Return
originalExcerpt=content=existing reconstructed result; title/topic/stage are
separate suggested metadata. clientChunkKey UUID assigned by backend result,
binding locatorStatus EXACT_SPAN; pre-confirm validation still authoritative.
If stripping/length/locator limits fail, reject suggestion output explicitly.

PDF range across adjacent physical pages allowed only if all interior blocks
and page separators are included, limits fit and ≤100spans. Locator pagesN-M
means PDF physical pages, not printed numbering. Add CONTINUATION_REVIEW and
EXTRACTION_REVIEW; a page boundary never proves a complete semantic unit.
PDFs lack reliable table geometry: TABLE_REVIEW can be model/human flagged,
existing PDF_READING_ORDER_REVIEW always stays. No OCR or inferred missing cells.

DOCX: multiple DOCX_PARAGRAPH segments can use existing paragraph locators.
MVP refuses AI auto-apply for ranges containing DOCX_CELL or mixed cell/prose:
show TABLE_REVIEW/manual-only source, preserve original text for manual editor.
A separate future reviewed table protocol must include headers, row/column
labels and footnotes. Model must not cherry-pick table cells to bypass this.
Text/MD table-like content may be suggested with TABLE_REVIEW; human must
compare complete header/unit/exception context. Exact matching is not semantic
approval. Explicit reviewer labels in fixtures are provisional until human review.

## Canonical KIA-CANON-2 (replaces ambiguous KIA-CANON-1)
This profile applies only to the new AI lane and browser buffer hashes; never
change existing ImportJson/manual confirm/publication digests. Strict JSON parse:
reject duplicate object names AFTER escape decoding, unknown fields, trailing
tokens, invalid UTF8/BOM, unpaired UTF16 surrogate and U+0000 before SQL. No
implicit strip, NFC/NFKC, CRLF conversion or accent folding during canonicalization.
Already-approved extraction normalization happens before this profile, not inside it.

Canonical output MUST use exactly these rules, with no serializer defaults assumed:
- Null `null`; Boolean `true`/`false`; arrays preserve order; no separator whitespace.
- Numbers are integer tokens in [-9007199254740991,9007199254740991]. No fraction,
  exponent, negative zero or leading plus/zeros (except sole0). Reject larger
  numbers instead of Java long coercion/JS rounding. bigint IDs and fixed-scale
  cost amounts are validated canonical decimal STRINGS; temperature0 is integer0
  in hashed policy. Never use binary float money. Inputs outside type schema reject.
- Object keys sort lexicographically by Unicode scalar code points; first differing
  scalar decides, proper prefix sorts first. Java UTF16 String.compareTo and JS
  default sort are NOT equivalent for all keys. Reject invalid key Unicode/NUL
  as for values; compare decoded keys, not escaped or UTF8 source strings.
- Quote becomes backslash+quote (hex5c22); backslash becomes double backslash
  (5c5c); slash is literal2f, NEVER escaped. For U+0008,0009,000A,000C,000D use
  exactly the two ASCII bytes \b,\t,\n,\f,\r respectively. All OTHER allowed
  U+0001..001F use exactly lowercase `\u00xx` with four hex digits; never short
  substitutes or literal control bytes. U+0000 is rejected, not emitted.
- All remaining valid Unicode scalars, including U+2028/U+2029, combining marks,
  emoji and U+007F, emit their literal UTF8 bytes. No optional ASCII-only escaping,
  no escaping supplementary pairs, no special HTML `<>&` escaping. Never insert
  BOM or terminal LF. This mandates raw2028/2029 even if a library defaults otherwise.

Hash preimage = UTF8('KIA-1:'+kind+'\n') concatenated with canonical UTF8.
The prefix LF is one byte0a (not backslash+n); the JSON LF inside strings is5c6e.
kind is one of EXTRACTION,BLOCK_MAP,SELECTION,CREATE_REQUEST,ADMISSION,RESULT,
BUFFER,APPLY,POLICY; ASCII exact case, never client supplied arbitrary domain.
Plain text hashes (textSha256/block slice) remain SHA256(UTF8(exact text)), no
JSON/domain prefix. Packet manifest hash algorithm is separate, unchanged.
CANONICAL-VECTORS.json pins raw canonical bytes/hex and both bare/domain hashes.
Different JSON escape spellings may be accepted as equivalent parsed strings,
but produce ONE canonical byte representation. Reject aliases only where wire
schema expressly forbids them; never hash input JSON text directly.
Java and TypeScript implementations MUST pass the SAME vectors byte-for-byte
and expected failure cases before implementation acceptance. C0's Python reference
checks only fixture consistency; no Java/TS product validator is implemented here.

create binding includes server actor ID/current role, importId/version; audit-only
credential snapshot is stored separately and EXCLUDED from the hashed identity,
exact extractionIdentityHash/blockMapHash, selected range+hash, scopeConsentVersion,
prompt/output/block versions, configured model, parameter/budgetPolicyHash.
Server resolves these values, compares client pins and stores request SHA256;
user cannot supply a different provider/model/budget to bypass policy. Same
actor+operation UUID across imports/kinds cannot be reused with different input.
Result digest includes reconstructed content/spans/locator plus validated
metadata/flags and actual model identity. This is integrity, not authorship.
