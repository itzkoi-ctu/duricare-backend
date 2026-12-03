> Historical first implementation report. F1–F3 required changes; use
> REMEDIATION-REPORT.md and the successor diff/seal for current review.

# KNOWLEDGE-IMPORT-AI-001 — backend implementation review

Status: BACKEND IMPLEMENTATION READY FOR HUMAN REVIEW; whole feature not released.
Date: 3 December 2026 (Asia/Bangkok). HUMAN authorized implementation after exact
C0-v3 approval 2ac9c532864538d6ef13373157fb8110be574601487feef6f69cc0891303c062.
Normative packet and its 33 existing repository document files are retained.

## Scope and source

Current worktree: C:/Users/default.LAPTOP-9T9UMS3I/.codex/worktrees/knowledge-import-ai-001/duricare-backend
Branch codex/knowledge-import-ai-001. Base/verified backend main:
02ee0a5643c98e5d7860164d22be621b4b114f93 (rechecked unchanged at closeout).
Shared-doc inputs: E:/CTU/LuanVan/duricare-worktrees/docs-rag-origin-chat-quality-20261123,
8a3115ee23976b13f48b54662ed18940917a8d4f. Eleven loaded immutable document blobs
and hashes are in ENTRY.json. Newer observed docs main is not substituted approval.
Root AGENTS, DuriCare/AGENTS/SKILL and baseline policy were loaded. Current validated
source/approved contract supersede legacy update/Gemini assumptions in old guidance.

## Actual implementation

A: backend lane implemented. Five approved routes use current ADMIN/VERIFIED EXPERT
and own READY preview before feature/schema/body disclosure. GET remains private;
same actor refresh recovers the same bounded job, not a new call or expiry extension.
Source map/continuous selection, strict KIA-CANON-2, source reconstruction and enum/
range/output limits retain exact excerpts and locators. The model cannot invent
an excerpt, set origin/Tier permissions or call tools/publishing operations.

Async store/worker use the existing primary datasource/transaction manager. Durable
CREATE/CANCEL identities span actor namespace; same-key replay and conflict checks,
shared actor/global gates, reservations, epochs, one repair and unknown quarantine
are implemented. HTTP request-body reads and model waits release short DB transactions.
Privacy cleanup continues OFF with configured evidence/schema; source expiry and
role/preview changes fence output. Thirty-day summary compaction retains operation
keys. Optional originating JWT jti/expiry audit values are UNKNOWN in this bridge;
bearers are not persisted and jti is not request identity.

Dedicated Spring AI 2.0.1 adapter pins deepseek-flash, thinking disabled, temperature0,
max_tokens4096, JSON, no tool callbacks/advisors/fallback/SDK retries. Full response
body and wall limits are applied. A failed/uncertain HTTP attempt does not silently
resend. Budgets:20 global jobs/day,6 actor/day,3 preview, max3 attempts/job and one
provider flight; full0.075USD/job planning reservation is not refunded or presented
as measured billing. No real provider call was made.

B/C: Stitch/design and Antigravity FE NOT RUN. Binding notes and original design/CAS
contract are supplied, not a frontend implementation. D: backend offline/disposable
verification performed; full FE integration not complete. E: real pilot NOT RUN.
F: this review packet supplied; no Git publication or deployment performed.

## Schema and startup

Explicit generated expansion creates seven tables in separate duricare_import_ai:
operation_key, job, content, attempt, actor_gate, provider_slot, budget; four trigger
functions protect immutable identity, transitions/attempt/slot fencing. Catalog
pins columns/indexes/checks/FKs/triggers/function bodies/ACL/RLS. No new JPA entities,
automatic migration hook, role/login/primary-pool change or dependency is added.
Inventoried identifiers/owner/preexisting import required; repeat target refused.
Disposable expansion preserves existing schema; failure rolls back transaction.

Default KNOWLEDGE_IMPORT_AI_ENABLED=false, DATABASE_ROLE_PROFILE=UNVERIFIED and two
empty role evidence file/hash fields. ON requires import ready, ddl-auto validate,
SQL init never, exact catalog and approved local evidence for existing non-superuser
BYPASSRLS profile. Browser ACL/inheritance/default grants and known API exposure
fail closed; external gateway exclusion still needs operator evidence. OFF missing
schema does not query/create it or instantiate this lane's provider. Context/bean
startup tests pass; full production image/application startup was NOT RUN.

RUNBOOK.md defines future rendering, migration, disable and rollback gates. No real
migration is authorized/executed. Binary rollback requires disposition of uncertain
flights and independent janitor plan; do not DROP additive history as compensation.

## Fresh tests and limits

