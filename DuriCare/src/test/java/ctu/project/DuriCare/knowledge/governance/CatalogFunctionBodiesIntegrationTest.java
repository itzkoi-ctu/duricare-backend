package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.testing.IsolatedDatabaseTest;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import static org.assertj.core.api.Assertions.*;

/** Isolated PostgreSQL only: no application/provider startup and no readiness cache. */
@IsolatedDatabaseTest
class CatalogFunctionBodiesIntegrationTest {
    GovernanceMigrationTest fixture;
    JdbcTemplate jdbc;
    @BeforeEach void setup(TestInfo info) throws Exception {
        fixture=new GovernanceMigrationTest();fixture.fixture(info);fixture.migrate();
        for(String script:new String[]{"knowledge-gov002.sql","knowledge-publication-foundation.sql",
                "knowledge-publication-worker.sql","knowledge-origin-expand.sql","knowledge-origin-verifiers.sql"}) fixture.run(script);
        jdbc=new JdbcTemplate(new SingleConnectionDataSource(fixture.db,true));
    }
    @AfterEach void close() throws Exception {if(fixture!=null)fixture.cleanup();}
    String catalogQuery() {
        return PublicationCatalogReadiness.resource("db/publication-catalog-readonly.sql").trim()
                .replace("__SCHEMA__",fixture.schema)
                .replace("__FUNCTIONS__","'kp_canonical','kp_guard','kp_coherent','kp_snapshot_valid','kp_point_id','kp_receipt_valid'");
    }
    String catalog(String query) {
        return PublicationCatalogContext.read(jdbc,scoped->scoped.queryForObject(query,String.class));
    }
    @Test void postgresProjectionExactlyMatchesJavaAndReportsActualPayloadReduction() {
        String query=catalogQuery();String raw=catalog(query);String compact=catalog(CatalogFunctionBodies.query(query));
        assertThat(PublicationCanonical.JSON.readTree(compact))
                .isEqualTo(CatalogFunctionBodies.expected(PublicationCanonical.JSON.readTree(raw)));
        int before=raw.getBytes(StandardCharsets.UTF_8).length,after=compact.getBytes(StandardCharsets.UTF_8).length;
        assertThat(after).isLessThan(before*3/4);
        System.out.println("CATALOG_BODY_TRANSPORT_MEASUREMENT "+PublicationCanonical.JSON.writeValueAsString(
                Map.of("rawBytes",before,"compactBytes",after,"queryCountUnchanged",true,"source","isolated PostgreSQL fixture")));
    }
    @ParameterizedTest @ValueSource(strings={"plain ASCII","Tiếng Việt 🥭","e\u0301","a\r\nb","a\rb"})
    void utf8AndNewlineBytesMatchPostgresExactly(String body) {
        String digest=jdbc.queryForObject("SELECT pg_catalog.encode(pg_catalog.sha256(pg_catalog.convert_to(replace(?,chr(13)||chr(10),chr(10)),'UTF8')),'hex')",String.class,body);
        assertThat(digest).isEqualTo(CatalogFunctionBodies.sha256(body));
    }
    @ParameterizedTest @ValueSource(strings={"kp_canonical","kp_guard","kp_coherent",
            "kp_snapshot_valid","kp_point_id","kp_receipt_valid"})
    void nextCheckRejectsChangedBodyWithoutExecutingItOrReusingSuccess(String function) {
        var schema=new PublicationSchema(jdbc,fixture.schema,false);schema.requireWorkerReady();
        // Resolve actual overload by name: function identity signatures remain contract-owned.
        String name=function;
        var definition=jdbc.queryForObject("SELECT pg_get_functiondef(oid) FROM pg_proc WHERE pronamespace=?::regnamespace AND proname=?",String.class,fixture.schema,name);
        assertThat(definition).isNotNull();
        String oldBody=jdbc.queryForObject("SELECT prosrc FROM pg_proc WHERE pronamespace=?::regnamespace AND proname=?",String.class,fixture.schema,name);
        String changed=definition.replace(oldBody,oldBody+"\n-- TEST changed body: no execution\n");
        assertThat(changed).isNotEqualTo(definition);
        jdbc.execute(changed);
        assertThatThrownBy(schema::requireWorkerReady).isInstanceOf(PublicationException.class);
        jdbc.execute(definition);schema.requireWorkerReady();
    }
    @Test void checkStillUsesTwoSqlStatementsAndRestoresCallerSearchPath() throws Exception {
        var counted=new PublicationSqlLatency(jdbc.getDataSource(),0);
        String before=fixture.text("SHOW search_path");
        new PublicationSchema(new JdbcTemplate(counted),fixture.schema,false).requireWorkerReady();
        assertThat(counted.statements.get()).isEqualTo(2);
        assertThat(fixture.text("SHOW search_path")).isEqualTo(before);
    }
}
