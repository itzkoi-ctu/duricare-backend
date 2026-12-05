package ctu.project.duricare.knowledge.governance;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import ctu.project.duricare.knowledge.catalog.repository.OriginSchema;
import ctu.project.duricare.knowledge.catalog.repository.PublicationCatalogReadiness;
import ctu.project.duricare.knowledge.governance.dto.OriginDeclaration;
import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.governance.repository.GovernanceSchemaCheck;
import ctu.project.duricare.knowledge.governance.repository.GovernanceWorkflowSchema;
import ctu.project.duricare.knowledge.governance.service.OriginService;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationCodecTestAccess;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@IsolatedDatabaseTest
class OriginMigrationTest {
    static final String SCHEMA = "test_gov002_a_" + UUID.randomUUID().toString().replace("-", "");
    static JdbcTemplate jdbc;
    static Map<String, String> before;
    static String catalog;

    static String sql(String name) throws Exception {
        return new String(
                Objects.requireNonNull(OriginMigrationTest.class.getResourceAsStream("/db/" + name)).readAllBytes(),
                StandardCharsets.UTF_8).replace("__SCHEMA__", SCHEMA);
    }
    static Map<String, String> legacyBodies() {
        var result = new TreeMap<String, String>();
        jdbc.query(
                "SELECT proname,md5(prosrc) FROM pg_proc WHERE pronamespace=?::regnamespace AND proname NOT LIKE 'korg%'",
                r -> {
                    result.put(r.getString(1), r.getString(2));
                }, SCHEMA);
        return result;
    }
    @BeforeAll
    static void expand() throws Exception {
        GovernanceHttpFixture.createModel(SCHEMA);
        jdbc = new JdbcTemplate(new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD")));
        jdbc.execute("DROP TABLE " + SCHEMA + ".knowledge_publication_event," + SCHEMA + ".knowledge_publication_run,"
                + SCHEMA + ".knowledge_publication_job," + SCHEMA + ".knowledge_publication," + SCHEMA
                + ".knowledge_publication_head CASCADE");
        jdbc.execute(sql("knowledge-publication-foundation.sql"));
        before = legacyBodies();
        assertThat(new OriginService(jdbc, SCHEMA).expanded()).isFalse();
        new GovernanceSchemaCheck(jdbc, SCHEMA).requireReady();
        new GovernanceWorkflowSchema(jdbc, SCHEMA).requireReady();
        jdbc.execute(sql("knowledge-origin-expand.sql"));
        jdbc.execute(sql("knowledge-origin-verifiers.sql"));
        catalog = jdbc.queryForObject(sql("knowledge-origin-catalog-readonly.sql"), String.class);
        Path output = Path.of("target/rag-origin/catalog.json");
        Files.createDirectories(output.getParent());
        Files.writeString(output,
                PublicationCodecTestAccess.JSON.writerWithDefaultPrettyPrinter()
                        .writeValueAsString(PublicationCodecTestAccess.JSON.readTree(catalog)) + "\n",
                StandardCharsets.UTF_8);
    }
    @Test
    void expansionPreservesEveryLegacyFunctionAndAddsPrivateTables() {
        assertThat(legacyBodies()).isEqualTo(before);
        assertThat(new OriginService(jdbc, SCHEMA).expanded()).isTrue();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM pg_class c WHERE c.relnamespace=?::regnamespace AND c.relname IN ('knowledge_revision_origin','knowledge_decision_origin','knowledge_publication_origin','knowledge_origin_legacy_publication') AND c.relrowsecurity AND NOT c.relforcerowsecurity",
                Long.class, SCHEMA)).isEqualTo(4);
        assertThat(PublicationCatalogReadiness.tablesPrivate(jdbc, SCHEMA,
                "'knowledge_revision_origin','knowledge_decision_origin','knowledge_publication_origin','knowledge_origin_legacy_publication'"))
                .isTrue();
    }
    @Test
    void successorVerifiersAcceptOnlyTheAdditionalOriginGuards() {
        assertThat(jdbc.queryForObject("SELECT " + SCHEMA + ".korg_schema_problem('ready')", String.class)).isNull();
        assertThat(jdbc.queryForObject("SELECT " + SCHEMA + ".korg2_schema_problem()", String.class)).isNull();
        assertThat(jdbc.queryForObject("SELECT " + SCHEMA + ".kg_schema_problem('ready')", String.class)).isNotNull();
        assertThat(jdbc.queryForObject("SELECT " + SCHEMA + ".kg2_schema_problem()", String.class)).isNotNull();
    }
    @Test
    void legacyInventoryCannotAcceptLaterPublications() {
        assertThatThrownBy(
                () -> jdbc.update("INSERT INTO " + SCHEMA + ".knowledge_origin_legacy_publication VALUES (?,?)",
                        UUID.randomUUID(), "a".repeat(64)))
                .hasMessageContaining("origin_legacy_inventory_frozen");
    }
    @Test
    void sqlAndJavaPublicHashesAgree() {
        var value = OriginDeclaration.parse(PublicationCodecTestAccess.JSON.readTree(
                "{\"originClass\":\"EXPERT_AUTHORED\",\"authorState\":\"NAMED\",\"publicAuthorName\":\"Chuyên gia tổng hợp\"}"));
        assertThat(jdbc.queryForObject("SELECT " + SCHEMA + ".korg_public_hash(?::jsonb)", String.class,
                PublicationCodecTestAccess.JSON.writeValueAsString(value.publicProjection())))
                .isEqualTo(value.originHash());
    }
    @Test
    void exactReadinessRejectsCatalogDrift() {
        Assumptions.assumeTrue(OriginMigrationTest.class.getResource("/db/knowledge-origin-catalog.json") != null,
                "Bootstrap generator has not installed the reviewed catalog yet");
        OriginSchema.require(jdbc, SCHEMA);
        new GovernanceSchemaCheck(jdbc, SCHEMA).requireReady();
        new GovernanceWorkflowSchema(jdbc, SCHEMA).requireReady();
        new PublicationSchema(jdbc, SCHEMA, false).requireReady();
        jdbc.execute("ALTER TABLE " + SCHEMA + ".knowledge_revision_origin DISABLE TRIGGER korg_revision_guard");
        try {
            assertThatThrownBy(() -> OriginSchema.require(jdbc, SCHEMA)).isInstanceOf(GovernanceException.class);
        } finally {
            jdbc.execute("ALTER TABLE " + SCHEMA + ".knowledge_revision_origin ENABLE TRIGGER korg_revision_guard");
        }
        OriginSchema.require(jdbc, SCHEMA);
    }
    @AfterAll
    static void closeFixture() throws Exception {
        if (jdbc != null) {
            jdbc.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
        }
    }
}
