# RAG-PUB-001A — implementation report

## Independent review remediation — 2026-10-31

The original 42-file candidate matched its recorded hashes at review entry. An
independent standalone MVC probe reproduced unsupported request media types being
mapped to HTTP 500 by PublicationHttpAdvice. The local remediation maps
HttpMediaTypeNotSupportedException to the approved 400 invalid_request envelope.
A regression covers all four mutation routes with text/plain, application/xml
and application/octet-stream, no service invocation and no-store responses.
The regression failed before the fix (expected 400, actual 500); the final
PublicationFoundationTest run passed 20/20 with no failures/errors/skips.

The 788 PASS / 2 SKIP regression below remains evidence for the original candidate,
not a rerun after this remediation. PostgreSQL/startup/concurrency and the broad
suite were NOT RUN again: Docker Desktop Linux engine pipe is unavailable.
Review evidence, revised 42-file manifest/full diff and remediation-only patch:
E:/CTU/LuanVan/verification/rag-pub-001a-independent-review-2026-10-31/.
No schema, privileges, startup behavior, auth 401/403, contract, feature flags or
provider behavior changed. Commit/push and subsequent phases remain gated on
review of the revised diff and outstanding verification. An extra pre-existing
reading-display evidence change in this worktree is excluded and preserved.

The remainder is the original implementation report, retained as historical
evidence; its exact-candidate hashes/test statements refer to the original packet.

Status: **RAG-PUB-001A FOUNDATION READY FOR HUMAN REVIEW**. Review record prepared 2026-10-31 (Asia/Bangkok); test timestamps below are the actual recorded UTC run times, not the review date. This is an uncommitted backend candidate for Prompt02 only. No release or Git publication authority is inferred.

## Approval, immutable baseline and scope

HUMAN approved D01–D06 of the exact nine-file packet `d8d3fc8685eb70e17de3b244a7cce390bf92e389717a38eb0705ff44e329043e`. Separate records `HUMAN-APPROVAL.json` and `HUMAN-AUTH-CLARIFICATION.json` live in `E:/CTU/LuanVan/verification/rag-pub-001a-foundation`. Frozen normative files, including their historical proposal labels, are unchanged. HUMAN confirmed disabled ADMIN bearer HTTP401, domain forbidden403; PUB-01's broader403 wording is interpreted by this separate approval, never edited in place.

Chosen backend main: `b80d5ccf77dbdb4692b35730ff19b3bcbd353181`. Worktree `E:/CTU/LuanVan/duricare-worktrees/rag-pub-001a-foundation`, branch `be/RAG-PUB-001A-foundation`. GitHub MCP entry and final checks found no drift: frontend `d08482238f45d30d87a1f052bf7df84eb50479dd`, docs `3903e3a3adc3e5a7dd74583012bdda32c618b995`. Exact timestamps/raw transport are in `remote-baseline.json`, `remote-final.json` and `task-baseline.json`.

Approved shared docs are the P0 verified3903 packet. Docs13705fec163a4178eeb31b94489beb44ac9edb23 and backend reference ac9bcae38e2676bba3d7d037da346c141b16d10e are reference-only, not main or contract approval. Workspace/baseline policy, repo/worktree instructions and DuriCare/SKILL were explicitly loaded; preserved unchanged.

## Actual implementation

