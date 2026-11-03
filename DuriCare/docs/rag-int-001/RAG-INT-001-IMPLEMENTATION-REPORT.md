> Superseded for current review — 2026-11-03: see [F1/F2 remediation report](RAG-INT-001-REMEDIATION-REPORT.md) and separate HUMAN scheduler display approval. The implementation report and905-case counts below are historical, not the current candidate verification.

# RAG-INT-001 implementation report

**RAG-INT-001 PARTIALLY IMPLEMENTED — NAMED GATES REMAIN**

Date: 2026-11-02 Asia/Bangkok. Backend implementation and synthetic verification
are ready for HUMAN review; real bindings/provider acceptance, actual-image
migration and live release gates remain. This is an uncommitted candidate.

## Authority, baseline and isolation

HUMAN supplied RAG-INT-001 IMPLEMENT NOW and separately approved snapshot plus
restoration of verified outside-task formatter changes, preserving integration
code/tests/docs and regenerating SQL. The frozen nine-file normative packet is
unchanged: `d8d3fc8685eb70e17de3b244a7cce390bf92e389717a38eb0705ff44e329043e`.
Separate existing approval/clarification records remain authority; frozen proposal
headers are not rewritten. Disabled account bearer authentication remains401;
domain forbidden remains403.

Worktree: `E:/CTU/LuanVan/duricare-worktrees/rag-int-001-governed-retrieval`.
Branch: `be/RAG-INT-001-governed-retrieval`.
Verified and chosen backend baseline: `b1902f1cd7fbd6691434d204f0fc3af347233d52`.
Observed frontend main: `fda252e27b0ce8b97369d10ebbc7004e5c53925e`.
Observed docs main: `c7981df9ac6fe054d11449f7402141e7e9af2b0e`.
Fresh final connected GitHub MCP observations match all three entry SHAs; no
rebase/merge/pull was performed. `task-baseline.json` and final-remote JSON retain
transport/times. Approved shared docs remain immutable3903e3a3adc3e5a7dd74583012bdda32c618b995;
newer docs main is a verified reference, not new contract approval.

Required workspace/repository/worktree instructions, backend skill and approved
project/domain/workflow/thesis packet were loaded. The backend skill's historical
live-acceptance language does not authorize real calls here. No subagents used.

## Actual implementation

| Package | Implemented | Remaining boundary |
| --- | --- | --- |
| P3-A | Typed optional11-key KnowledgeProvenance; bounded request-local collector; nullable internal JSONB evidence on AgentMessage/Alert; explicit guarded expansion and readiness | Real migration NOT RUN; existing rows keep null, no inferred backfill |
| P3-B | Batch PG authority, exact active head/accepted successful run/snapshot/receipt/fingerprint/point/payload/hash validation; ordered SHARE-lock A/B; atomic output admission; integrated GateV1 readiness | Provider capability is not proven by flags or declared metadata |
| P3-C | Existing search/tool integration; one embedding per search invocation reused across legacy and C/2C/4C/8C governed rounds;64 distinct/4calls; exact filters/dedup/raw-cosine merge/existing final ranking; internal outage/budget diagnostics | Real shared fingerprint, service/network behavior NOT RUN |
| P3-D | Same tool registry and authorization; trusted collector across chat/tool-loop/fallback/scheduler; server citations; full-answer refusal/no retry; short conversation preparation and atomic message pair; alert commit before notification | Existing history is historical context, not a current eligibility certificate; no end-to-end live acceptance |
| P3-E | Reader/activation startup capability checks; exact read-only A/B catalog/privacy verification with LF/CRLF normalization after authenticating pinned verifier; concrete Qdrant read adapter; defaults and release gates documented | Query adapter is deliberately unregistered; real worker/read provider bindings and acceptance remain isolated gates |

No ingestion, Hard Alert thresholds/consecutive-N/recovery, deterministic
analysis, sensor acquisition semantics, dependency versions, frontend, CI/Compose
or deployment configuration was refactored. Public AgentAskResponse,
MessageResponse and toolsUsed signatures stay unchanged. KnowledgeHit.provenance
is additive/optional and omitted for legacy hits. Both new entity properties are
JsonIgnore; existing alert.message1000 bound is preserved.

