# RAG-BIND-001 configuration and Task05B handoff

Review candidate only. No real provider, database migration, gate or deployment
was authorized/executed by this task. Base4a5d9bf127175fa33d1f20d149778b01eaf45ac4;
approved nine-file packet d8d3fc8685eb70e17de3b244a7cce390bf92e389717a38eb0705ff44e329043e
and separate scheduler projection approval are retained.

## Effective properties

| Canonical property | Supported environment placeholder/default | Scope |
| --- | --- | --- |
| knowledge.publication.api-enabled | KNOWLEDGE_PUBLICATION_API_ENABLED=false | Existing PG API |
| knowledge.publication.worker-enabled | KNOWLEDGE_PUBLICATION_WORKER_ENABLED=false | Existing worker lifecycle |
| knowledge.publication.activation-enabled | KNOWLEDGE_PUBLICATION_ACTIVATION_ENABLED=false | Requires API+worker+reader |
| knowledge.governed-retrieval.enabled | KNOWLEDGE_GOVERNED_RETRIEVAL_ENABLED=false | Requires API, GateV1, exact evidence/privacy and common legacy identity |
| knowledge.publication.bindings.enabled | literal false; canonical operator property | Explicit factory, still conditional on worker OR reader |
| knowledge.publication.bindings.connection-bean-name | no inferred name | Exactly one GoogleGenAiEmbeddingConnectionDetails bean, selected explicitly |
| knowledge.publication.bindings.qdrant-bean-name | no inferred name | Exactly one QdrantClient bean, selected explicitly |
| knowledge.publication.bindings.manifest-location | no default | file: or classpath: only, at most64KiB; no HTTP fetch |
| knowledge.publication.bindings.manifest-sha256 | no default | SHA-256 of exact UTF-8 manifest bytes, including line endings |
| spring.ai.vectorstore.qdrant.initialize-schema | baseline YAML true | Must explicitly be false when requesting these bindings |

Publication model/revision/dimension/collection remain the existing
KNOWLEDGE_PUBLICATION_EMBEDDING_MODEL_ID, MODEL_REVISION, DIMENSION and COLLECTION
placeholders. Credential remains the existing explicitly selected Google embedding
connection; no new credential alias, copied secret or fallback credential is added.
SDK autoconfiguration names at the pinned versions are
googleGenAiEmbeddingConnectionDetails and qdrantClient; inventory actual bean names
before configuring them. An @Primary marker cannot hide duplicate publication
ports or duplicate named-provider types.

The new aliases resolve through Spring's normal Environment. A higher-priority
canonical property (for example an explicit command-line property) wins; tests
exercise actual SystemEnvironmentPropertySource and canonical property precedence.
Inspect only allowlisted effective flags/property names when accepting an image;
do not dump environment, headers, credentials or full docker-inspect payloads.

## Construction and acceptance boundary

Manifest locations use a lexical allowlist before any ResourceLoader lookup.
Supported forms are absolute file URIs such as file:///E:/records/acceptance.json
or file:///var/records/acceptance.json, and classpath:records/acceptance.json
(an optional single leading slash is supported). Properly encoded spaces and
UTF-8 file names are supported. File authorities, including localhost, UNC with
or without an authority, backslashes, relative/opaque file URIs, query/fragment,
dot path segments, control characters, encoded separators/drive syntax and
double-encoding are refused. Classpath paths also reject percent escapes, colon,
backslash, dot segments and network-style prefixes. No exists, toRealPath or
network-file access is used to classify a location. The operator must still
control mounts, mapped drives, symlinks and classpath packaging; lexical syntax
cannot prove the underlying storage is local. The original reviewer probes are
retained unchanged alongside the additional boundary regression tests.

All OFF/API-only: no new provider plan or port beans, no manifest read, no provider
call or DDL by this module. Existing legacy initializers are separate:
QDRANT_INITIALIZE_SCHEMA defaults true and may provision legacy storage unless
explicitly disabled. Existing RLS/REVOKE startup initializers remain. No whole-app
zero-call or DDL-incapable-role claim follows from the module spy tests.

Worker with API: opt-in factory loads a pinned local acceptance record, verifies
its exact supported profile and explicit provider names, then constructs one
document embedding port and one native vector port. Reader with API additionally
requires accepted common-identity evidence for the selected legacy collection,
and constructs one query port. Reader can be accepted while activation remains OFF.
Activation requires worker+API+reader. Runtime still verifies exact A/B schema,
privacy, receipts, fingerprint, query budgets and model-round limits. Unknown,
ambiguous, mismatched or unaccepted evidence fails closed. No collection describe,
upsert, creation or embedding is used to auto-accept a provider during startup.

