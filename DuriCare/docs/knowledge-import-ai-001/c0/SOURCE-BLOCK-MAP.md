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

Canonical KIA-CANON-1: strict JSON object duplicate/unknown fields rejected,
no trailing tokens/coercion, null vs missing explicit, valid Unicode (reject
unpaired surrogate and U+0000 before SQL), integers canonical decimal without
exponent/fraction/negative-zero, object keys sorted by Unicode scalar value,
array order preserved, UTF8 without BOM, JSON escaping with ensure-ASCII=false
except quote/backslash/control U+0000..001F via short JSON escapes or lowerhex
\u00xx (U+0000 is rejected). No silent strip in hash identity; metadata
trimming is a separate deterministic validation step before canonical binding.
Hash domains ASCII('KIA-1:'+kind+'\n') + canonical UTF8. JSON null differs from
empty string. Object fields containing user-selected text are never logged.

create binding includes server actor ID/auth session binding, importId/version,
exact extractionIdentityHash/blockMapHash, selected range+hash, scopeConsentVersion,
prompt/output/block versions, configured model, parameter/budgetPolicyHash.
Server resolves these values, compares client pins and stores request SHA256;
user cannot supply a different provider/model/budget to bypass policy. Same
actor+operation UUID across imports/kinds cannot be reused with different input.
Result digest includes reconstructed content/spans/locator plus validated
metadata/flags and actual model identity. This is integrity, not authorship.
