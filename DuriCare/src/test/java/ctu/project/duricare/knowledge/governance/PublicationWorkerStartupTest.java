package ctu.project.duricare.knowledge.governance;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Import;

import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.config.PublicationSchemaGenerationSafety;
import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.publication.port.PublicationEmbeddingPort;
import ctu.project.duricare.knowledge.publication.port.PublicationVectorPort;
import ctu.project.duricare.knowledge.publication.repository.PublicationRepository;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.knowledge.publication.repository.PublicationWorkerStore;
import ctu.project.duricare.knowledge.publication.service.PublicationActivationGate;
import ctu.project.duricare.knowledge.publication.worker.PublicationWorkerService;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@IsolatedDatabaseTest
class PublicationWorkerStartupTest {
    GovernanceMigrationTest fixture;

    @BeforeEach
    void setup(TestInfo info) throws Exception {
        fixture = new GovernanceMigrationTest();
        fixture.fixture(info);
        fixture.migrate();
        fixture.run("knowledge-gov002.sql");
        fixture.run("knowledge-publication-foundation.sql");
    }

    @AfterEach
    void cleanup() throws Exception {
        if (fixture != null) {
            fixture.cleanup();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EntityScan({"ctu.project.duricare.knowledge.governance", "ctu.project.duricare.knowledge.publication.client",
            "ctu.project.duricare.knowledge.publication.config",
            "ctu.project.duricare.knowledge.publication.controller", "ctu.project.duricare.knowledge.publication.dto",
            "ctu.project.duricare.knowledge.publication.entity", "ctu.project.duricare.knowledge.publication.exception",
            "ctu.project.duricare.knowledge.publication.port", "ctu.project.duricare.knowledge.publication.repository",
            "ctu.project.duricare.knowledge.publication.service", "ctu.project.duricare.knowledge.publication.worker",
            "ctu.project.duricare.knowledge.retrieval.config", "ctu.project.duricare.knowledge.retrieval.repository",
            "ctu.project.duricare.knowledge.retrieval.service"})
    @Import({PublicationSchemaGenerationSafety.class, PublicationConfig.class, PublicationSchema.class,
            PublicationRepository.class, PublicationWorkerStore.class, PublicationActivationGate.class,
            PublicationWorkerService.class})
    static class WorkerJpa {
    }

    ApplicationContextRunner startup(String... overrides) {
        return new ApplicationContextRunner().withInitializer(new ConfigDataApplicationContextInitializer())
                .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,
                        JdbcTemplateAutoConfiguration.class, HibernateJpaAutoConfiguration.class))
                .withUserConfiguration(WorkerJpa.class)
                .withPropertyValues("spring.datasource.url=" + System.getenv("IOTLAB_TEST_DB_URL"),
                        "spring.datasource.username=" + System.getenv("IOTLAB_TEST_DB_USERNAME"),
                        "spring.datasource.password=" + System.getenv("IOTLAB_TEST_DB_PASSWORD"),
                        "spring.jpa.properties.hibernate.default_schema=" + fixture.schema,
                        "spring.main.web-application-type=none", "knowledge.publication.embedding-model-id=TEST-model",
                        "knowledge.publication.embedding-model-revision=TEST-fixed",
                        "knowledge.publication.dimension=3", "knowledge.publication.collection=governed")
                .withPropertyValues(overrides);
    }

    @Test
    void defaultOffAfterBridgeHasNoWorkerBeanOrProviderInvocationAndNoDdl() throws Exception {
        fixture.run("knowledge-publication-worker.sql");
        String catalog = fixture.catalog(), rows = fixture.records();
        startup().run(c -> {
            assertThat(c).hasNotFailed();
            assertThat(c.getBeansOfType(PublicationWorkerService.class)).isEmpty();
            assertThat(c.getBeansOfType(PublicationEmbeddingPort.class)).isEmpty();
            assertThat(c.getBeansOfType(PublicationVectorPort.class)).isEmpty();
            assertThat(c.getEnvironment().getProperty("knowledge.publication.worker-enabled")).isEqualTo("false");
            assertThat(c.getEnvironment().getProperty("knowledge.publication.activation-enabled")).isEqualTo("false");
            assertThat(c.getEnvironment().getProperty("knowledge.governed-retrieval.enabled")).isEqualTo("false");
            assertThat(c.getEnvironment().getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
            assertThat(c.getEnvironment().getProperty("spring.sql.init.mode")).isEqualTo("never");
        });
        assertThat(fixture.catalog()).isEqualTo(catalog);
        assertThat(fixture.records()).isEqualTo(rows);
    }

    @Test
    void enabledWorkerNeedsApiAuthenticBridgeAndExplicitBindings() throws Exception {
        String catalog = fixture.catalog();
        startup("knowledge.publication.worker-enabled=true").run(c -> assertThat(c).hasFailed());
        startup("knowledge.publication.worker-enabled=true", "knowledge.publication.api-enabled=true")
                .run(c -> assertThat(c).hasFailed());
        assertThat(fixture.catalog()).isEqualTo(catalog);
        fixture.run("knowledge-publication-worker.sql");
        catalog = fixture.catalog();
        startup("knowledge.publication.worker-enabled=true", "knowledge.publication.api-enabled=true").run(c -> {
            assertThat(c).hasFailed();
            assertThat(c.getStartupFailure()).hasStackTraceContaining("BINDINGS_NOT_READY");
        });
        assertThat(fixture.catalog()).isEqualTo(catalog);
    }

    @Test
    void verifiedFixtureBindingsStartEnabledWorkerWithoutCollectionOrModelStartupCall() throws Exception {
        fixture.run("knowledge-publication-worker.sql");
        String catalog = fixture.catalog();
        var e = mock(PublicationEmbeddingPort.class);
        var v = mock(PublicationVectorPort.class);
        var fp = new PublicationDtos.Fingerprint(1, "TEST-model", "TEST-fixed", 3, "COSINE", "governed");
        when(e.fingerprint()).thenReturn(fp);
        when(v.fingerprint()).thenReturn(fp);
        startup("knowledge.publication.worker-enabled=true", "knowledge.publication.api-enabled=true")
                .withBean(PublicationEmbeddingPort.class, () -> e).withBean(PublicationVectorPort.class, () -> v)
                .run(c -> {
                    assertThat(c).hasNotFailed();
                    assertThat(c.getBeansOfType(PublicationWorkerService.class)).hasSize(1);
                    assertThat(c.getBean(PublicationActivationGate.class).permitsActivation()).isFalse();
                });
        verify(e).fingerprint();
        verify(v).fingerprint();
        verifyNoMoreInteractions(e, v);
        assertThat(fixture.catalog()).isEqualTo(catalog);
    }

    @Test
    void activationReaderAndAutomaticDdlRemainRejectedAfterWorkerBridge() throws Exception {
        fixture.run("knowledge-publication-worker.sql");
        String catalog = fixture.catalog();
        for (String override : new String[]{"knowledge.publication.activation-enabled=true",
                "knowledge.governed-retrieval.enabled=true", "spring.jpa.hibernate.ddl-auto=update",
                "spring.sql.init.mode=always",
                "spring.jpa.properties.jakarta.persistence.schema-generation.database.action=create"}) {
            startup(override).run(c -> assertThat(c).hasFailed());
            assertThat(fixture.catalog()).isEqualTo(catalog);
        }
    }
}
