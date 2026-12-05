package ctu.project.duricare.knowledge.governance;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.knowledge.catalog.repository.OriginSchema;
import ctu.project.duricare.knowledge.catalog.repository.PublicationCatalogContext;
import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.governance.repository.GovernanceSchemaCheck;
import ctu.project.duricare.knowledge.governance.repository.GovernanceWorkflowSchema;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Public schema runs only in the dedicated marker-guarded local database, never the shared test DB. */
@IsolatedDatabaseTest
class OriginPublicSchemaIntegrationTest {
    static HikariDataSource pool;
    static JdbcTemplate jdbc;

    static String resource(String file) throws Exception {
        return new String(
                Objects.requireNonNull(OriginPublicSchemaIntegrationTest.class.getResourceAsStream("/db/" + file))
                        .readAllBytes(),
                StandardCharsets.UTF_8).replace("\r\n", "\n").replace("__SCHEMA__", "public");
    }

    @BeforeAll
    static void createDedicatedPublicFixture() throws Exception {
        TestDatabaseGuard.validateConfigured();
        String url = Objects.requireNonNull(System.getenv("ORIGIN_PUBLIC_TEST_DB_URL"),
                "Dedicated public fixture URL required");
        URI uri = URI.create(url.substring(5));
        assertThat(uri.getHost()).isEqualTo("127.0.0.1");
        assertThat(uri.getPath()).isEqualTo("/duricare_origin_public_test");
        assertThat(uri.getQuery()).isNull();
        TestDatabaseGuard.rejectDevUrl(url, System.getenv("IOTLAB_TEST_DB_URL"));
        TestDatabaseGuard.rejectDevUrl(url, System.getenv("DB_URL"));
        var ds = new DriverManagerDataSource(url, System.getenv("IOTLAB_TEST_DB_USERNAME"),
                System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        jdbc = new JdbcTemplate(ds);
        assertThat(jdbc.queryForObject("SELECT current_database()", String.class))
                .isEqualTo("duricare_origin_public_test");
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM public.fixture_task_guard WHERE task='rag-origin-public-001'", Integer.class))
                .isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT rolsuper OR rolbypassrls FROM pg_roles WHERE rolname=current_user",
                Boolean.class)).isFalse();
        // The exact database/loopback/task marker are checked before this owned schema reset.
        jdbc.execute("DROP SCHEMA public CASCADE");
        jdbc.execute("CREATE SCHEMA public");
        jdbc.execute("GRANT USAGE ON SCHEMA public TO anon,authenticated,service_role");
        jdbc.execute("CREATE TABLE public.fixture_task_guard(task text PRIMARY KEY)");
        jdbc.update("INSERT INTO public.fixture_task_guard VALUES('rag-origin-public-001')");
        var factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(ds);
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setPackagesToScan("ctu.project.duricare");
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create", "hibernate.default_schema", "public",
                "hibernate.physical_naming_strategy",
                "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
        try {
            factory.afterPropertiesSet();
        } finally {
            factory.destroy();
        }
        jdbc.execute("DROP TABLE public.knowledge_review_decision,public.knowledge_review_assignment");
        jdbc.execute(
                "DROP TABLE public.knowledge_publication_event,public.knowledge_publication_run,public.knowledge_publication_job,public.knowledge_publication,public.knowledge_publication_head CASCADE");
        for (String name : List.of("expert-phase1a.sql", "knowledge-phase1b1.sql", "knowledge-gov002.sql",
                "knowledge-gov002.sql", "owner-expand.sql", "knowledge-publication-foundation.sql")) {
            jdbc.execute(resource(name));
        }
        new GovernanceSchemaCheck(jdbc, "public").requireReady();
        new GovernanceWorkflowSchema(jdbc, "public").requireReady();
        // Reproduce Supabase defaults on new origin objects, leaving old base objects unchanged.
        jdbc.execute("ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT ALL ON TABLES TO service_role");
        jdbc.execute(
                "ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT EXECUTE ON FUNCTIONS TO anon,authenticated,service_role");
        jdbc.execute("CREATE TABLE public.origin_privacy_control(id int PRIMARY KEY)");
        jdbc.execute(resource("knowledge-origin-expand.sql"));
        jdbc.execute(resource("knowledge-origin-verifiers.sql"));
        var config = new HikariConfig();
        config.setJdbcUrl(url);
        config.setUsername(System.getenv("IOTLAB_TEST_DB_USERNAME"));
        config.setPassword(System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        config.setMaximumPoolSize(1);
        config.setMinimumIdle(0);
        config.setConnectionInitSql("SET search_path TO public");
        pool = new HikariDataSource(config);
        jdbc = new JdbcTemplate(pool);
    }

    @AfterAll
    static void close() {
        if (pool != null) {
            pool.close();
        }
    }

    static void ready() {
        OriginSchema.require(jdbc, "public");
    }
    static String path() {
        return jdbc.queryForObject("SHOW search_path", String.class);
    }

