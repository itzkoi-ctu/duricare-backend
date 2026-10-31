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
