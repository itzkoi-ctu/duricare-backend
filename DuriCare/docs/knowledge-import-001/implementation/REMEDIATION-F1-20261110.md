# KNOWLEDGE-IMPORT-001 — F1 DOCX remediation, 2026-11-10

Status: IMPLEMENTED / TESTED; HUMAN review pending. Import remains OFF.

Independent review identified silent loss of Word's visible `w:noBreakHyphen`.
The extractor now appends U+2011 through the existing bounded text path, within
the Word namespace, current paragraph and non-deleted current view. Consequently
`1<w:noBreakHyphen/>2 giờ` produces `1‑2 giờ`, preserving numeric endpoints.

Eight new tests cover paragraph/proposal, table text/offsets/locators, tracked
deletion/insertion, skipped drawings, other namespaces, the exact 120000-unit
limit, rejection at 120001 and excluded-deletion budget. The test-only packaged
probe exercises this through the actual child process on Windows and Linux.
The original independent review probe is retained unchanged in external evidence,
and passes against the exact final JAR; normal builds need no review-only property.

Fresh results: import **128 PASS**, including **43 PostgreSQL**;
broad **1031 PASS / 2 SKIP**, zero failures/errors;
original reviewer **2 PASS**; Windows/Linux package probes **PASS**.
Diagnostic 10/130-case runs overlap and are not added to these totals.

JAR SHA-256: `0975440b09b874765a696c2c5869d5ccf49ab07851ed304d2a023039caac6aad`.
Full execution, per-test XML, exact diff/manifest, runtime binding, remaining gates
and successor seal are in:
`E:/CTU/LuanVan/verification/knowledge-import-001-remediation-2026-11-10/`.

The original 2026-11-09 implementation packet and 2026-11-10 independent review
remain immutable. C0-v2 D01–D10 remains pinned to
`f7f91ddbedd2dcf24dc31de3712c6ef951fa5442b3a71bbb25973ec075a3f6a8`.
API/schema/dependencies/configuration are unchanged by this remediation. No extra
environment setting is required; see `OPERATIONS-AND-ENV.md` for opt-in gates.
Previously stored previews/drafts are not rewritten by the parser fix.

No production/provider execution, real migration, Git staging/commit/push, merge
or deployment is authorized or performed. Real enablement still requires separate
HUMAN review, direct topology/TLS/capacity and per-replica storage/JRE verification,
approved target/SQL, backup/restore and drain/recovery procedures. No frontend or
canonical shared/thesis docs were edited; this task note is proposed record only.
