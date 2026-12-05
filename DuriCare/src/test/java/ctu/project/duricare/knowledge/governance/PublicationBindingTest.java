package ctu.project.duricare.knowledge.governance;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.google.genai.Client;
import io.qdrant.client.QdrantClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.google.genai.embedding.GoogleGenAiEmbeddingConnectionDetails;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.port.PublicationEmbeddingPort;
import ctu.project.duricare.knowledge.publication.port.PublicationVectorPort;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.knowledge.publication.repository.PublicationWorkerStore;
import ctu.project.duricare.knowledge.publication.service.PublicationActivationGate;
import ctu.project.duricare.knowledge.publication.service.PublicationBindingPlan;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationCodecTestAccess;
import ctu.project.duricare.knowledge.publication.service.PublicationProviderBindings;
import ctu.project.duricare.knowledge.publication.worker.PublicationWorkerService;
import ctu.project.duricare.knowledge.retrieval.config.GovernedRetrievalRuntime;
import ctu.project.duricare.knowledge.retrieval.config.KnowledgeProperties;
import ctu.project.duricare.knowledge.retrieval.port.GovernedQueryPort;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedEvidenceSchema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.Assertions.filter;
import static org.mockito.Mockito.endsWith;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.startsWith;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

class PublicationBindingTest {
    @TempDir
    Path dir;
    final QdrantClient qdrant = mock(QdrantClient.class);
    final PublicationSchema schema = mock(PublicationSchema.class);
    final GovernedEvidenceSchema evidence = mock(GovernedEvidenceSchema.class);
    Client sdk;
    GoogleGenAiEmbeddingConnectionDetails connection;

    @BeforeEach
    void setup() {
        sdk = Client.builder().apiKey("TEST-never-send").build();
        connection = spy(
                GoogleGenAiEmbeddingConnectionDetails.builder().genAiClient(sdk).apiKey("TEST-never-send").build());
    }
    @AfterEach
    void close() {
        sdk.close();
    }
    void noProviderCalls() {
        // Context failure/close invokes AutoCloseable.close; that is not an RPC.
        assertThat(mockingDetails(qdrant).getInvocations().stream()
                .filter(i -> !i.getMethod().getName().equals("close")).toList()).isEmpty();
    }