| Verification | PASS | FAIL/ERROR | SKIP | Evidence |
| --- | ---: | ---: | ---: | --- |
| Final new backend, six suites |83|0|0|runs/focused-final-identity/|
| Included PG integration (non-superuser BYPASSRLS)|25|0|0|AiPgIntegrationTest XML|
| Included actual-SDK loopback wire|8|0|0|AiProviderWireTest XML|
| Broad latest-per-suite case set,198 suites|2276|0|20|BROAD-FINAL-CASE-SET.json|
| Existing import migration, separate ordinary role|3|0|0|runs/legacy-import-migration/|
| Offline Maven package + four exact JAR resources|PASS|0|0|PACKAGE.json|

Canonical Java executes all15 valid/14 reject shared vectors (32 named cases incl
three additional tests). TypeScript/browser vectors NOT RUN. HTTP tests use real
Spring method-security/CSRF with mocked service; PG service tests separately exercise
actual JDBC authority and concurrency. Two connections/replica claims, actor privacy,
same primary PID/rollback, RLS limits, role/catalog drift, original preview consume,
expiry/cancel, compaction and an actual66second orphan timeout pass. Loopback SDK
tests instrument actual network attempts on429/503/timeout/disconnect/tool output.

Initial broad run:1916 PASS,2 FAIL,41 ERROR,19 SKIP. No legacy application assertions
were changed. Fixture corrections supply missing MQTT placeholders, dedicated
source test databases, required PG17 test-only membership semantics and ordinary
catalog-role conditions. Complete affected-suite reruns replace those suites in
the case set; raw failures remain available. No overlapping rerun totals are added.
Twenty SKIP cases and XML reasons appear in SKIPPED-TESTS.json: live/provider tests,
optional Qdrant, dump/restore/full-startup/pilot/capture profiles not enabled.

Initial result collection hit Windows MAXPATH; compact XML aliases preserve source
XML hashes. A1second mtime tolerance admitted stale XML in three rerun collectors;
RESULT-UNFILTERED.json retains that metadata, and corrected exact class/time cohorts
are96/45/3 rather than208/141/27. RUNNER.py and retained XML expose this correction.

Final post-broad correction binds returned-model metadata into result hash, explicit
null when unknown. AiPolicy/AiStore/AiSuggestionService/AiBlocksOutputTest changed;
all83 new tests rerun against788 frozen inputs, changedDuringRun empty. Broad was
NOT rerun after that isolated correction. Existing modules remained byte-identical
to broad tested inputs; no claim of a single final-tree green broad invocation.

ACCEPTANCE-EVIDENCE.json retains61 protocol IDs: six complete narrow backend protocols
PASS;55 full protocols NOT RUN, with narrower passing components linked separately.
No false all-protocol or semantic quality readiness is claimed. Full60second held
HTTP pool protocol, production-image/rollback, exhaustive crash/budget boundary
variants, log capture audit, FE/mobile/two-tab/visual and human evaluation remain
acceptance gates. Content hashes do not establish semantic correctness or savings.

## Diff, preservation and review artifacts

Evidence root:
C:/Users/default.LAPTOP-9T9UMS3I/.codex/visualizations/2026/10/22/01a161fe-6ad6-7e22-8369-3dee5722fe65/knowledge-import-ai-001-implementation-20261203

CANDIDATE-MANIFEST.json lists every changed/new path, size and SHA256 (including
unchanged approved documents currently untracked). candidate.patch is portable Git
diff; candidate-raw-bytes.patch additionally reproduces tracked CRLF bytes exactly.
Strict whitespace apply/check/reverse and fresh reconstruction verify both variants;
portable tracked text uses explicit LF normalization only. candidate-source.zip,
FINAL-BINDING-CHECKS.json and FINAL-SEAL.json bind actual bytes, not a report-only
claim. Four tracked application/config changes: .env.example, .gitattributes,
ImportConfiguration.java, application.yml. Remaining code/resources/tests/docs/tools
are additions. Scoped -text prevents canonical/system/SQL body drift across OS.

Legacy tests emitted verification files; archived exact outputs under
legacy-test-generated then restored only known test-written tracked artifacts from
immutable task HEAD and removed only new test-owned outputs. No reset/clean/stash.
All33 preexisting documents and128 sealed C0-v3 artifacts remain unchanged. Task
index0; protected backend41 staged paths, binary diff and raw index remain exact.
Git diff --check and preservation results are in WORKSPACE-FINAL.json. Disposable
owned PostgreSQL stop status/retained volumes are in STOP-EVIDENCE.json.

Review/commit decomposition proposed for HUMAN only: canonical/source reconstruction;
isolated store/schema/role readiness; worker/provider/API; tests and source-bound
review/docs. Keep coherent dependencies; do not split safety guards from writer.
Shared-doc/thesis proposal and full patch are included; canonical dirty docs not
edited. No stage/commit/push, PR, production migration/flag enablement or deploy.
