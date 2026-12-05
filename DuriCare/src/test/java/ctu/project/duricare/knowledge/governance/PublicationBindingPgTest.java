package ctu.project.duricare.knowledge.governance;

import java.nio.file.Files;
import java.nio.file.Path;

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

import ctu.project.duricare.knowledge.publication.service.PublicationBindingPlan;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationCodecTestAccess;
import ctu.project.duricare.knowledge.publication.service.PublicationProviderBindings;
import ctu.project.duricare.knowledge.retrieval.config.GovernedRetrievalRuntime;
import ctu.project.duricare.knowledge.retrieval.config.KnowledgeProperties;
import ctu.project.duricare.knowledge.retrieval.port.GovernedQueryPort;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedEvidenceSchema;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.filter;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;

/** Actual PostgreSQL schema/privacy prerequisites with explicit SDK wiring. No
 * SDK provider is invoked and no worker lifecycle is started by the context runner. */
class PublicationBindingPgTest extends PublicationWorkerStartupTest {
    @TempDir
    Path manifests;
    Client sdk;
    QdrantClient qdrant;
    @BeforeEach
    void providers() {
        sdk = Client.builder().apiKey("TEST-never-send").build();
        qdrant = mock(QdrantClient.class);
    }
    @AfterEach
    void closeProvider() {
        if (sdk != null) {
            sdk.close();
        }
    }
    ApplicationContextRunner bound(String... values) throws Exception {
        var text = PublicationCodecTestAccess.JSON.writeValueAsString(PublicationBindingTest.syntheticManifest());
        var file = manifests.resolve("TEST-synthetic-acceptance.json");
        Files.writeString(file, text);
        var connection = GoogleGenAiEmbeddingConnectionDetails.builder().apiKey("TEST-never-send").genAiClient(sdk)
                .build();
        return startup()
                .withUserConfiguration(PublicationProviderBindings.class, GovernedRetrievalRuntime.class,
                        GovernedEvidenceSchema.class)
                .withBean(KnowledgeProperties.class, KnowledgeProperties::new)
                .withBean("TEST-connection", GoogleGenAiEmbeddingConnectionDetails.class, () -> connection)
                .withBean("TEST-qdrant", QdrantClient.class, () -> qdrant)
                .withPropertyValues("knowledge.publication.api-enabled=true",
                        "knowledge.publication.bindings.enabled=true",
                        "knowledge.publication.embedding-model-id=gemini-embedding-001",
                        "knowledge.publication.embedding-model-revision=001", "knowledge.publication.dimension=3072",
                        "knowledge.publication.collection=TEST-governed",
                        "spring.ai.vectorstore.qdrant.collection-name=TEST-legacy",
                        "spring.ai.vectorstore.qdrant.initialize-schema=false",
                        "knowledge.publication.bindings.connection-bean-name=TEST-connection",
                        "knowledge.publication.bindings.qdrant-bean-name=TEST-qdrant",
                        "knowledge.publication.bindings.manifest-location=" + file.toUri(),
                        "knowledge.publication.bindings.manifest-sha256=" + PublicationCanonical.hash(text))
                .withPropertyValues(values);
    }
    @ParameterizedTest
    @ValueSource(strings = {"worker", "reader", "activation"})
    void authenticExpandedSchemaAcceptsConstructionWithoutDdlOrProviderCalls(String mode) throws Exception {
        fixture.run("knowledge-publication-worker.sql");
        fixture.sql("CREATE TABLE " + fixture.schema + ".agent_message(id bigint primary key); CREATE TABLE "
                + fixture.schema + ".alert(id bigint primary key)");
        fixture.run("governed-evidence-expand.sql");
        String before = fixture.catalog(), rows = fixture.records();
        boolean reader = !mode.equals("worker"), worker = !mode.equals("reader");
        bound("knowledge.publication.worker-enabled=" + worker, "knowledge.governed-retrieval.enabled=" + reader,
                "knowledge.publication.activation-enabled=" + mode.equals("activation")).run(c -> {
                    assertThat(c).hasNotFailed();
                    assertThat(c.getBeansOfType(PublicationBindingPlan.class)).hasSize(1);
                    assertThat(c.getBeansOfType(GovernedQueryPort.class)).hasSize(reader ? 1 : 0);
                    assertThat(c.getEnvironment().getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
                    assertThat(c.getEnvironment().getProperty("spring.sql.init.mode")).isEqualTo("never");
                    assertThat(mockingDetails(qdrant).getInvocations().stream()
                            .filter(i -> !i.getMethod().getName().equals("close")).toList()).isEmpty();
                });
        assertThat(fixture.catalog()).isEqualTo(before);
        assertThat(fixture.records()).isEqualTo(rows);
    }
    @Test
    void absentBridgeEvidenceOrPrivacyNeverRepairedByBindingStartup() throws Exception {
        String before = fixture.catalog();
        bound("knowledge.publication.worker-enabled=true").run(c -> assertThat(c).hasFailed());
        assertThat(fixture.catalog()).isEqualTo(before);
        fixture.run("knowledge-publication-worker.sql");
        fixture.sql("CREATE TABLE " + fixture.schema + ".agent_message(id bigint); CREATE TABLE " + fixture.schema
                + ".alert(id bigint)");
        before = fixture.catalog();
        bound("knowledge.governed-retrieval.enabled=true").run(c -> assertThat(c).hasFailed());
        assertThat(fixture.catalog()).isEqualTo(before);
        fixture.run("governed-evidence-expand.sql");
        fixture.sql("GRANT SELECT ON " + fixture.schema + ".alert TO anon");
        before = fixture.catalog();
        bound("knowledge.governed-retrieval.enabled=true").run(c -> assertThat(c).hasFailed());
        assertThat(fixture.catalog()).isEqualTo(before);
    }
}