    static Map<String, Object> syntheticManifest() {
        // Operator acceptance is simulated ONLY inside this offline fixture. No
        // existing collection/provider is asserted accepted by these test values.
        return new LinkedHashMap<>(Map.ofEntries(Map.entry("format", "RAG-BIND-1"),
                Map.entry("provider", "GOOGLE_GENAI_DEVELOPER_API"), Map.entry("springAiVersion", "2.0.1"),
                Map.entry("googleGenAiVersion", "1.65.0"), Map.entry("modelId", "gemini-embedding-001"),
                Map.entry("modelRevision", "001"), Map.entry("dimension", 3072), Map.entry("distance", "COSINE"),
                Map.entry("governedCollection", "TEST-governed"), Map.entry("legacyCollection", "TEST-legacy"),
                Map.entry("documentTask", "RETRIEVAL_DOCUMENT"), Map.entry("queryTask", "RETRIEVAL_QUERY"),
                Map.entry("preprocessing", "EXACT_CONTENT_V1"), Map.entry("normalization", "NONE"),
                Map.entry("truncation", "CLIENT_NONE_REJECT_REPORTED_TRUNCATION"),
                Map.entry("providerStatus", "OPERATOR_ACCEPTED"),
                Map.entry("providerEvidenceReference", "TEST-SYNTHETIC-no-live-provider"),
                Map.entry("providerEvidenceSha256", "a".repeat(64)), Map.entry("legacyStatus", "OPERATOR_ACCEPTED"),
                Map.entry("legacyEvidenceReference", "TEST-SYNTHETIC-no-real-legacy-collection"),
                Map.entry("legacyEvidenceSha256", "b".repeat(64))));
    }
    ApplicationContextRunner context(Map<String, Object> manifest, String... flags) throws Exception {
        var path = dir.resolve(UUID.randomUUID() + ".json");
        String text = PublicationCodecTestAccess.JSON.writeValueAsString(manifest);
        Files.writeString(path, text);
        return new ApplicationContextRunner()
                .withUserConfiguration(PublicationConfig.class, PublicationProviderBindings.class,
                        GovernedRetrievalRuntime.class, PublicationWorkerService.class, PublicationActivationGate.class)
                .withBean("entityManagerFactory", Object.class, Object::new)
                .withBean(PublicationSchema.class, () -> schema).withBean(GovernedEvidenceSchema.class, () -> evidence)
                .withBean(PublicationWorkerStore.class, () -> mock(PublicationWorkerStore.class))
                .withBean(KnowledgeProperties.class, KnowledgeProperties::new)
                .withBean("TEST-connection", GoogleGenAiEmbeddingConnectionDetails.class, () -> connection)
                .withBean("TEST-qdrant", QdrantClient.class, () -> qdrant)
                .withPropertyValues("knowledge.publication.bindings.enabled=true",
                        "knowledge.publication.embedding-model-id=gemini-embedding-001",
                        "knowledge.publication.embedding-model-revision=001", "knowledge.publication.dimension=3072",
                        "knowledge.publication.collection=TEST-governed",
                        "spring.ai.vectorstore.qdrant.collection-name=TEST-legacy",
                        "spring.ai.vectorstore.qdrant.initialize-schema=false",
                        "knowledge.publication.bindings.connection-bean-name=TEST-connection",
                        "knowledge.publication.bindings.qdrant-bean-name=TEST-qdrant",
                        "knowledge.publication.bindings.manifest-location=" + path.toUri(),
                        "knowledge.publication.bindings.manifest-sha256=" + PublicationCanonical.hash(text))
                .withPropertyValues(flags);
    }
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void offAndApiOnlyNeverResolveNewProvidersOrReadManifest(boolean api) throws Exception {
        context(Map.of(), "knowledge.publication.api-enabled=" + api,
                "knowledge.publication.bindings.manifest-location=https://invalid.test/forbidden").run(c -> {
                    assertThat(c).hasNotFailed();
                    assertThat(c).doesNotHaveBean(PublicationBindingPlan.class);
                    assertThat(c.getBeansOfType(PublicationEmbeddingPort.class)).isEmpty();
                    assertThat(c.getBeansOfType(PublicationVectorPort.class)).isEmpty();
                    assertThat(c.getBeansOfType(GovernedQueryPort.class)).isEmpty();
                    verifyNoInteractions(connection, evidence);
                    noProviderCalls();
                    verify(schema, never()).requireReady();
                    verify(schema, never()).requireWorkerReady();
                });
    }
    @ParameterizedTest
    @ValueSource(strings = {"worker", "reader", "all"})
    void explicitMatrixConstructsSinglePurposeBindingsWithoutNetworkOrDdl(String mode) throws Exception {
        boolean worker = !mode.equals("reader"), reader = !mode.equals("worker");
        context(syntheticManifest(), "knowledge.publication.api-enabled=true",
                "knowledge.publication.worker-enabled=" + worker, "knowledge.governed-retrieval.enabled=" + reader,
                "knowledge.publication.activation-enabled=" + mode.equals("all")).run(c -> {
                    assertThat(c).hasNotFailed();
                    assertThat(c.getBeansOfType(PublicationEmbeddingPort.class)).hasSize(worker ? 1 : 0);
                    assertThat(c.getBeansOfType(PublicationVectorPort.class)).hasSize(worker ? 1 : 0);
                    assertThat(c.getBeansOfType(GovernedQueryPort.class)).hasSize(reader ? 1 : 0);
                    assertThat(c.getBean(PublicationActivationGate.class).permitsActivation()).isEqualTo(reader);
                    noProviderCalls();
                    verify(connection).getGenAiClient();
                    verify(connection).getApiKey();
                    verifyNoMoreInteractions(connection);
                });
    }
    @ParameterizedTest
    @ValueSource(strings = {"workerNoApi", "readerNoApi", "activateNoWorker", "activateNoReader"})
    void invalidFlagCombinationsFailClosed(String kind) throws Exception {
        boolean api = !kind.endsWith("NoApi"), worker = kind.equals("workerNoApi") || kind.equals("activateNoReader"),
                reader = kind.equals("readerNoApi") || kind.equals("activateNoWorker");
        context(syntheticManifest(), "knowledge.publication.api-enabled=" + api,
                "knowledge.publication.worker-enabled=" + worker, "knowledge.governed-retrieval.enabled=" + reader,
                "knowledge.publication.activation-enabled=" + kind.startsWith("activate")).run(c -> {
                    assertThat(c).hasFailed();
                    noProviderCalls();
                });
    }
    @Test
    void unknownProviderAndUnknownLegacyCannotBePromotedByMetadata() throws Exception {
        var m = syntheticManifest();
        m.put("providerStatus", "UNKNOWN");
        context(m, "knowledge.publication.api-enabled=true", "knowledge.publication.worker-enabled=true")
                .run(c -> assertThat(c).hasFailed());
        m = syntheticManifest();
        m.put("legacyStatus", "UNKNOWN");
        context(m, "knowledge.publication.api-enabled=true", "knowledge.governed-retrieval.enabled=true")
                .run(c -> assertThat(c).hasFailed());
        context(m, "knowledge.publication.api-enabled=true", "knowledge.publication.worker-enabled=true").run(c -> {
            assertThat(c).hasNotFailed();
            noProviderCalls();
        });
    }
    @ParameterizedTest
    @ValueSource(strings = {"modelId", "modelRevision", "dimension", "distance", "governedCollection",
            "legacyCollection", "queryTask", "documentTask", "preprocessing", "normalization", "truncation",
            "providerEvidenceSha256"})
    void mismatchedProfileOrEvidenceRefusesBindings(String field) throws Exception {
        var m = syntheticManifest();
        m.put(field, field.equals("dimension") ? 768 : "TEST-mismatch");
        context(m, "knowledge.publication.api-enabled=true", "knowledge.publication.worker-enabled=true").run(c -> {
            assertThat(c).hasFailed();
            noProviderCalls();
        });
    }
    @Test
    void missingDuplicateAndWrongProvidersAndDuplicatePortsReject() throws Exception {
        var runner = context(syntheticManifest(), "knowledge.publication.api-enabled=true",
                "knowledge.publication.worker-enabled=true");
        runner.withPropertyValues("knowledge.publication.bindings.connection-bean-name=missing")
                .run(c -> assertThat(c).hasFailed());
        runner.withBean("another", QdrantClient.class, () -> mock(QdrantClient.class))
                .run(c -> assertThat(c).hasFailed());
        runner.withBean("custom", PublicationEmbeddingPort.class, () -> mock(PublicationEmbeddingPort.class))
                .run(c -> assertThat(c).hasFailed());
        runner.withPropertyValues("knowledge.publication.bindings.manifest-sha256=" + "0".repeat(64))
                .run(c -> assertThat(c).hasFailed());
        runner.withPropertyValues("spring.ai.vectorstore.qdrant.initialize-schema=true")
                .run(c -> assertThat(c).hasFailed());
        noProviderCalls();
    }
    @Test
    void remoteDuplicateKeyOversizedAndUnknownManifestFailWithoutProviderCalls() throws Exception {
        var runner = context(syntheticManifest(), "knowledge.publication.api-enabled=true",
                "knowledge.publication.worker-enabled=true");
        runner.withPropertyValues("knowledge.publication.bindings.manifest-location=https://127.0.0.1:1/TEST-forbidden")
                .run(c -> assertThat(c).hasFailed());
        for (String text : List.of("{\"format\":\"RAG-BIND-1\",\"format\":\"RAG-BIND-1\"}", " ".repeat(65537), "{}")) {
            var file = dir.resolve(UUID.randomUUID() + ".json");
            Files.writeString(file, text);
            runner.withPropertyValues("knowledge.publication.bindings.manifest-location=" + file.toUri(),
                    "knowledge.publication.bindings.manifest-sha256=" + PublicationCanonical.hash(text))
                    .run(c -> assertThat(c).hasFailed());
        }
        noProviderCalls();
    }
}