- Five additive publication/head/job/run/event entities and explicit PostgreSQL schema. Job is the durable outbox. Immutable approved revision/decision/chunk/actor/fingerprint snapshots; canonical UTF8 SHA256 recomputed independently in PG and Java; exact approved golden fixtures reused. UUID/FK/composite ownership, one pending/active per source, one live job/publication, global actor/request receipt and source/receipt-version constraints, bounded indexes and deferred head/event coherence. No legacy columns or uniqueness changed.
- Transactional ADMIN-only publish/status/detail/job/run/event/retry/revoke/receipt services and the exact eleven admin routes. Persisted account role/enabled/farm recheck precedes module/schema gates. Actor cannot be supplied by client. PG locks serialize first-write, version changes and duplicate requests; retries/replays return stored original receipts, no inferred ACTIVE response.
- Publish accepts latest eligible APPROVED immutable revision and creates PENDING + QUEUED INDEX + head + event/receipt atomically. Strict JSON/query validation, duplicate keys/trailing documents,16KiB body bound, safe integers/UUID/enums/UTF16, no-store/Location/sanitized errors. Exact retrieval allowlist excludes professional/private review fields. Frozen wire schema requires lower-case `http://`/`https://`; incompatible uppercase scheme approved metadata is rejected without rewriting the snapshot.
- Pending revoke clears its pointer, cancels INDEX, increments fence and preserves original approval/receipt/history; republish uses a new identity/generation. Retry endpoints accept eligible FAILED history with new linked jobs and unchanged manifest. Positive retry fixtures seed future FAILED history under a temporary fixture-only guard disable/restore; this is not execution of a worker.
- Readiness authenticates verifier bodies/ownership/options before execution, compares pinned catalog/constraints/triggers/indexes/RLS/privileges and denies unknown drift. Early startup environment guard and Hibernate customizer forbid automatic DDL/SQL initialization even with flags off. Default `ddl-auto: validate`, `sql.init.mode: never` remain unchanged.
- Four feature flags default false. Worker, activation and governed-reader true overrides fail startup because unavailable in A. API true requires explicit model identity/revision/dimension and isolated collection. These are identity strings, not provider verification. No new provider/vector initialization or invocation.

New image **requires explicit expansion even with flags off**, because five entity mappings participate in Hibernate validate. Before expansion startup fails without silently applying DDL; after expansion validate succeeds. This operational ordering is mandatory, not zero-downtime evidence.

## Actual test results

Final exact-candidate offline regression: `runs/20261030-120957-Regression`, started2026-10-30T05:10:03.4585736Z, finished2026-10-30T05:15:38.5974199Z. Command:

```powershell
powershell.exe -NoProfile -File E:/CTU/LuanVan/verification/rag-pub-001a-foundation/Run-Tests.ps1 -Suite Regression
```

Runner uses Maven `-o`, selection `*Test,!DuriCareApplicationTests,!*LiveTest`, synthetic configuration, mocked external beans, localhost disposable PostgreSQL17 database `duricare_rag_pub_001a_test` at127.0.0.1:55448. No real `.env` was loaded. Disposable database tests use a non-superuser/non-bypass role. No production/live tests authorized.

**790 total:788 PASS,0 FAIL,0 ERROR,2 SKIP.** Publication tests:19 foundation PASS;16 HTTP/PG integration PASS;17 migration PASS +1 opt-in capture SKIP;4 startup PASS. Remaining legacy backend tests:732 PASS +1 browser SKIP. Existing GOV/identity, BE-002, IoT/IOT-003/IOT-004, MQTT, alerts/recovery, Agent/tool/citation/scheduler fixtures are included in named class results. This does not include frontend or live provider testing.

SKIP: `ExpertPhase1AIntegrationTest.browserEvidenceUsesRealPilotAccountsWhenExplicitlyEnabled` (browser opt-in disabled); `PublicationMigrationTest.capturePristineDisposableCatalogOnlyWhenExplicitlyRequested` (capture property absent). `DuriCareApplicationTests` and `*LiveTest` are **NOT RUN**, excluded deliberately to avoid uncontrolled startup/live service assumptions. FE/browser visual suite, real provider, actual deployed image/backup restore and production migration are NOT RUN.

Separate offline domain probe:3 actor cases PASS (disabled ADMIN, persisted EXPERT role, invalid farm assignment); each maps actual ForbiddenException to403 before config/schema. Not added to790 JUnit count. Sandbox Mockito attach initially failed; raw attempt retained as `domain-auth-probe-sandbox.json`; escalated offline rerun PASS in `domain-auth-probe.json`. Existing bearer security tests retain HTTP401.

Final run binds407 main/test/pom inputs before and after: equal and current source matches. Documentation/evidence finalized afterward; no source or assertion changed after final run. XML, native logs, HTTP evidence and exact source hashes are retained under the run. `NAMED-TEST-RESULTS.md` and `test-results.json` list actual per-case results; overlapping reruns are not summed.

Earlier failed attempts remain evidence, not acceptance PASS: parser/catalog-generator issues, placeholder-vs-schema function hash, CGLIB repository-field access, Windows JVM attach/temp path/native stderr handling, and historical fixtures using unsafe Hibernate generation/missing their expected disposable role. The broad failed run had59 errors. Production schema guards stayed strict; five old fixture initializers now explicitly construct synthetic historical schemas before application validate using test-only HistoricalJpaFixture. Existing test method bodies/assertions are unchanged (see fixture-preservation.json). No failures are hidden by excluding those regression classes.