PG produces the trusted hit text/attribution. The full vector projection must
match it; rejected/raw vector text is never used as an authoritative hit. New
evidence bundle contains only schemaVersion1, gateVersion DURI-GOV-GATE-1,
admittedAt and admitted references. No private review/audit data, prompt/token,
raw tool payload or sensor evidence is stored in this bundle. Actual HTTP/tool
canaries verify private author/review fields do not reach model-visible tool
payload, citation or legacy REST. `synthetic-citation-example.json` extracts an
observed synthetic HTTP response rather than inventing a runtime example.

## Gate and transaction behavior

A locks distinct source rows and publication heads in ascending canonical UUID
text/PG order, checks the selected refs in one short transaction, and commits
before model dispatch. The tool-loop advisor rechecks already-used refs before
each dispatch; scheduler preloaded evidence and Gemini429→DeepSeek fallback use
the same collector. No source locks span vector/model/notification calls.

B checks the same identities under SHARE locks. Revoke/replacement or PG failure
rejects the entire answer using exactly:

> Nguồn tri thức đã thay đổi hoặc chưa thể xác minh. Vui lòng hỏi lại.

There is no automatic model retry. Chat persists USER+ASSISTANT+evidence within
the final B transaction or none of them. Scheduler persists alert+bundle within
B, then notifies only after commit; rejection saves/sends nothing. A preliminary
answer/citation B is followed by another B at actual persistence, closing the
return-to-save gap. Source/transaction failures do not invoke persistence twice.
Ordered-lock race tests use latches and actual PG lock-wait observation, not sleep
as evidence of ordering. Persistence failure rolls back the pair and evidence.

Revoke before A wins/refills; between A/B discards generated output; after A
cannot retract model input; after B cannot guarantee prevention of admitted
delivery or retract history/alerts. A refused new chat may retain an empty
prepared conversation. Preparation is bounded10s; Gate A/B transactions10s.
Concurrent requests can perform model work in parallel on the same conversation;
final append uses the owned conversation lock. No cross-instance model-call
serialization or request ordering guarantee was added.

## Schema, startup and defaults

Reviewed explicit SQL: `DuriCare/src/main/resources/db/governed-evidence-expand.sql`.
Only expansion DDL: nullable JSONB knowledge_evidence on agent_message and alert,
without default/backfill/new index/new trigger/function replacement. SQL requires
authenticated corrected B worker verifier/catalog/ownership/privacy prerequisites,
rejects incompatible columns/grants/drift atomically, uses lock timeout5s and
statement timeout60s, and supports a compatible repeat. It is never invoked by
startup. Existing A/B SQL/function bodies remain unchanged.

New JPA mappings exist with reader OFF too. **This candidate requires explicit
evidence expansion before startup against a baseline database.** Before expansion,
disposable startup rejects the missing column and does not silently add it;
after expansion startup succeeds with validate and reader/activation OFF. Existing
baseline ConversationDatabasePrivacy/IotLabDatabaseSafety still issue ALTER RLS
and REVOKE; they were not removed. The startup probe pre-establishes that baseline
privacy metadata to distinguish existing hardening from new evidence DDL and
asserts unchanged catalog/columns. A DDL-incapable production role startup is NOT
proven by this task.

YAML remains ddl-auto=validate, API defaultfalse, workerfalse, activationfalse,
readerfalse, vector schema initializationfalse and startup ingestfalse. OFF path
does not query governed PG/vector or resolve a query adapter. Narrow existing
contexts can omit transaction/advisor beans while reader is OFF; enabled governed
persistence still requires a transaction manager and enabled model dispatch an
actual advisor. Public client/tool signatures remain compatible.

`.env.example` now documents the five existing API placeholder bindings: API
enabled, embedding model ID, revision, dimension and collection. No real.env was
read or edited. No invented worker/activation/reader.env aliases were added.
The optional canonical max-model-rounds property defaults8 and rejects outside
1..8. C must be1..8, not silently clamped. Missing/ambiguous query binding, schema,
receipts, evidence privacy, mismatched fingerprint or collection collision deny
reader/activation readiness. A declared port fingerprint is not real provider
acceptance. See RELEASE-AND-CONFIGURATION.md for exact settings and operator gates.

## Verification actually run

