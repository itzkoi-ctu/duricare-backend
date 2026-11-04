package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.testing.*;
import ctu.project.DuriCare.device.source.SourceSchemaGenerationSafety;
import org.junit.jupiter.api.*;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.*;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.*;

import java.util.*;

import static org.assertj.core.api.Assertions.*;

@IsolatedDatabaseTest
class GovernanceStartupIntegrationTest {
    String schema;
    java.sql.Connection db;

    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    @EntityScan(basePackages = "ctu.project.DuriCare")
    @Import({SourceSchemaGenerationSafety.class, ctu.project.DuriCare.device.source.SourceIdentityProperties.class})
    static class Model {
    }

    @BeforeEach
    void setup() throws Exception {
        schema = "test_gov002_c_" + UUID.randomUUID().toString().replace("-", "");
        GovernanceHttpFixture.createModel(schema);
        db = TestDatabaseGuard.connection();
        try (var s = db.createStatement()) {
            s.execute("DROP TABLE " + schema + ".knowledge_review_decision," + schema + ".knowledge_review_assignment");
            s.execute("DROP FUNCTION " + schema + ".kg2_assignment_guard()," + schema + ".kg2_decision_guard()," + schema + ".kg2_workflow_link()," + schema + ".kg2_schema_problem()");
        }
    }

    @AfterEach
    void cleanup() throws Exception {
        try (var s = db.createStatement()) {
            s.execute("ROLLBACK");
            s.execute("DROP SCHEMA " + schema + " CASCADE");
        } finally {
            db.close();
        }
    }

    String catalog() throws Exception {
        try (var s = db.createStatement(); var rs = s.executeQuery("SELECT md5(string_agg(c.relname||':'||a.attname||':'||a.atttypid||':'||a.attnotnull,',' ORDER BY c.relname,a.attnum)) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace JOIN pg_attribute a ON a.attrelid=c.oid WHERE n.nspname='" + schema + "' AND a.attnum>0 AND NOT a.attisdropped")) {
            rs.next();
            return rs.getString(1);
        }
    }

    ApplicationContextRunner startup(String... extra) {
        return new ApplicationContextRunner().withInitializer(new ConfigDataApplicationContextInitializer())
                .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class, DataSourceTransactionManagerAutoConfiguration.class, HibernateJpaAutoConfiguration.class))
                .withUserConfiguration(Model.class).withPropertyValues("spring.datasource.url=" + System.getenv("IOTLAB_TEST_DB_URL"), "spring.datasource.username=" + System.getenv("IOTLAB_TEST_DB_USERNAME"), "spring.datasource.password=" + System.getenv("IOTLAB_TEST_DB_PASSWORD"), "spring.jpa.properties.hibernate.default_schema=" + schema).withPropertyValues(extra);
    }

    @Test
    void beforeExpansionDefaultValidateFailsWithoutSilentDdl() throws Exception {
        var before = catalog();
        startup().run(c -> {
            assertThat(c).hasFailed();
            assertThat(c.getStartupFailure()).hasStackTraceContaining("missing table");
        });
        assertThat(catalog()).isEqualTo(before);
    }

    @Test
    void afterExplicitExpansionFullEntityModelValidatesWithoutDdl() throws Exception {
        try (var s = db.createStatement()) {
            s.execute(new String(getClass().getResourceAsStream("/db/knowledge-gov002.sql").readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).replace("__SCHEMA__", schema));
        }
        var before = catalog();
        startup().run(c -> {
            assertThat(c).hasNotFailed();
            assertThat(c.getEnvironment().getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
            assertThat(c.getEnvironment().getProperty("spring.sql.init.mode")).isEqualTo("never");
            assertThat(c.getBean(ctu.project.DuriCare.device.source.SourceIdentityProperties.class).metadataEnabled()).isFalse();
            assertThat(c.getBean(ctu.project.DuriCare.device.source.SourceIdentityProperties.class).scopedWriterEnabled()).isFalse();
        });
        assertThat(catalog()).isEqualTo(before);
    }

    @Test
    void unsafeDdlOverrideStillRejectedBeforeSchemaChanges() throws Exception {
        var before = catalog();
        startup("spring.jpa.hibernate.ddl-auto=update").run(c -> {
            assertThat(c).hasFailed();
            assertThat(c.getStartupFailure()).hasStackTraceContaining("SOURCE_AUTOMATIC_DDL_FORBIDDEN");
        });
        assertThat(catalog()).isEqualTo(before);
    }
}