The acceptance-manifest hash proves integrity of supplied bytes, not authenticity
of an operator statement or truth of linked evidence. Only HUMAN may accept the
identified underlying execution record and approve its exact manifest/digest.
OPERATOR_ACCEPTED is an external attestation, never set by the application or
inferred from unit tests. The supplied draft has both statuses UNKNOWN and must
fail readiness. Test records simulating acceptance are synthetic fixture inputs,
and establish neither provider acceptance nor real legacy collection compatibility.

Supported explicit profile is narrowly Google Gemini Developer API,
gemini-embedding-001/revision001,3072 dimensions,COSINE, exact content, document
RETRIEVAL_DOCUMENT/query RETRIEVAL_QUERY, no application normalization/title/prefix.
The module reuses the named embedding connection's credential and owns a separate
bounded Google SDK transport; it does not mutate/close the legacy SDK client or
change legacy model/retrieval/ingest behavior. It fixes a verified Spring AI2.0.1
wire omission inside the existing SpringAiPublicationEmbedding adapter. Provider
model/revision execution still needs real acceptance; SDK response metadata that
copies a requested model name does not prove the served immutable revision.

Each SDK call has30s timeout, one SDK attempt, OkHttp connection retry and redirects
disabled. HTTP408 previously caused an additional transport request beneath the
SDK retry setting; the corrected wire test asserts exactly one request. No
embedding-model fallback occurs.429/408/5xx failures return existing sanitized
retry codes; provider bodies/causes are not propagated. Missing/partial/null/
wrong-size/nonfinite vectors and reported truncation are rejected. Gemini's
unsupported autoTruncate option is not sent; client text is never truncated.
Absence of a truncation report is not proof of server behavior; long-input
acceptance is an explicit05B gate.

Legacy identity remains UNKNOWN. Spring AI2.0.1's existing model sends no taskType
despite the YAML declaration. Historical vectors cannot be certified from model
name or3072 dimensions. Do not relabel that collection or edit pending-job
fingerprints to satisfy a guard. New accepted legacy test data must be generated
under the same pinned model/document/query/preprocessing profile in a separately
authorized isolated matched corpus. No re-embedding of a real legacy collection
is included here.

## Flags-OFF image integration prerequisites

1. HUMAN reviews the exact code/docs/tests/diff and separately authorizes Git.
   Human creates/merges the PR and controls deployment under existing CI/CD.
2. Verify actual image/source and effective API/worker/activation/reader flags;
   keep the three gates and bindings OFF. Preserve validate and SQL init never,
   explicitly set QDRANT_INITIALIZE_SCHEMA=false for controlled acceptance.
3. Verify the target datasource/schema/owner/privileges and existing authenticated
   corrected worker/evidence schema. Existing nullable JSONB evidence columns are
   required by the candidate's mapped entities even with reader OFF. This task
   adds no SQL, table, index, entity field or migration. If already expanded, do
   not rerun bridge/expansion just to try it; diagnose any exact discrepancy.
4. Review actual-image startup/backup/rollback and existing initializer privileges
   separately. Local context tests are not a deployed-image rehearsal.

## Proposed Task05B execution packet — NOT AUTHORIZED/RUN here

Use the separately approved05B prompt and an exact HUMAN-approved execution record:
explicit disposable/test PG datasource/schema/role, writer versions, collection
names, provider/model identity, licensed/synthetic corpus and budgets. Inventory
all pending/running/retry/waiting jobs before enabling any worker: a separate
collection does not isolate the job queue. The earlier TEST/D publication was
authorized only for enqueue; do not process/activate it or change its fingerprint.

Provision isolated matched legacy/governed test collections outside startup.
Generate both document sets and shared query vectors using the same supported
profile; retain exact request/task/dimension/content hashes, service/model/version
evidence, returned-vector validity, truncation/limit outcomes, isolation sentinels,
receipt/readback and cleanup/recovery records. Unknown legacy history remains
unknown. Create new approved fixture publications in the isolated queue rather
than editing immutable existing rows. No agricultural gold labels are invented.

Worker acceptance may remain WAITING_GATE with activation OFF. Accept reader
separately after the common-identity proof and A/B consumer races. Activation and
real delivery require their own coherent-config/HUMAN acceptance. Proposed
embedding-space effectiveness/latency/semantic metrics remain NOT RUN; local
synthetic vector CRUD/filter tests do not measure semantic quality.

Rollback retains existing publication/evidence schema and histories. New bindings
are stateless; an OFF image does not claim jobs or change lifecycle state through
this module. A later enabled worker must be stopped/fenced under the existing
coordinated release plan; code rollback cannot undo admitted delivery, revoke,
activation or immutable job receipts. No zero-data-loss guarantee is asserted.