    @Test
    void catalogReadinessAcceptsPublicAndPreservesPublicationNames() throws Exception {
        String query = resource("knowledge-origin-catalog-readonly.sql");
        String actual = PublicationCatalogContext.read(jdbc, scoped -> scoped.queryForObject(query, String.class));
        assertThat(actual).contains("knowledge_publication_origin_pkey", "knowledge_origin_legacy_publication");
        assertThat(actual).doesNotContain("knowledge_@@ORIGIN_SCHEMA@@ation", "@@ORIGIN_SCHEMA@@ation_id");
        ready();
        new GovernanceSchemaCheck(jdbc, "public").requireReady();
        new GovernanceWorkflowSchema(jdbc, "public").requireReady();
    }

    @Test
    void defaultPrivilegesRemovedOnlyForOriginObjects() {
        Integer tableGrants = jdbc.queryForObject(
                "SELECT count(*) FROM pg_class c CROSS JOIN LATERAL aclexplode(coalesce(c.relacl,acldefault('r',c.relowner))) a WHERE c.relnamespace='public'::regnamespace AND c.relname IN ('knowledge_revision_origin','knowledge_decision_origin','knowledge_publication_origin','knowledge_origin_legacy_publication') AND a.grantee<>c.relowner",
                Integer.class);
        Integer functionGrants = jdbc.queryForObject(
                "SELECT count(*) FROM pg_proc p CROSS JOIN LATERAL aclexplode(coalesce(p.proacl,acldefault('f',p.proowner))) a WHERE p.pronamespace='public'::regnamespace AND p.proname IN ('korg_public_hash','korg_guard','korg_required','korg_schema_problem','korg2_schema_problem') AND a.grantee<>p.proowner",
                Integer.class);
        assertThat(tableGrants).isZero();
        assertThat(functionGrants).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT has_table_privilege('service_role','public.origin_privacy_control','SELECT')", Boolean.class))
                .isTrue();
        jdbc.execute("CREATE TABLE public.origin_privacy_control_after(id int PRIMARY KEY)");
        assertThat(jdbc.queryForObject(
                "SELECT has_table_privilege('service_role','public.origin_privacy_control_after','SELECT')",
                Boolean.class)).isTrue();
    }

    @Test
    void callerTransactionAndVisiblePathSurviveReadiness() {
        String before = path();
        int pid = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
        new TransactionTemplate(new DataSourceTransactionManager(pool)).executeWithoutResult(status -> {
            jdbc.update("INSERT INTO public.origin_privacy_control VALUES(1)");
            ready();
            assertThat(path()).isEqualTo(before);
            jdbc.update("INSERT INTO public.origin_privacy_control VALUES(2)");
        });
        assertThat(jdbc.queryForObject("SELECT count(*) FROM public.origin_privacy_control", Integer.class))
                .isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class)).isEqualTo(pid);
        assertThat(path()).isEqualTo(before);
    }

    @Test
    void disabledGuardStillFailsClosed() {
        ready();
        jdbc.execute("ALTER TABLE public.knowledge_revision_origin DISABLE TRIGGER korg_revision_guard");
        try {
            assertThatThrownBy(OriginPublicSchemaIntegrationTest::ready).isInstanceOf(GovernanceException.class);
        } finally {
            jdbc.execute("ALTER TABLE public.knowledge_revision_origin ENABLE TRIGGER korg_revision_guard");
        }
        ready();
    }

    @Test
    void newAclDriftStillFailsClosed() {
        ready();
        jdbc.execute("GRANT SELECT ON public.knowledge_revision_origin TO authenticated");
        try {
            assertThatThrownBy(OriginPublicSchemaIntegrationTest::ready).isInstanceOf(GovernanceException.class);
        } finally {
            jdbc.execute("REVOKE SELECT ON public.knowledge_revision_origin FROM authenticated");
        }
        ready();
    }

    @Test
    void bodyDriftStillFailsClosed() {
        ready();
        String definition = jdbc.queryForObject(
                "SELECT pg_get_functiondef('public.korg_public_hash(jsonb)'::regprocedure)", String.class);
        jdbc.execute(
                "CREATE OR REPLACE FUNCTION public.korg_public_hash(v jsonb) RETURNS text LANGUAGE sql IMMUTABLE SET search_path=pg_catalog AS $$ SELECT 'altered'::text $$");
        try {
            assertThatThrownBy(OriginPublicSchemaIntegrationTest::ready).isInstanceOf(GovernanceException.class);
        } finally {
            jdbc.execute(definition);
        }
        ready();
    }

    @Test
    void literalNormalizationTokenCannotMasqueradeAsCorrectFunctionBody() {
        ready();
        String definition = jdbc.queryForObject(
                "SELECT pg_get_functiondef('public.korg_schema_problem(text)'::regprocedure)", String.class);
        assertThat(definition).contains("'public'");
        jdbc.execute(definition.replace("'public'", "'@@ORIGIN_SCHEMA@@'"));
        try {
            assertThatThrownBy(OriginPublicSchemaIntegrationTest::ready).isInstanceOf(GovernanceException.class);
        } finally {
            jdbc.execute(definition);
        }
        ready();
    }
}
