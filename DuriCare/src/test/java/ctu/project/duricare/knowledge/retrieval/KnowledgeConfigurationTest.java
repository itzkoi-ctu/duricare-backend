package ctu.project.duricare.knowledge.retrieval;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.ai.model.google.genai.autoconfigure.embedding.GoogleGenAiTextEmbeddingProperties;
import org.springframework.ai.vectorstore.qdrant.autoconfigure.QdrantVectorStoreProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import ctu.project.duricare.knowledge.retrieval.service.KnowledgeIngestService;
import ctu.project.duricare.knowledge.retrieval.worker.KnowledgeIngestRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class KnowledgeConfigurationTest {
    private final KnowledgeIngestService service = mock(KnowledgeIngestService.class);
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withBean(KnowledgeIngestService.class, () -> service).withUserConfiguration(KnowledgeIngestRunner.class);

    @Test
    void runnerIsAbsentUnlessExplicitlyEnabled() {
        contextRunner.run(context -> assertThat(context).doesNotHaveBean(KnowledgeIngestRunner.class));
        contextRunner.withPropertyValues("knowledge.ingest-on-startup=false")
                .run(context -> assertThat(context).doesNotHaveBean(KnowledgeIngestRunner.class));
        contextRunner.withPropertyValues("knowledge.ingest-on-startup=true").run(context -> {
            assertThat(context).hasSingleBean(KnowledgeIngestRunner.class);
            context.getBean(KnowledgeIngestRunner.class).run();
            verify(service).ingest();
        });
    }

    @Test
    void yamlPlacesQdrantAndEmbeddingUnderSpringAi() throws Exception {
        var environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().addFirst(new MapPropertySource("test-secrets",
                Map.of("GEMINI_API_KEY", "test-gemini-key", "QDRANT_API_KEY", "test-qdrant-key")));
        new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml"))
                .forEach(source -> environment.getPropertySources().addLast(source));

        assertThat(environment.getProperty("spring.ai.google.genai.embedding.api-key")).isEqualTo("test-gemini-key");
        assertThat(environment.getProperty("spring.ai.google.genai.embedding.text.model"))
                .isEqualTo("gemini-embedding-001");
        assertThat(environment.getProperty("spring.ai.google.genai.embedding.text.dimensions")).isEqualTo("3072");
        assertThat(environment.getProperty("spring.ai.vectorstore.qdrant.host")).isEqualTo("localhost");
        assertThat(environment.getProperty("spring.ai.vectorstore.qdrant.port")).isEqualTo("6334");
        assertThat(environment.getProperty("spring.ai.vectorstore.qdrant.api-key")).isEqualTo("test-qdrant-key");
        assertThat(environment.getProperty("spring.ai.vectorstore.qdrant.use-tls")).isEqualTo("false");
        assertThat(environment.getProperty("spring.ai.vectorstore.qdrant.initialize-schema")).isEqualTo("true");
        assertThat(environment.getProperty("knowledge.ingest-on-startup")).isEqualTo("false");

        var binder = Binder.get(environment);
        var qdrant = binder.bind(QdrantVectorStoreProperties.CONFIG_PREFIX, QdrantVectorStoreProperties.class).get();
        assertThat(qdrant.getHost()).isEqualTo("localhost");
        assertThat(qdrant.getPort()).isEqualTo(6334);
        assertThat(qdrant.getApiKey()).isEqualTo("test-qdrant-key");
        assertThat(qdrant.getCollectionName()).isEqualTo("duricare_knowledge");
        assertThat(qdrant.isUseTls()).isFalse();
        var embedding = binder
                .bind(GoogleGenAiTextEmbeddingProperties.CONFIG_PREFIX, GoogleGenAiTextEmbeddingProperties.class).get();
        assertThat(embedding.toOptions().getModel()).isEqualTo("gemini-embedding-001");
        assertThat(embedding.toOptions().getDimensions()).isEqualTo(3072);
        assertThat(embedding.toOptions().getTaskType().name()).isEqualTo("RETRIEVAL_DOCUMENT");
    }
}