Final Docker state inspection/explicit stop **NOT RUN**: after successful final test completion Docker engine pipe became unavailable. Container/volume retained, no unrelated service started/stopped or volume deleted. See disposable-final-state.json. This does not invalidate captured completed PG tests or prove current container state.

## Diff, migration and preservation evidence

Artifact root: `E:/CTU/LuanVan/verification/rag-pub-001a-foundation`.

- `changed-files.json`: exact repository changed/new paths, status, raw bytes and SHA256; `candidate.patch`: full tracked+untracked task diff relative to pinned backend; `candidate-stat.txt`: actual patch stats. Generated legacy regression outputs moved to external evidence; tracked historical reading-display output restored byte-for-byte to task baseline.
- `diff-validation.json`: actual git diff --check, all-file whitespace/apply check, reconstructed candidate comparison and reverse applicability. No staging/commit/push/PR/merge/Project/deploy action.
- `preservation.json`: entry-vs-final seven protected workspace content/HEAD/branch/status/index/staged hashes, original41 staged entries, all47 frozen contract artifacts and115 P0 files, plus authorized new worktree only. Six protected diff-checks clean; preexisting frontend favicon whitespace remains separate if reported there, not repaired.
- `acceptance-evidence.json` / `ACCEPTANCE-EVIDENCE.md`: all approved PUB/RET/FE-PUB/COMPAT cases conservatively mapped to foundation assertions. PARTIAL support is not full acceptance PASS; worker/retrieval/FE cases remain NOT RUN. Normative acceptance matrix unchanged.
- `artifact-manifest.json`: external evidence/scripts/log hashes; temporary .checks/.uds and self-index excluded. `docs-task-only.patch` / docs-follow-up-manifest.json: eight task/thesis register updates and sanitized evidence summary against immutable reference13705fec, not edits to dirty canonical docs. P0 and Prompt01 proposed patches remain independent inputs requiring reconciliation.

Explicit release SQL: `src/main/resources/db/knowledge-publication-foundation.sql`; pinned definitions: knowledge-publication-catalog.json. Generator distinguishes disposable bootstrap output under target from reviewed release SQL. No real migration executed. SQL lock/statement timeouts, owner/role prerequisites, strict repeat/partial-schema/drift rejection and retained history are documented in MIGRATION-REVIEW.md. SQL/JPA/privacy changes are additive; no CI/deployment/dependency changes.

## Remaining gates and recovery limits

Prompt03 worker/leases/fenced runs/vector verification/activation/cleanup/reconciliation and Prompt04 FE are not authorized or implemented. Governed retrieval, GateA/B consumers, citations/evidence bundle and two nullable knowledge_evidence columns are later integration scope. Foundation intentionally rejects worker run insertion/activation at SQL level; a future worker requires separately reviewed compatible guard expansion, not merely turning on a flag. API enablement, actual DB target/PG owner-role graph/catalog portability, backup/restore/image rollout and any live providers require separate HUMAN authorization and evidence.

Rollback plan retains five tables/jobs/receipts/events, disables new requests and uses a separately verified compatible image; no destructive down migration. Disposable repeat/preservation and unchanged old Governance JPA mappings are tested; actual old image, crashed worker, operational rollback/restore and real role graph NOT VERIFIED. Do not claim zero data loss, production rollback safety, anti-DBA protection, deployed readiness or scientific knowledge validation. Approval is a professional workflow state, not scientific correctness. P0 historical manual16 remains7 PASS/6 PARTIAL/1 SKIP/2 NOT RUN; deployed artifact/datasource acceptance remains NOT VERIFIED.

Recommended later HUMAN commit decomposition: (1) additive SQL/catalog/generators/entities/startup safety and migration tests; (2) domain/API/outbox/idempotency and HTTP/concurrency tests; (3) historical fixture initialization adaptations plus implementation/evidence/handoff documentation. Review cohesive full candidate first; no commits created. HUMAN may choose a single cohesive commit if splitting would leave an uncompilable intermediate state.


