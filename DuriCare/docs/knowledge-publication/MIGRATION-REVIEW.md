# RAG-PUB-001A — Migration/startup/recovery review pack

Contract: exact nine-file packet SHA-256
`d8d3fc8685eb70e17de3b244a7cce390bf92e389717a38eb0705ff44e329043e`.
D01–D06 HUMAN approval is recorded separately in
`E:/CTU/LuanVan/verification/rag-pub-001a-foundation/HUMAN-APPROVAL.json`.
Frozen normative files retain their original proposal labels/bytes; this approval
record supplies authority. Prompt 02 permits code and disposable tests only.

## Delivered expansion

Explicit resource `src/main/resources/db/knowledge-publication-foundation.sql`:
five tables `knowledge_publication_head`, `knowledge_publication`,
`knowledge_publication_job`, `knowledge_publication_run`,
`knowledge_publication_event`. Job is the transactional outbox, no broker/dual write.
UUID identities/FKs, same-publication job/run links, partial uniques for one ACTIVE,
one PENDING and one live job per publication, actor/request idempotency and
source/receipt-version uniqueness. Head/source/manifest/approved decision bindings
are guarded at commit. Events/receipts/history are retained and append-only.
No new column in Sensor/Reading/IoT/Agent/Alert or existing Governance tables.

PG recomputes canonical manifest/approval/fingerprint hashes from exact approved
revision/chunk/decision data; private fields do not enter retrieval projection.
Generation/version and accepted request/outbox/audit/head updates are atomic.
Prepared statements qualify schema identifiers; schema token must match the
validated lowercase identifier convention. No extension/Flyway/Liquibase/dependency.

**Package A deliberately rejects worker runs and activation in SQL and startup.**
Its normal writer creates QUEUED INDEX jobs, PENDING manifests and explicit revoke.
Retry services accept previously FAILED history but this package does not execute
a job to FAILED/SUCCEEDED. Positive retry tests seed synthetic future history with
the trigger temporarily disabled in the disposable fixture, restore it exactly,
then exercise the actual API. This is no proof of worker execution/leases/indexing.
Prompt 03 needs a separately reviewed guard expansion as well as a worker.

## Preflight and exact readiness

Migration transaction sets lock/statement timeouts, requires current governance
owner and authenticates existing Governance verifier bodies/security metadata
before calling them. A partial five-table schema or catalog drift fails atomically;
repeat execution verifies exact existing state before any CREATE OR REPLACE/trigger
statement. The pinned catalog JSON was captured from a pristine disposable PG17
fixture; it describes definitions, never deployment results or current data.

`PublicationSchema` authenticates its own verifier body/signature/owner/language/
search_path/options before execution. The verifier compares exact columns,
defaults, constraints, indexes, trigger definitions/enabled states and function
bodies/options; checks table/function ownership, RLS/no browser policies, PUBLIC
and browser/parent role privileges, columns and MAINTAIN where supported.
Unknown/uninspectable privileges/config/catalog deny readiness. No automatic repair
or inherited parent/cloud role mutation. No sequences are added by these UUID tables.

Regenerate release SQL with the reviewed generator and pinned catalog only.
`--bootstrap-fixture` writes unchecked capture SQL solely under `target/publication`,
never the release resource. Catalog recapture requires a new pristine disposable
schema and review of exact definitions; never capture a deployment catalog as its
own approval. Readiness is not a substitute for SQL/operator/target approval.

## Startup/deployment ordering — future HUMAN/operator action

1. Review exact SQL/catalog/code diff, engine/owner/role graph and backup/restore
   evidence. Obtain separate permission for the actual database/image/maintenance
   plan; none was granted or used in this task.
2. Existing approved image may continue using legacy behavior during additive
   expansion. No foundation table backfill/inferred historical publications.
3. Run reviewed explicit expansion before deploying an image mapping the five new
   tables. Default Hibernate remains `validate`, SQL init `never`; the new image
   fails validation on an unexpanded schema even with all publication flags off.
4. Deploy foundation with all four flags false. Startup environment guard runs
   before SQL initialization; Hibernate customizer also denies update/create/JPA
   generation and automatic SQL init. No collection/model/provider initialization
   is added by this module. Existing unrelated startup privacy behavior is unchanged.
5. If separately authorized, API enablement requires exact readiness plus explicit
   model ID/revision/dimension and an isolated governed collection name. These are
   configuration identity strings in foundation, not verified embeddings/provider
   availability. API enablement creates no ACTIVE publication and calls no provider.

Worker/activation/retrieval default false; true overrides fail startup in this
package. The two nullable `knowledge_evidence` columns, Gate A/B, governed queries,
citations and Agent/scheduler integration belong to later authorized packages and
are not added here. No legacy unique key/IoT flags changed. No CI/Compose edits.

## Rollback/recovery limits

Disable API to stop new requests, retain all five tables/events/receipts/jobs and
use an image whose compatibility has been reviewed. Do not drop/truncate tables,
edit receipts or undo revoke by switching pointers. With no worker/readers in A,
PENDING jobs remain durable and ineligible until a separately approved compatible
worker is introduced. Revoke clears the target pending pointer/cancels the index
job/fences it; no run means no cleanup network work. Replayed keys retain their
original receipt snapshot even after revoke; GET head/detail for current state.

Disposable tests validate migration repeat/preservation and unchanged legacy
Governance JPA mappings against expansion. A deployed old image, production backup
restore, real RLS/grant graph, real migration locks and operational rollback are
**NOT RUN / NOT VERIFIED**. No zero-data-loss, anti-DBA or rollback safety guarantee.
No real database migration, provider, activation, Git publication or deployment.

Named results/commands and failed-then-fixed attempts are in the implementation
report and external run manifests. Historical fixtures now construct their test
model explicitly before app `validate`; their original test bodies/assertions are
preserved. This does not permit production automatic DDL.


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
