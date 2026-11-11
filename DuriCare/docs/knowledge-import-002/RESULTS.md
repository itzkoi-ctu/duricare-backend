# KNOWLEDGE-IMPORT-002 — LOCAL ACCEPTANCE READY FOR HUMAN REVIEW

2026-11-11 Asia/Bangkok. HUMAN selected local import acceptance while the FE
owner remediates its candidate. Backend base `a90d1b0ef6c6abd1a84b7696e458ccee48bc96b4`;
branch `be/KNOWLEDGE-IMPORT-002-local-acceptance` in the reused completed import worktree. No new
worktree was provisioned. The approved C0-v2 contract remains unchanged.

## Completed

- Packaged production JAR plus test-classpath module launchers: real JWT,
  authorization, JPA/JDBC/PostgreSQL, direct admission and child JRE parser.
  No Mockito is used in this image/module acceptance path. The unchanged
  production Dockerfile builds the current image; companions are not in its JAR.
- Network-none PostgreSQL, rootless app containers in that namespace, no published
  module ports, synthetic identities/corpus only; two replicas use separate roots.
- OFF before/after expansion; ON before expansion refuses readiness; no automatic
  import DDL. Explicit disposable expansion adds exactly three import tables.
  All **45 historical row/function hashes** match before/after.
- Actual TXT/Markdown/PDF/DOCX parsing, no-store, no truncation, cancel/list/get,
  JWT 401, domain 403, foreign previews 404 (including ADMIN), null-classification
  400, review-required 400, exact-span provenance and manual-draft compatibility.
- Two replicas concurrently confirm one event: one 201 and one 200, same created
  source. Same-body replay returns 200; modified same-key body returns 409.
  A partially received upload holds a physical actor lock; the peer gets 429;
  disconnect releases it. No external provider/broker is reachable by this path.
- Restart preserves frozen confirm receipt and provenance. OFF manual save works;
  re-enabled provenance reports STALE_SNAPSHOT. The archived pre-import source
  `bacbff3d09136f4a0ee600a8ac23d0989ff9601b` was separately packaged offline,
  image-built and run through the legacy module launcher on the same retained DB.
  Import session/document/snapshot row hashes are unchanged by that rollback.
- PostgreSQL **17.11** final module audit: **0 runtime connections, 0 advisory
  locks**, unprivileged runtime role, no original/scratch files left (only root
  identity and lock markers). Three sources, four sessions, one durable document
  and one snapshot retained. Fixture containers stopped; volumes/history retained.

## Actual results

| Check | PASS | FAIL | ERROR | SKIP |
| --- | ---: | ---: | ---: | ---: |
| Current focused import suite | 128 | 0 | 0 | 0 |
| Of focused: PostgreSQL cases (overlap) | 43 | 0 | 0 | 0 |
| Broad initial run | 1104 | 6 | 0 | 2 |
| Exact six Qdrant cases, corrected fixture port | 6 | 0 | 0 | 0 |
| Broad coverage after disjoint retest | 1110 | 0 | 0 | 2 |

The initial six failures are retained: existing tests only permit disposable
gRPC ports 56334/56374, while the first owned fixture used a random port. They
refused before adapter operations. A fresh owned fixture on **56374** passes all
six; no production/test source was changed. **A second full broad invocation was
NOT RUN**. The final coverage row uses only disjoint passing results, not an
invented full-run result. XML names, hashes, skip reasons and before/after input
hashes are in `NAMED-TEST-RESULTS.json`; all three selections kept source unchanged.

Image HTTP receipts: 6 OFF/pre-expansion checks, 42 ON checks, 3 restart checks,
5 OFF/post-expansion checks, 2 OFF-save checks, 5 after-rollback checks; the latter
includes repeated restart assertions. Archived-image rollback adds 2 checks plus
5 current-image rechecks. These are assertions with overlapping behavior, not
additional unique regression tests. See `runtime-final/http-*.json` and
`legacy-rollback.json` / `legacy-after-rollback.json`.

Build and test-compile: PASS. First companion compile failed on package-private
verifier visibility; a test-only ImportSelector corrected registration. The first
module attempt passed through real parsers/concurrent confirm, then its manual
create fixture wrongly reused existing chunk IDs (400 invalid_chunk_id). The
final fixture uses null IDs for new chunks and passes. The first archived build
had PowerShell argument splitting; the quoted offline build passes. Earlier logs
and fixtures are retained; these are not production defects or hidden PASS runs.

## Scope limits and remaining gates

**NOT RUN:** full `DuriCareApplication` startup (unconditional MQTT connection),
actual deployed-image rollback/deployment, real migration, production direct
topology/pooling/TLS/capacity/storage proof, production backup/restore, FE-to-BE
integrated runtime and 30-minute wall-clock expiry in the image sequence.
Controlled-time expiry is separately covered by the current focused suite.
**SKIP:** exact existing reasons are retained in the named results; live/default
application tests are deliberately excluded, not counted as PASS.

Import remains **OFF by default**. Publication API/worker/activation/reader stay
OFF in these fixtures and their production defaults/configuration are untouched.
No OCR, URL fetch, new endpoint/schema/dependency, semantic-quality or performance
claim, zero-data-loss claim, provider call or production enablement follows.

## Delivery and preservation

The full candidate is additive test companions, one operator helper and task-owned
docs only; exact paths/raw hashes are in `changed-files.json`, with full diff in
`candidate.patch` and raw snapshot in `candidate-source.zip`. Patch forward/reverse
checks and reconstruction results are recorded separately. SQL/resources, existing
source, instructions, Maven dependencies, Docker/Compose and CI are unchanged.
Canonical dirty docs are not edited: `DOCS-THESIS-FOLLOW-UP.md` is a scoped proposal.

The original **41 staged entries** retain SHA-256
`9b6792890c3a7820667852e85a204f30ea69603af2e794abae1bc43b5890f4bb`.
Task index is empty. Regression-generated working copies were retained/redacted
and only those copies removed/restored to exact entry bytes. The known status-only
reading-display entry is preserved. No FE source or earlier implementation/evidence
was edited by this BE task. Anti's concurrent FE changes are recorded separately.

No stage, commit, push, PR, merge, production migration or deployment was performed.
Recommended later review decomposition: (1) test companions/operator; (2) local
acceptance and thesis/status proposal. Both require HUMAN review before publication.
