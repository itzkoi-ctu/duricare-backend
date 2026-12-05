package ctu.project.duricare.telemetry.source;

import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.JdbcTemplateAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.config.SourceIdentityStartup;
import ctu.project.duricare.telemetry.source.config.SourceSchemaGenerationSafety;
import ctu.project.duricare.telemetry.source.entity.SourceProvider;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Real application.yml/defaults + real Boot/Hibernate customizer, no transport/service startup.
 */
@IsolatedDatabaseTest
class SourceSchemaStartupIntegrationTest extends SourceDatabaseFixture {
    @TestConfiguration(proxyBeanMethods = false)
    @EntityScan(basePackageClasses = {SourceProvider.class, iot004.fixture.SchemaProbeReading.class})
    @Import({SourceSchemaGenerationSafety.class, SourceIdentityProperties.class, SourceIdentityStartup.class,
            SourceSchemaCheck.class})
    static class JpaOnly {
    }

    @TestConfiguration(proxyBeanMethods = false)
    @EntityScan("ctu.project.duricare")
    @Import({SourceSchemaGenerationSafety.class, SourceIdentityProperties.class, SourceIdentityStartup.class,
            SourceSchemaCheck.class})
    static class FullJpaOnly {
    }

    ApplicationContextRunner startup(String... overrides) {
        return startupModel(false, overrides);
    }

    ApplicationContextRunner startupModel(boolean full, String... overrides) {
        return new ApplicationContextRunner().withInitializer(new ConfigDataApplicationContextInitializer())
                .withConfiguration(AutoConfigurations.of(DataSourceAutoConfiguration.class,
                        JdbcTemplateAutoConfiguration.class, HibernateJpaAutoConfiguration.class))
                .withUserConfiguration(full ? FullJpaOnly.class : JpaOnly.class)
                .withPropertyValues("spring.datasource.url=" + System.getenv("IOTLAB_TEST_DB_URL"),
                        "spring.datasource.username=" + System.getenv("IOTLAB_TEST_DB_USERNAME"),
                        "spring.datasource.password=" + System.getenv("IOTLAB_TEST_DB_PASSWORD"),
                        "spring.jpa.properties.hibernate.default_schema=" + schema,
                        "spring.main.web-application-type=none")
                .withPropertyValues(overrides);
    }

    String catalog() throws Exception {
        return text("select md5(string_agg(x::text,',' order by x::text)) from ("
                + "select jsonb_build_object('table',c.relname,'kind',c.relkind,'rls',c.relrowsecurity,'acl',c.relacl::text) x from pg_class c where c.relnamespace='"
                + schema + "'::regnamespace"
                + " union all select to_jsonb(c) from information_schema.columns c where table_schema='" + schema + "'"
                + " union all select jsonb_build_object('constraint',conname,'definition',pg_get_constraintdef(oid),'valid',convalidated) from pg_constraint where connamespace='"
                + schema + "'::regnamespace"
                + " union all select jsonb_build_object('function',proname,'body',md5(prosrc),'config',proconfig) from pg_proc where pronamespace='"
                + schema + "'::regnamespace"
                + " union all select jsonb_build_object('trigger',t.tgname,'type',t.tgtype,'enabled',t.tgenabled,'function',t.tgfoid) from pg_trigger t join pg_class c on c.oid=t.tgrelid where c.relnamespace='"
                + schema + "'::regnamespace and not t.tgisinternal) q");
    }

    @Test
    void beforeExpansionDisabledIdentityFailsReadOnlyValidationWithoutDdl() throws Exception {
        var before = catalog();
        var rows = originals();
        startup().run(c -> {
            assertThat(c).hasFailed();
            assertThat(c.getStartupFailure()).hasStackTraceContaining("Schema validation");
        });
        assertThat(catalog()).isEqualTo(before);
        assertThat(originals()).isEqualTo(rows);
        assertThat(number("select (to_regclass('source_provider') is null)::int")).isOne();
        assertThat(number("select count(*) from information_schema.columns where table_schema='" + schema
                + "' and table_name='sensor_reading' and column_name='source_stream_id'")).isZero();
    }

    @Test
    void afterExplicitFixtureExpansionDefaultsValidateWithoutChangingSchema() throws Exception {
        expand();
        var before = catalog();
        var rows = originals();
        startup().run(c -> {
            assertThat(c).hasNotFailed();
            assertThat(c.getEnvironment().getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
            assertThat(c.getEnvironment().getProperty("spring.sql.init.mode")).isEqualTo("never");
            assertThat(c.getBean(SourceIdentityProperties.class).metadataEnabled()).isFalse();
            assertThat(c.getBean(SourceIdentityProperties.class).scopedWriterEnabled()).isFalse();
        });
        startup("source-identity.metadata-enabled=true").run(c -> assertThat(c).hasNotFailed());
        assertThat(catalog()).isEqualTo(before);
        assertThat(originals()).isEqualTo(rows);
    }

    @Test
    void unsafeOverridesFailBeforeDdlEvenWithMetadataDisabled() throws Exception {
        var before = catalog();
        for (String property : new String[]{"spring.jpa.hibernate.ddl-auto=update",
                "spring.jpa.properties.hibernate.hbm2ddl.auto=create",
                "spring.jpa.properties.jakarta.persistence.schema-generation.database.action=create"}) {
            startup(property).run(c -> {
                assertThat(c).hasFailed();
                assertThat(c.getStartupFailure()).hasStackTraceContaining("SOURCE_AUTOMATIC_DDL_FORBIDDEN");
            });
            assertThat(catalog()).isEqualTo(before);
        }
    }

    @Test
    void scopedStartupIsStillProhibitedAfterExpansion() throws Exception {
        expand();
        var before = catalog();
        startup("source-identity.metadata-enabled=true", "source-identity.scoped-writer-enabled=true").run(c -> {
            assertThat(c).hasFailed();
            assertThat(c.getStartupFailure()).hasStackTraceContaining("REVIEWED_SQL_OWNED_HIBERNATE_IMAGE");
        });
        assertThat(catalog()).isEqualTo(before);
    }

    @Test
    void fullProductionEntityModelValidatesOnlyAfterExplicitExpansion() throws Exception {
        // Deliberate test-only schema construction, never routed through application configuration.
        var factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD")));
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setPackagesToScan("ctu.project.duricare");
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create", "hibernate.default_schema", schema,
                "hibernate.physical_naming_strategy",
                "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
        try {
            factory.afterPropertiesSet();
        } finally {
            factory.destroy();
        }
        sql("drop table source_assignment,source_stream,source_node,source_provider");
        sql("alter table sensor_reading drop column identity_version,drop column source_stream_id,drop column source_assignment_id,drop column received_at,drop column accepted_at,drop column receipt_id,drop column time_basis,drop column identity_assurance,drop column signature_key_id,drop column observed_unit,drop column identity_evidence_ref");
        sql("alter table iotlab_stream_mapping drop column provider_id,drop column source_stream_id; alter table alert drop column acquisition_evidence; alter table agent_message drop column acquisition_evidence");
        var before = catalog();
        startupModel(true).run(c -> assertThat(c).hasFailed());
        assertThat(catalog()).isEqualTo(before);
        expand();
        var expanded = catalog();
        startupModel(true, "source-identity.metadata-enabled=true").run(c -> assertThat(c).hasNotFailed());
        assertThat(catalog()).isEqualTo(expanded);
    }
}
