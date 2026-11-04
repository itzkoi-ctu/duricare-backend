# Pinned SDK/identity inventory

Source inventory: Spring Boot4.1.0, Spring AI2.0.1, Google GenAI Java1.65.0,
Qdrant Java1.18.0, Java17. No dependency was added/upgraded. Cached jar manifests,
SHA-256 and javap results are retained in the task evidence folder.

The existing GoogleGenAiTextEmbeddingModel and legacy VectorStore/native query
path remain unchanged. Its stored options contain task/title/autoTruncate, while
the2.0.1 request builder supplies only output dimensionality to EmbedContentConfig.
That behavior is confirmed by cached bytecode and the
[official2.0.1 source](https://github.com/spring-projects/spring-ai/blob/v2.0.1/models/spring-ai-google-genai-embedding/src/main/java/org/springframework/ai/google/genai/text/GoogleGenAiTextEmbeddingModel.java).
Response metadata copies the requested model string; it is not independent
provider revision attestation. PublicationBindingPlan therefore requires an
operator-pinned external acceptance record and leaves the distributed draft
UNKNOWN. It never calls the network to manufacture acceptance.

The existing publication embedding adapter gained a bounded SDK constructor,
using the same named embedding connection credential with explicit document/query
task and dimension. The
[Google Java SDK1.65.0 source](https://github.com/googleapis/java-genai/blob/v1.65.0/src/main/java/com/google/genai/Models.java)
and cached signatures define the supported request API. Local real-SDK HTTP tests
capture model path, task, dimension and exact Unicode content, and reject
partial/nonfinite/shape/truncation responses. No text normalization/title/private
metadata is injected. SDK attempts1 alone did not prevent OkHttp retry of HTTP408;
the owned transport also disables connection retry and redirects. Legacy SDK
clients/options are not mutated or closed by this module.

[Google embedding documentation](https://ai.google.dev/gemini-api/docs/embeddings)
describes task-specific retrieval and distinguishes smaller-dimensional
normalization for gemini-embedding-001. The supported binding intentionally stays
at3072 with no application normalization; the provider behavior/long-input outcome
still needs authorized real acceptance. No migration to another model or implicit
re-embedding is performed. The current Spring AI reference landing page was2.0.2
when inspected; it is not substituted for pinned2.0.1 behavior.

| Identity element | Known evidence | Remaining unknown/gate |
| --- | --- | --- |
| Runtime Java libraries | POM, cached jar manifests/hashes, compilation | Actual deployed image/JAR/source |
| Outbound request identity/options | Local real SDK request capture, exact content/task/dimension/path | Real service request/served revision acceptance |
| Transport failure behavior | Local408/429/503/redirect tests; worker deadlines/fences/retry regressions | Actual provider outage/rate-limit acceptance |
| Qdrant adapter protocol | Local server1.17.1 with client1.18; dense schema, namespace IDs/payload/query/filter/sentinel checks | Real collection/config/credentials/privileges |
| Legacy embedding space | Historical wire task is absent despite YAML task declaration | Corpus provenance/common identity unproven; reader stays OFF |
| Controlled TEST/D queued publication | Historical enqueue report only | Not authorized for worker processing/activation |

External evidence references/digests in the acceptance record are operator
attestations. Byte integrity does not independently prove licensing, provider
execution, immutable service identity or corpus provenance. The application
cannot turn UNKNOWN into OPERATOR_ACCEPTED; HUMAN reviews the underlying evidence
in a separately authorized05B execution packet. No fake production fingerprint,
semantic quality metric or scientific validation is supplied by mock tests.
