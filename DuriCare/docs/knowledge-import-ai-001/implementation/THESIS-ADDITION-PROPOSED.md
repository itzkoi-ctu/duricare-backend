# Proposed shared documentation / thesis addition — 3 December 2026

Task KNOWLEDGE-IMPORT-AI-001. Branch codex/knowledge-import-ai-001; backend base
02ee0a5643c98e5d7860164d22be621b4b114f93. Approved C0-v3 packet:
2ac9c532864538d6ef13373157fb8110be574601487feef6f69cc0891303c062.
No implementation commit, Issue number or PR is assigned. This record is a proposal
for the shared-doc owner; canonical documentation is not edited or published.

Motivation: repetitive title/topic/stage/excerpt entry after deterministic import
extraction. Initial state: manual import can create DRAFT; chat/publication models
and deterministic extraction already exist. New lane isolates explicit consented
source selection, async AI suggestions and human review from all publishing actions.

Implemented: KIA-CANON-2 canonical identity, deterministic UTF-16 source blocks,
strict source-bound output reconstruction; five actor-private API routes; primary
short transactions with durable private operation keys, actor/global admission,
finite attempts/reservations, unknown-outcome quarantine and privacy cleanup.
Dedicated installed Spring AI 2.0.1 DeepSeek adapter uses fixed deepseek-flash,
thinking disabled and no tools/fallback. Manual import and chat routing are retained.
Schema adds seven private tables and four trigger functions only through explicit
review SQL. Default OFF/UNVERIFIED neither auto-migrates nor instantiates this SDK.

Important decisions/limits: exact excerpts prove source identity, not agronomic
correctness. Null taxonomy remains human-reviewed. Existing non-superuser BYPASSRLS
role is explicitly inventoried; backend ownership checks are the boundary, not RLS
against bypass. No global role change is claimed. Canonical review fixes ambiguities
in escaping, two-tab CAS and privileged role assumptions; browser CAS remains a FE
obligation, not a backend test result. Missing usage remains UNKNOWN; planning
reservations are not a billing cap. Orphaned flights cannot be resent by lease expiry.

Tested on 3 December 2026: final backend suites 83 PASS/0 FAIL/ERROR/SKIP, including
25 PostgreSQL integration tests and eight actual-SDK loopback wire tests. Retained
broad run plus complete reruns of fixture-failed suites produce a latest-per-suite
case set 2276 PASS/20 SKIP, zero remaining FAIL/ERROR; this is not one green broad
invocation. Three existing import migration tests pass separately. Final result
hash/model-metadata correction was followed by all83 new tests, not another broad
run. Packaging passes and SQL/system/catalog resources match exact source bytes.

Challenges: SDK finish reason case/empty usage, loopback permissions, fixture role
capabilities, legacy tests sharing schemas, Windows XML path limits and stale XML
collection. Evidence retains failures and corrected cohorts instead of hiding them.
No performance or reduction-of-manual-work percentage was measured.

Stable evidence IDs (implementation evidence directory named in REPORT.md):
EVD-KIA-IMPL-ENTRY=ENTRY.json; EVD-KIA-IMPL-TEST=runs/focused-final-identity/;
EVD-KIA-IMPL-REGRESSION=BROAD-FINAL-CASE-SET.json + raw run XML/logs;
EVD-KIA-IMPL-PACKAGE=PACKAGE.json; EVD-KIA-IMPL-DIFF=candidate-raw-bytes.patch;
EVD-KIA-IMPL-BINDING=FINAL-BINDING-CHECKS.json; EVD-KIA-IMPL-SEAL=FINAL-SEAL.json.

Planned/unresolved: Antigravity FE and HUMAN-approved Stitch design, real two-tab
IndexedDB CAS, TypeScript vectors, full-image migration/rollback and cleanup plan,
external Data API exclusions, actual topology/role evidence, separately authorized
provider pilot and paired human evaluation. No provider/production release is
verified. Original fixture/corpus labels remain provisional synthetic, not gold.

Proposed destinations: CURRENT_STATUS (backend implemented/tested, unreleased),
API_CONTRACT/BACKEND_GUIDE/DATABASE (approved KIA addendum and OFF/migration gates),
thesis/FEATURE_LOG.md and thesis/evidence/README.md (this scoped dated record).
Preserve earlier historical evidence; never replace it with aggregate PASS claims.

## F1–F3 remediation

Independent review of the first candidate identified three implementation defects:
actor namespace lost in local cancellation, late definitive STALE transition
rejected by SQL guard, and exact replay treated as new near-expiry admission.
Status on3December2026: implemented/tested locally. Transport uses actor+UUID and
epoch-qualified registrations; guard is regenerated with catalog; replay uses
original receipt policy before new-admission checks while current read authority
remains mandatory. No API/schema fields or global role policy were redesigned.

Fresh remediation:90PASS (32 PostgreSQL, including actual66second orphan recovery
and real-SDK actor cancellation);147PASS manual import/provider-routing regression;
catalog/migration regression 24PASS;3 adapted reviewer probes
PASS separately. Original2276PASS/20SKIP broad case set is historical NOT RERUN in
this remediation. Six full narrow protocols remain PASS and55 NOT RUN; component
coverage is not full acceptance. FE/semantic/live/image release gates persist.
Stable EVD-KIA-REM-ENTRY/TEST/REGRESSION/CATALOG/DIFF/BINDING/SEAL identifiers map
to the successor evidence directory knowledge-import-ai-001-remediation-20261203.
No stage/commit/push or real provider/migration/activation/deploy performed.