| Run | PASS | FAIL | ERROR | SKIP | Scope |
| --- | ---: | ---: | ---: | ---: | --- |
| Final broad offline regression | 903 | 0 | 0 | 2 | 905 cases, source-bound frozen candidate; includes 45 new governed cases |
| Focused remediation + PG/consumer | 60 | 0 | 0 | 0 | Includes narrow-context/auth compatibility and new consumer/PG tests; overlaps broad |
| Exact old-baseline unit compilation | 20 | 0 | 0 | 0 | Separate b1902f1 source build; not candidate unique coverage |
| Before/after evidence startup probes | 2 | 0 | 0 | 0 | Before missing-column rejection; after startup; unchanged prehardened catalog |
| Old source-built API/writer after expansion | 1 | 0 | 0 | 0 | Old ORM writes/nulls, retained existing synthetic JSONB, private legacy REST |
| Deterministic generator checks | 4 artifacts | 0 | 0 | 0 | Catalog query, expansion SQL, gate fixture, consumer fixture exactly reproduce tested inputs |

Final broad evidence: `frozen-candidate\runs\20261102-173047-Regression`. Commands:

```powershell
powershell.exe -NoProfile -File E:/CTU/LuanVan/verification/rag-int-001/frozen-candidate/Run-Tests.ps1 -Suite Regression
powershell.exe -NoProfile -File E:/CTU/LuanVan/verification/rag-int-001/frozen-candidate/Run-Tests.ps1 -Suite ConsumerPg
powershell.exe -NoProfile -File E:/CTU/LuanVan/verification/rag-int-001/old-baseline-bridge/Run-Tests.ps1 -Suite Unit
# External javac/JUnit launch arguments and synthetic runners are retained with each probe.
```

Java17/Maven offline, cached PostgreSQL17 container
duricare-rag-int-001-test (8a7f5850a004322b08ff8ef9b28ece51503a2db9a023ba89c10e39642601bf7a),
127.0.0.1:55450/duricare_rag_int_001_test, synthetic non-superuser/non-BYPASSRLS
gov001_owner. All model/vector/MQTT/notification/weather/IoT remote ports mocked
or synthetic localhost fixtures; no real credential/environment file loaded.
Test-time reader/activation ON is confined to isolated synthetic contexts.
Final disposable-postgres-final.json verifies PostgreSQL17, non-superuser/
non-BYPASSRLS role, zero other sessions, then stopping only the exact task-owned
container. Its volume and four schemas (including failed/interrupted fixture
residue) are retained for review. No whole-database zero-residue claim is made.

Exact SKIP cases:

- `ctu.project.DuriCare.expert.ExpertPhase1AIntegrationTest#browserEvidenceUsesRealPilotAccountsWhenExplicitlyEnabled`
- `ctu.project.DuriCare.knowledge.governance.PublicationMigrationTest#capturePristineDisposableCatalogOnlyWhenExplicitlyRequested`

Excluded real-env DuriCareApplicationTests, opt-in *LiveTest, actual deployed
image/provider/network/manual UI/production migration/backup restore/operational
rollback rehearsal: **NOT RUN**, not SKIP or PASS. All existing auth/GOV identity,
conversation/Agent/knowledge, farm/history, IoT/MQTT/source and Hard Alert suites
selected by the offline runner are listed with exact methods/XML in
final-regression-results.json. No overlapping runs are added as unique coverage.

ACCEPTANCE-EVIDENCE.md, acceptance-evidence.json and task-acceptance-matrix.json
map named methods to the frozen oracles and twenty implementation requirements.
Suite-level publication regression evidence is not an independent claim that each
full/live publication oracle passed. Frontend cases remain NOT RUN. Prompt
injection fixture verifies unchanged system prompt/tool-data boundaries and loop
bounds with mocks; real-model resistance and agronomic validity are not evaluated.

## Failed/interrupted work retained

run-history.json retains all initial compiler/assertion/fixture errors rather
than replacing them with green totals. These included historical fixture prefix,
CRLF worker SQL input, canonical JSONB key order, Mockito restubbing, actual tier
C vs assumed A, tool response accessor, generic test inference, missing Runtime
in a narrow context and the broad compatibility failures corrected above.

The first broad run was interrupted after source changed; it is not final
evidence. The first frozen broad run reported905 cases/3FAIL/46ERROR/2SKIP:
narrow context dependencies/extra mocked-chat mode check and archive-export CRLF
worker fixture input. The corrected broad run above supersedes it. Original SQL
semantics/guards and assertions were preserved; no test was dropped to get green.
Old bridge diagnostic attempts failed first on raw historical SQL newline input,
then inherited DynamicPropertySource duplication; standalone canonical-LF fixture
passed. Startup diagnostic initially detected baseline RLS/ACL hardening; the
final probe explicitly prepares that known baseline and retains catalog assertions.

