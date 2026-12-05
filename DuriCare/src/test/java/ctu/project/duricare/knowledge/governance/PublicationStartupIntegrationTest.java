package ctu.project.duricare.knowledge.governance;

import java.util.Map;

import jakarta.persistence.metamodel.EntityType;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

import ctu.project.duricare.knowledge.governance.entity.KnowledgeSource;
import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.config.PublicationSchemaGenerationSafety;
import ctu.project.duricare.knowledge.publication.exception.PublicationException;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@IsolatedDatabaseTest
class PublicationStartupIntegrationTest {
    GovernanceMigrationTest fixture;

    @BeforeEach
    void setup(TestInfo info) throws Exception {
        fixture = new GovernanceMigrationTest();
        fixture.fixture(info);
        fixture.migrate();
        fixture.run("knowledge-gov002.sql");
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
    @Import({PublicationSchemaGenerationSafety.class, PublicationConfig.class, PublicationSchema.class})
    static class JpaOnly {
    }

    ApplicationContextRunner startup(String... overrides) {
        return new ApplicationContextRunner().withInitializer(new ConfigDataApplicationContextInitializer())
                .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,
                        JdbcTemplateAutoConfiguration.class, HibernateJpaAutoConfiguration.class))
                .withUserConfiguration(JpaOnly.class)
                .withPropertyValues("spring.datasource.url=" + System.getenv("IOTLAB_TEST_DB_URL"),
                        "spring.datasource.username=" + System.getenv("IOTLAB_TEST_DB_USERNAME"),
                        "spring.datasource.password=" + System.getenv("IOTLAB_TEST_DB_PASSWORD"),
                        "spring.jpa.properties.hibernate.default_schema=" + fixture.schema,
                        "spring.main.web-application-type=none")
                .withPropertyValues(overrides);
    }

    @Test
    void beforeExpansionAllFlagsOffFailValidateWithoutSchemaOrRowChanges() throws Exception {
        String catalog = fixture.catalog(), rows = fixture.records();
        startup().run(c -> {
            assertThat(c).hasFailed();
            assertThat(c.getStartupFailure()).hasStackTraceContaining("Schema validation");
        });
        assertThat(fixture.catalog()).isEqualTo(catalog);
        assertThat(fixture.records()).isEqualTo(rows);
    }

    @Test
    void afterExpansionDefaultAndEnabledApiValidateWithoutDdlOrProviderBeans() throws Exception {
        fixture.run("knowledge-publication-foundation.sql");
        String catalog = fixture.catalog(), rows = fixture.records();
        startup().run(c -> {
            assertThat(c).hasNotFailed();
            assertThat(c.getEnvironment().getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
            assertThat(c.getEnvironment().getProperty("spring.sql.init.mode")).isEqualTo("never");
            assertThat(c.getEnvironment().getProperty("knowledge.publication.api-enabled")).isEqualTo("false");
            assertThat(c.getBeansOfType(EmbeddingModel.class)).isEmpty();
            assertThatThrownBy(c.getBean(PublicationConfig.class)::requireApi).isInstanceOfSatisfying(
                    PublicationException.class, e -> assertThat(e.code()).isEqualTo("publication_disabled"));
        });
        startup("knowledge.publication.api-enabled=true", "knowledge.publication.embedding-model-id=TEST-model",
                "knowledge.publication.embedding-model-revision=TEST-fixed", "knowledge.publication.dimension=3")
                .run(c -> assertThat(c).hasNotFailed());
        assertThat(fixture.catalog()).isEqualTo(catalog);
        assertThat(fixture.records()).isEqualTo(rows);
    }

    @Test
    void unsafeDdlInitAndFutureFlagsFailWithCatalogUnchanged() throws Exception {
        fixture.run("knowledge-publication-foundation.sql");
        String catalog = fixture.catalog();
        for (String override : new String[]{"spring.jpa.hibernate.ddl-auto=update",
                "spring.jpa.properties.jakarta.persistence.schema-generation.database.action=create",
                "spring.sql.init.mode=always", "knowledge.publication.worker-enabled=true",
                "knowledge.publication.activation-enabled=true", "knowledge.governed-retrieval.enabled=true"}) {
            startup(override).run(c -> assertThat(c).hasFailed());
            assertThat(fixture.catalog()).isEqualTo(catalog);
        }
    }

    @Test
    void unchangedLegacyGovernanceJpaMappingsValidateOnExpandedSchema() throws Exception {
        var source = fixture.seed();
        fixture.run("knowledge-publication-foundation.sql");
        String catalog = fixture.catalog(), rows = fixture.records();
        var factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD")));
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setPackagesToScan("ctu.project.duricare.knowledge.governance",
                "ctu.project.duricare.knowledge.governance.entity", "ctu.project.duricare.knowledge.publication.client",
                "ctu.project.duricare.knowledge.publication.config",
                "ctu.project.duricare.knowledge.publication.controller",
                "ctu.project.duricare.knowledge.publication.dto", "ctu.project.duricare.knowledge.publication.entity",
                "ctu.project.duricare.knowledge.publication.exception",
                "ctu.project.duricare.knowledge.publication.port",
                "ctu.project.duricare.knowledge.publication.repository",
                "ctu.project.duricare.knowledge.publication.service",
                "ctu.project.duricare.knowledge.publication.worker", "ctu.project.duricare.knowledge.retrieval.config",
                "ctu.project.duricare.knowledge.retrieval.repository",
                "ctu.project.duricare.knowledge.retrieval.service");
        factory.setManagedClassNameFilter(
                name -> !name.substring(name.lastIndexOf('.') + 1).startsWith("KnowledgePublication"));
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate", "hibernate.default_schema",
                fixture.schema, "hibernate.physical_naming_strategy",
                "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
        try {
            factory.afterPropertiesSet();
            var emf = factory.getObject();
            var names = emf.getMetamodel().getEntities().stream().map(EntityType::getName).toList();
            assertThat(names).contains("KnowledgeSource", "KnowledgeSourceRevision", "KnowledgeReviewAssignment",
                    "KnowledgeReviewDecision").noneMatch(name -> name.startsWith("KnowledgePublication"));
            try (var em = emf.createEntityManager()) {
                assertThat(em.find(KnowledgeSource.class, source).getId()).isEqualTo(source);
            }
        } finally {
            factory.destroy();
        }
        assertThat(fixture.catalog()).isEqualTo(catalog);
        assertThat(fixture.records()).isEqualTo(rows);
        // This proves the unchanged legacy Governance mapping boundary, not a deployed image/restore rehearsal.
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void enabledApiStartsWhenTargetSchemaIsVisibleWithoutChangingPoolContext(boolean worker) throws Exception {
        fixture.run("knowledge-publication-foundation.sql");
        if (worker) {
            fixture.run("knowledge-publication-worker.sql");
        }
        String catalog = fixture.catalog(), rows = fixture.records();
        startup("knowledge.publication.api-enabled=true", "knowledge.publication.embedding-model-id=TEST-model",
                "knowledge.publication.embedding-model-revision=TEST-fixed", "knowledge.publication.dimension=3",
                "spring.datasource.hikari.maximum-pool-size=1", "spring.datasource.hikari.minimum-idle=0",
                "spring.datasource.hikari.connection-init-sql=SET search_path TO " + fixture.schema + ",public")
                .run(c -> {
                    assertThat(c).hasNotFailed();
                    var jdbc = c.getBean(JdbcTemplate.class);
                    String path = jdbc.queryForObject("SELECT current_setting('search_path')", String.class);
                    assertThat(path).contains(fixture.schema);
                    if (worker) {
                        c.getBean(PublicationSchema.class).requireWorkerReady();
                    } else {
                        c.getBean(PublicationSchema.class).requireReady();
                    }
                    assertThat(jdbc.queryForObject("SELECT current_setting('search_path')", String.class))
                            .isEqualTo(path);
                    assertThat(c.getBeansOfType(EmbeddingModel.class)).isEmpty();
                });
        assertThat(fixture.catalog()).isEqualTo(catalog);
        assertThat(fixture.records()).isEqualTo(rows);
    }
}