## Post-publication documentation follow-up — 2026-10-31

Foundation is implemented, tested and pushed at backend `e078881f6cfa438a36150cbfb4f4a394fb39c8e5` on `be/RAG-PUB-001A-foundation` (42 reviewed files). HUMAN authorized commit/push after review. It is **not merged or deployed**: freshly observed backend main remains `b80d5ccf77dbdb4692b35730ff19b3bcbd353181`. FE main is `d08482238f45d30d87a1f052bf7df84eb50479dd` (R8.6 integrated); docs main remains `3903e3a3adc3e5a7dd74583012bdda32c618b995`. Existing docs commits13705fec/ac9bcae remain reference-only, not integrated.

HUMAN approved D01–D06 of packet `d8d3fc8685eb70e17de3b244a7cce390bf92e389717a38eb0705ff44e329043e`, recorded separately from its frozen proposal files; disabled bearer retains401 and domain forbidden403. No normative file is rewritten. See [foundation source](https://github.com/itzkoi-ctu/duricare-backend/blob/e078881f6cfa438a36150cbfb4f4a394fb39c8e5/DuriCare/docs/knowledge-publication/RAG-PUB-001A-IMPLEMENTATION-REPORT.md) and [current sanitized evidence](E:/CTU/LuanVan/docs/ai/thesis/evidence/RAG-PUB-001A/2026-10-31-summary.json).

Final offline regression: **789 PASS,0 FAIL,0 ERROR,2 SKIP /791**, run20261031-135748-Regression; focused57 PASS/1 SKIP /58. Counts overlap and must not be added. PostgreSQL17.11 disposable loopback DB, non-superuser/non-BYPASSRLS role, mocked providers, stable source hashes. Independent P2 unsupported-media500 defect was reproduced, then corrected to400 invalid_request with red/green regression. Two broad skips: opt-in browser evidence and pristine catalog capture. Live suites, DuriCareApplicationTests, production migration/image/backup restore and deployed acceptance NOT RUN. Prior788 PASS/2 SKIP and Docker-unavailable statements are historical; rerun closed that local test gate.

Worker, activation, governed retrieval and publication FE remain unimplemented; four flags default false. New image requires explicit expansion before startup even with flags off; automatic DDL is forbidden. No production migration or release authority follows. P0 manual16 stays7 PASS/6 PARTIAL/1 SKIP/2 NOT RUN; scientific/semantic RAG quality remains unevaluated. Prompt03/04 require explicit scope authorization and the same pinned contract/foundation; no task was dispatched.

This addendum is a new uncommitted documentation follow-up after e078881. Earlier NOT RUN/uncommitted/Git authority statements above retain their dated scope. Current test and push evidence supersede those old gates; no merge/release or future package authority is inferred.


## CRLF source correction follow-up — 2026-10-31

The generator and release SQL now normalize both actual and expected verifier
text in the three outer authentication checks using chr(13)/chr(10). Embedded
verifier/catalog bodies and security checks are unchanged. A narrow .gitattributes
rule keeps the release SQL at LF; arbitrary whole-script CRLF conversion remains
unsupported because catalog function definitions are pinned. Six new migration
cases cover stored/expected LF/CRLF, CRLF publication-verifier repeat and rejection
of altered bodies. Latest focused suite: 63 PASS/1 SKIP,
0 FAIL/ERROR /64 total, disposable PG; source hashes stable. Broad789
PASS/2 SKIP remains the prior source revision, not a rerun on this correction.
The initial new-test attempt had4 connection errors while Docker was off; retained
separately, not counted as a red behavioral proof. The preceding independent
probe reproduced the original CRLF-script failure and verified the SQL correction.

Corrected public SQL was already applied to HUMAN-confirmed Supabase TEST project
zvuwxyflrtvbgpjlnbxi, migration20261031114530. Catalog verifier returnedNULL;
five new tables have RLS and0 rows; inspected Governance row counts unchanged.
This is TEST expansion evidence, not deployed/backend/production acceptance.
Source/generator correction is currently uncommitted after e078881; requires review
and separate Git approval. Report/diff/evidence:
E:/CTU/LuanVan/verification/rag-pub-001a-crlf-source-fix-2026-10-31/.
No new remote migration, feature activation, provider or deploy in this source task.