Outside-task formatter changes were snapshotted/restored only under explicit
HUMAN authority. Both snapshot archives and restoration manifests retain exact
paths; actor/cause is not inferred. Tests ran on a frozen plain source copy to
avoid another moving-input claim. Final worktree main/test/pom matches the tested
copy after LF/CRLF normalization (192 raw
newline differences from Windows export/checkout). Frozen run source-before and
source-after bind exact test bytes; candidate reconstruction verifies Git-normalized
content independently. No foreign workspace was repaired.

## Review artifacts and preservation

Evidence root: `E:/CTU/LuanVan/verification/rag-int-001`.
Full candidate.patch includes new/untracked task files; changed-files.json and
CHANGED-FILES.md give exact new/modified paths, raw/Git-normalized hashes and
sizes. candidate-diff-check.json records full whitespace/apply/reverse/reconstruction
checks; git-diff-check.txt records actual worktree diff checking. No files staged.
The patch is generated after this report; its SHA and exact file count are in
candidate-diff-check.json, avoiding a circular report/patch hash.

Observed exception: docs/ai has a changed untracked filename (two entry/final path keys with different character encoding). Its HEAD/branch/staged diff remain unchanged; exact names/hashes are in protected-workspace-verification.json. All other inspected pre-existing workspaces match entry. Cause/actor is not inferred; this task did not rename or restore that foreign file.
Original backend remains feature/expert-role at7386f35d2dfded9b6740ee21641f7bdb9a54e12d,
with41 staged entries and staged binary diff SHA-256
9b6792890c3a7820667852e85a204f30ea69603af2e794abae1bc43b5890f4bb.
Task index is empty; protected-workspace-verification.json retains fresh checks.
73dc/ebc8 contents and real env values were excluded. The nine normative files
were rehashed unchanged.

Canonical docs checkout remains untouched. shared-docs.patch appends eight
registers plus two sanitized records against verified observed docs mainc7981df9…;
apply/whitespace/reverse checks and eight Git blob hashes are retained. This is a
proposed task-only patch, not a canonical docs update/publication/approval.
FRONTEND-HANDOFF.md records compatibility without editing frontend or FE-003.

## Named release gates and rollback limits

1. HUMAN review/approval of exact candidate and proposed Git decomposition; no
   stage/commit/push/PR/merge has occurred.
2. Explicit worker embedding/vector and reader query bean bindings; verified
   common immutable embedding fingerprint for legacy and governed data; isolated
   real cosine collection with expected dimension/projection. Native adapter code
   exists but is not automatically registered and provisions nothing.
3. Separate live acceptance of publication mutations/receipts/idempotency/retry/
   revoke, real indexing/leases/recovery/cleanup, activation and consumer citations.
   Prior HUMAN-reported deploy/read-only ADMIN smoke does not accept these gates.
4. Review actual target schema/role privileges, authenticated corrected B receipts,
   privacy and effective startup config. Separate real migration authorization,
   backup/restore verification, actual image before/after rehearsal and rollout
   monitoring/performance acceptance. No real migration was run here.
5. Operational rollback/backup restoration, real provider failures/delivery and
   broader security/field/agronomic acceptance remain untested. No zero-data-loss
   or production rollback guarantee is claimed.

Rollout sequence remains expand→validate→review bindings→separately approve
activation/reader. Keep flags OFF during schema/code compatibility rollout.
Preferred code rollback retains nullable evidence columns and immutable history;
old source-built mappings/writers were tested after expansion. Actual deployed
image rollback was not. Dropping evidence columns loses provenance and requires
separate retention/schema review; no destructive rollback SQL is executed or
recommended as the routine code rollback. See configuration guide for exact SQL
preconditions, operator procedure and baseline privacy-initializer caveat.

Proposed HUMAN commit/PR decomposition (none created): P3-A explicit schema/types;
P3-B authoritative gates/readiness; P3-C retrieval/native adapter; P3-D consumer
integration and atomic persistence; P3-E tests/configuration/evidence/docs proposal.
Order dependencies together where needed so no intermediate deploy lacks expansion
or advertises reader capability. Each commit/PR needs the applicable shared
approval/review; docs publication remains a separate HUMAN action.
