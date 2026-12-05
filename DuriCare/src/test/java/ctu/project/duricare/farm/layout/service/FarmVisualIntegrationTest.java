package ctu.project.duricare.farm.layout.service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.farm.layout.config.FarmVisualStartupSafety;
import ctu.project.duricare.farm.layout.exception.FarmVisualFailure;
import ctu.project.duricare.farm.layout.repository.FarmVisualCatalog;
import ctu.project.duricare.farm.layout.repository.FarmVisualDatabase;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@IsolatedDatabaseTest
class FarmVisualIntegrationTest {
    Connection connection;
    String schema;
    FarmVisualDatabase db;
    FarmVisualCatalog catalog;
    FarmVisualLayoutService service;
    CurrentUserContext users;
    final ThreadLocal<String> actor = ThreadLocal.withInitial(() -> "admin@test.invalid");
    @BeforeEach
    void fixture() throws Exception {
        connection = TestDatabaseGuard.connection();
        schema = "test_fv_" + UUID.randomUUID().toString().replace("-", "");
        sql("CREATE SCHEMA " + schema + "; SET search_path TO " + schema + ",pg_catalog");
        sql("CREATE TABLE farm(id bigint PRIMARY KEY,name text); INSERT INTO farm VALUES(1,'TEST-FV'),(2,'TEST-OTHER'); CREATE TABLE app_user(id bigint PRIMARY KEY,email text,role text,enabled boolean); INSERT INTO app_user VALUES(11,'admin@test.invalid','ADMIN',true),(12,'other@test.invalid','ADMIN',true)");
        sql("CREATE TABLE zone(id bigint PRIMARY KEY,code text UNIQUE,name text,area double precision,soil_type text,farm_id bigint REFERENCES farm); INSERT INTO zone VALUES(41,'ZONE-A','A',1.2,'TEST',1),(42,'ZONE-B','B',2.3,'TEST',1),(51,'FOREIGN','Other',3.4,'TEST',2)");
        sql("CREATE TABLE tree(id bigint PRIMARY KEY,zone_id bigint REFERENCES zone,growth_stage text); INSERT INTO tree VALUES(1,41,'KIEN_THIET_CO_BAN')");
        String expansion = new String(getClass().getResourceAsStream("/db/farm-visual-expand.sql").readAllBytes(),
                StandardCharsets.UTF_8).replace("__SCHEMA__", schema);
        sql(expansion);
        var ds = new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        db = new FarmVisualDatabase(ds, schema);
        catalog = new FarmVisualCatalog(db, new FarmVisualSettings(true));
        users = mock(CurrentUserContext.class);
        when(users.getCurrentUser())
                .thenAnswer(x -> new CurrentUserContext.Identity(actor.get(), Role.ADMIN, null, false));
        service = new FarmVisualLayoutService(db, new FarmVisualSettings(true), catalog, users);
    }
    @AfterEach
    void cleanup() throws Exception {
        if (connection != null) {
            try {
                sql("ROLLBACK");
                if (!schema.matches("test_fv_[a-f0-9]{32}")) {
                    throw new IllegalStateException();
                }
                sql("DROP SCHEMA " + schema + " CASCADE");
            } finally {
                connection.close();
            }
        }
        actor.remove();
    }
    void sql(String statement) throws Exception {
        try (var s = connection.createStatement()) {
            s.execute(statement);
        }
    }
    long number(String statement) throws Exception {
        try (var s = connection.createStatement(); var r = s.executeQuery(statement)) {
            r.next();
            return r.getLong(1);
        }
    }
    FarmVisualLayoutRules.Save request(String v, List<FarmVisualLayoutRules.Placement> items) {
        return new FarmVisualLayoutRules.Save(UUID.randomUUID(), v,
                FarmVisualLayoutRules.catalogHash(1, Map.of(41L, "ZONE-A", 42L, "ZONE-B")), items);
    }
    FarmVisualLayoutRules.Save request(String v) {
        return request(v, List.of(new FarmVisualLayoutRules.Placement(41, 1000, 1000, 3000, 2000, 0)));
    }
    void code(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(FarmVisualFailure.class).hasMessage(code);
    }
    long receipts() throws Exception {
        return number("SELECT count(*) FROM farm_visual_layout_operation");
    }
    @Test
    void catalogBootstrap() throws Exception {
        var node = JsonMapper.builder().build().readTree(catalog.capture());
        assertThat(node.get("tables").size()).isEqualTo(2);
        assertThat(node.get("functions").size()).isEqualTo(4);
        for (var table : node.get("tables")) {
            assertThat(table.get(2).booleanValue()).isTrue();
            assertThat(table.get(4).booleanValue()).isTrue();
        }
        assertThat(node.get("browserExposure").intValue()).isZero();
        assertThat(node.get("publicGrants").intValue()).isZero();
        assertThat(node.get("policies").intValue()).isZero();
        if ("true".equals(System.getenv("FARM_VIS_BUILD_CATALOG"))) {
            Path p = Path.of("src/main/resources/db/farm-visual-catalog.json");
            assertThat(Files.exists(p)).isFalse();
            Files.writeString(p,
                    JsonMapper.builder().build().writerWithDefaultPrettyPrinter().writeValueAsString(node) + "\n",
                    StandardCharsets.UTF_8);
        } else {
            catalog.requireReady();
        }
    }
    @Test
    void neverSavedReadNoWrites() throws Exception {
        var a = service.read(1);
        assertThat(a.exists()).isFalse();
        assertThat(a.version()).isEqualTo("0");
        assertThat(a.unplacedZoneIds()).containsExactly(41L, 42L);
        assertThat(a.areaUnit()).isNull();
        assertThat(receipts()).isZero();
        assertThat(number("SELECT count(*) FROM farm_visual_layout")).isZero();
    }
    @Test
    void savedEmptyAndReceipt() throws Exception {
        var r = service.save(1, request("0", List.of()));
        assertThat(r.appliedVersion()).isEqualTo("1");
        assertThat(service.read(1).exists()).isTrue();
        assertThat(service.read(1).items()).isEmpty();
        assertThat(receipts()).isEqualTo(1);
    }
    @Test
    void geometryAndLegacyMetadataRoundTrip() {
        var q = request("0");
        service.save(1, q);
        var v = service.read(1);
        assertThat(v.items()).isEqualTo(q.items());
        assertThat(v.zones().get(0).area()).isEqualTo(1.2);
        assertThat(v.zones().get(0).representativeTreeId()).isEqualTo(1);
    }
    @Test
    void exactReplayAndHistoricalReceipt() throws Exception {
        var q = request("0");
        var first = service.save(1, q);
        service.save(1, request("1", List.of()));
        assertThat(service.save(1, q)).isEqualTo(first);
        assertThat(service.operation(1, q.operationId())).isEqualTo(first);
        assertThat(service.read(1).version()).isEqualTo("2");
        assertThat(receipts()).isEqualTo(2);
    }
    @Test
    void changedActorCannotReuseOperation() {
        var q = request("0");
        service.save(1, q);
        actor.set("other@test.invalid");
        code("FV_OPERATION_REUSED", () -> service.save(1, q));
    }
    @Test
    void changedBodyCannotReuseOperation() {
        var q = request("0");
        service.save(1, q);
        var changed = new FarmVisualLayoutRules.Save(q.operationId(), "1", q.expectedZoneCatalogHash(), q.items());
        code("FV_OPERATION_REUSED", () -> service.save(1, changed));
    }
    @Test
    void staleVersionHasNoReceipt() throws Exception {
        service.save(1, request("0"));
        var q = request("0");
        code("FV_LAYOUT_VERSION", () -> service.save(1, q));
        code("FV_OPERATION_NOT_FOUND", () -> service.operation(1, q.operationId()));
        assertThat(receipts()).isEqualTo(1);
    }
    @Test
    void mixedFarmBodyAtomic() throws Exception {
        var q = request("0", List.of(new FarmVisualLayoutRules.Placement(41, 0, 0, 1, 1, 0),
                new FarmVisualLayoutRules.Placement(51, 0, 0, 1, 1, 0)));
        code("FV_ZONE_OUTSIDE_FARM", () -> service.save(1, q));
        assertThat(receipts()).isZero();
    }
    @Test
    void unknownZoneAtomic() throws Exception {
        code("FV_ZONE_NOT_FOUND",
                () -> service.save(1, request("0", List.of(new FarmVisualLayoutRules.Placement(99, 0, 0, 1, 1, 0)))));
        assertThat(receipts()).isZero();
    }
    @Test
    void catalogChangeAndUnplacedNewZone() throws Exception {
        var q = request("0");
        sql("INSERT INTO zone VALUES(43,'NEW','New',1,'TEST',1)");
        code("FV_ZONE_CATALOG_CHANGED", () -> service.save(1, q));
        assertThat(service.read(1).unplacedZoneIds()).contains(43L);
    }
    @Test
    void deletedPlacementFilteredAndNoRepair() throws Exception {
        service.save(1, request("0"));
        sql("DELETE FROM tree;DELETE FROM zone WHERE id=41");
        var a = service.read(1);
        assertThat(a.items()).isEmpty();
        assertThat(a.omittedPlacementCount()).isEqualTo(1);
        assertThat(number("SELECT jsonb_array_length(items) FROM farm_visual_layout")).isEqualTo(1);
    }
    @Test
    void movedPlacementNeverLeaksForeignZone() throws Exception {
        service.save(1, request("0"));
        sql("UPDATE zone SET farm_id=2 WHERE id=41");
        var a = service.read(1);
        assertThat(a.zones()).extracting(z -> z.id()).doesNotContain(41L);
        assertThat(a.items()).isEmpty();
        assertThat(a.omittedPlacementCount()).isEqualTo(1);
    }
    @Test
    void farmOverflowNeverTruncated() throws Exception {
        for (int i = 100; i < 299; i++) {
            sql("INSERT INTO zone VALUES(" + i + ",'Z" + i + "','Test',1,'TEST',1)");
        }
        code("FV_FARM_ZONE_LIMIT", () -> service.read(1));
    }
    @Test
    void ownerForeignDeniedBeforeGateOrStore() {
        var mocked = mock(FarmVisualCatalog.class);
        doThrow(new ForbiddenException()).when(users).assertFarmAccess(2L);
        var off = new FarmVisualLayoutService(db, new FarmVisualSettings(false), mocked, users);
        assertThatThrownBy(() -> off.read(2)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(mocked);
    }
    @Test
    void ownerMutationDeniedBeforeStore() {
        when(users.getCurrentUser())
                .thenReturn(new CurrentUserContext.Identity("owner@test.invalid", Role.OWNER, 1L, false));
        assertThatThrownBy(() -> service.save(1, request("0"))).isInstanceOf(ForbiddenException.class);
    }
    @Test
    void disabledFeatureNoCatalogCall() {
        var mocked = mock(FarmVisualCatalog.class);
        var off = new FarmVisualLayoutService(db, new FarmVisualSettings(false), mocked, users);
        code("FV_DISABLED", () -> off.read(1));
        verifyNoInteractions(mocked);
    }
    @Test
    void unrelatedRuntimeRoleCannotPassReadiness() throws Exception {
        // Restricted role is provisioned only in the owned disposable test cluster.
        sql("GRANT USAGE ON SCHEMA " + schema + " TO test_import_browser");
        var ds = new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"), "test_import_browser",
                "TEST_ONLY_IMPORT_BROWSER");
        var wrong = new FarmVisualCatalog(new FarmVisualDatabase(ds, schema), new FarmVisualSettings(true));
        code("FV_SCHEMA_NOT_READY", wrong::requireReady);
        catalog.requireReady();
    }
    @Test
    void malformedCatalogFailsClosed() throws Exception {
        sql("ALTER TABLE farm_visual_layout DROP CONSTRAINT fv_head_items_bound");
        code("FV_SCHEMA_NOT_READY", () -> catalog.requireReady());
    }
    @Test
    void retiredSchemaFailsClosed() throws Exception {
        sql("DROP TABLE farm_visual_layout_operation CASCADE;DROP TABLE farm_visual_layout");
        code("FV_SCHEMA_NOT_READY", () -> service.read(1));
    }
    @Test
    void receiptUpdateDeleteAndTruncateForbidden() throws Exception {
        service.save(1, request("0"));
        for (String query : List.of("UPDATE farm_visual_layout_operation SET request_sha256=repeat('a',64)",
                "DELETE FROM farm_visual_layout_operation", "TRUNCATE farm_visual_layout_operation CASCADE")) {
            assertThatThrownBy(() -> sql(query)).isInstanceOf(SQLException.class);
        }
        assertThat(receipts()).isEqualTo(1);
    }
    @Test
    void headResetAndTruncateForbidden() throws Exception {
        service.save(1, request("0"));
        assertThatThrownBy(() -> sql("DELETE FROM farm_visual_layout")).isInstanceOf(SQLException.class);
        assertThatThrownBy(() -> sql("TRUNCATE farm_visual_layout CASCADE")).isInstanceOf(SQLException.class);
        assertThat(service.read(1).version()).isEqualTo("1");
    }
    @Test
    void incompletePairRollsBackHead() throws Exception {
        sql("BEGIN");
        sql("INSERT INTO farm_visual_layout VALUES(1,1,'[]',now(),11,'11111111-1111-1111-1111-111111111111')");
        assertThatThrownBy(() -> sql("COMMIT")).isInstanceOf(SQLException.class);
        sql("ROLLBACK");
        assertThat(number("SELECT count(*) FROM farm_visual_layout")).isZero();
    }
    @Test
    void injectedReceiptFailureRollsBackHead() throws Exception {
        sql("ALTER TABLE farm_visual_layout_operation ADD CONSTRAINT test_fail CHECK(false)");
        code("FV_SCHEMA_NOT_READY", () -> service.save(1, request("0")));
        assertThat(number("SELECT count(*) FROM farm_visual_layout")).isZero();
    }
    @Test
    void owningFarmDeleteKeepsLegacySemantics() throws Exception {
        service.save(1, request("0"));
        sql("DELETE FROM tree;DELETE FROM zone WHERE farm_id=1;DELETE FROM farm WHERE id=1");
        assertThat(receipts()).isZero();
        assertThat(number("SELECT count(*) FROM farm_visual_layout")).isZero();
    }
    @Test
    void validatorRejectsMalformedItems() throws Exception {
        for (String v : List.of("{}", "null", "[{}]",
                "[{\"zoneId\":1,\"x\":0,\"y\":0,\"width\":0,\"height\":1,\"zIndex\":0}]")) {
            try (var st = connection.prepareStatement("SELECT fv_items_valid(?::jsonb)")) {
                st.setString(1, v);
                try (var rs = st.executeQuery()) {
                    rs.next();
                    assertThat(rs.getBoolean(1)).isFalse();
                }
            }
        }
    }
    @Test
    void twoAdminsFirstSave() throws Exception {
        concurrent("0", "1");
    }
    @Test
    void twoAdminsExistingVersion() throws Exception {
        service.save(1, request("0"));
        concurrent("1", "2");
    }
    void concurrent(String expected, String next) throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var a = pool.submit(() -> {
                actor.set("admin@test.invalid");
                start.await();
                try {
                    return service.save(1, request(expected)).appliedVersion();
                } catch (FarmVisualFailure f) {
                    return f.code();
                } finally {
                    actor.remove();
                }
            });
            var b = pool.submit(() -> {
                actor.set("other@test.invalid");
                start.await();
                try {
                    return service.save(1, request(expected)).appliedVersion();
                } catch (FarmVisualFailure f) {
                    return f.code();
                } finally {
                    actor.remove();
                }
            });
            start.countDown();
            assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(next, "FV_LAYOUT_VERSION");
            assertThat(service.read(1).version()).isEqualTo(next);
        } finally {
            pool.shutdownNow();
        }
    }
    @Test
    void realInFlightReceipt404NotRollbackProof() throws Exception {
        var q = request("0");
        sql("BEGIN;SELECT id FROM farm WHERE id=1 FOR UPDATE");
        var pool = Executors.newSingleThreadExecutor();
        try {
            var future = pool.submit(() -> service.save(1, q));
            code("FV_OPERATION_NOT_FOUND", () -> service.operation(1, q.operationId()));
            sql("COMMIT");
            var result = future.get(15, TimeUnit.SECONDS);
            assertThat(service.save(1, q)).isEqualTo(result);
            assertThat(receipts()).isEqualTo(1);
        } finally {
            sql("ROLLBACK");
            pool.shutdownNow();
        }
    }
    @Test
    void moreThanThousandSavesRetainEarlyReceipt() throws Exception {
        var first = request("0", List.of());
        var saved = service.save(1, first);
        for (int i = 1; i <= 1000; i++) {
            service.save(1, request(Integer.toString(i), List.of()));
        }
        assertThat(service.read(1).version()).isEqualTo("1001");
        assertThat(receipts()).isEqualTo(1001);
        assertThat(service.save(1, first)).isEqualTo(saved);
        assertThat(receipts()).isEqualTo(1001);
    }
    @Test
    void expansionReapplyRefusesWithoutMutation() throws Exception {
        String expansion = new String(getClass().getResourceAsStream("/db/farm-visual-expand.sql").readAllBytes(),
                StandardCharsets.UTF_8).replace("__SCHEMA__", schema);
        assertThatThrownBy(() -> sql(expansion)).isInstanceOf(SQLException.class);
        sql("ROLLBACK");
        catalog.requireReady();
    }
    // Test-only construction of synthetic boundary states; every guard is restored
    // before the action under test. Never part of a runtime API or migration bypass.
    void boundary(long version) throws Exception {
        assertThat(schema).matches("test_fv_[a-f0-9]{32}");
        service.save(1, request("0", List.of()));
        sql("BEGIN;ALTER TABLE farm_visual_layout DISABLE TRIGGER USER;ALTER TABLE farm_visual_layout_operation DISABLE TRIGGER USER");
        sql("UPDATE farm_visual_layout SET version=" + version
                + ";UPDATE farm_visual_layout_operation SET applied_version=" + version);
        sql("ALTER TABLE farm_visual_layout ENABLE TRIGGER USER;ALTER TABLE farm_visual_layout_operation ENABLE TRIGGER USER;COMMIT");
        catalog.requireReady();
    }
    @Test
    void realBigintJsonWireRoundTrip() throws Exception {
        boundary(9007199254740992L);
        var q = request("9007199254740992");
        var r = service.save(1, q);
        assertThat(r.appliedVersion()).isEqualTo("9007199254740993");
        assertThat(service.read(1).version()).isEqualTo(r.appliedVersion());
        assertThat(service.operation(1, q.operationId())).isEqualTo(r);
    }
    @Test
    void bigintExhaustionPreservesExactReplay() throws Exception {
        boundary(Long.MAX_VALUE - 1);
        var q = request(Long.toString(Long.MAX_VALUE - 1));
        var r = service.save(1, q);
        assertThat(r.appliedVersion()).isEqualTo(Long.toString(Long.MAX_VALUE));
        code("FV_VERSION_EXHAUSTED", () -> service.save(1, request(Long.toString(Long.MAX_VALUE))));
        assertThat(service.save(1, q)).isEqualTo(r);
        assertThat(receipts()).isEqualTo(2);
    }
    @Test
    void concurrentAtFormerLimit() throws Exception {
        boundary(1000);
        concurrent("1000", "1001");
    }
    @Test
    void publicFunctionPrivilegeDriftRefused() throws Exception {
        sql("GRANT EXECUTE ON FUNCTION fv_items_valid(jsonb) TO PUBLIC");
        code("FV_SCHEMA_NOT_READY", () -> catalog.requireReady());
    }
    @Test
    void publicColumnPrivilegeDriftRefused() throws Exception {
        sql("GRANT SELECT(items) ON farm_visual_layout TO PUBLIC");
        code("FV_SCHEMA_NOT_READY", () -> catalog.requireReady());
    }
    @Test
    void changedFunctionBodyRefused() throws Exception {
        sql("CREATE OR REPLACE FUNCTION fv_items_valid(items jsonb) RETURNS boolean LANGUAGE sql IMMUTABLE STRICT SET search_path=pg_catalog AS 'SELECT true'");
        code("FV_SCHEMA_NOT_READY", () -> catalog.requireReady());
    }
    @Test
    void newImageOffBeforeExpansionNoDatabaseAccess() throws Exception {
        var ds = mock(DataSource.class);
        try (var c = new AnnotationConfigApplicationContext()) {
            c.getEnvironment().getPropertySources()
                    .addFirst(new MapPropertySource("test", Map.of("farm-visual.enabled", "false")));
            c.registerBean(DataSource.class, () -> ds);
            c.register(FarmVisualSettings.class, FarmVisualDatabase.class, FarmVisualCatalog.class,
                    FarmVisualStartupSafety.class);
            c.refresh();
            assertThat(c.getBean(FarmVisualSettings.class).enabled()).isFalse();
            verifyNoInteractions(ds);
        }
    }
    @Test
    void enabledContextExactExpansionReady() {
        try (var c = new AnnotationConfigApplicationContext()) {
            c.getEnvironment().getPropertySources()
                    .addFirst(new MapPropertySource("test", Map.of("farm-visual.enabled", "true")));
            c.registerBean(FarmVisualDatabase.class, () -> db);
            c.register(FarmVisualSettings.class, FarmVisualCatalog.class, FarmVisualStartupSafety.class);
            c.refresh();
            assertThat(c.isActive()).isTrue();
        }
    }
    @Test
    void enabledContextMissingExpansionFailsBeforeReadiness() throws Exception {
        sql("DROP TABLE farm_visual_layout_operation CASCADE;DROP TABLE farm_visual_layout");
        try (var c = new AnnotationConfigApplicationContext()) {
            c.getEnvironment().getPropertySources()
                    .addFirst(new MapPropertySource("test", Map.of("farm-visual.enabled", "true")));
            c.registerBean(FarmVisualDatabase.class, () -> db);
            c.register(FarmVisualSettings.class, FarmVisualCatalog.class, FarmVisualStartupSafety.class);
            assertThatThrownBy(c::refresh).hasRootCauseMessage("FARM_VIS_SCHEMA_NOT_READY");
        }
    }

    @Test
    void receiptWriteLockTimeoutRollsBackHead() throws Exception {
        sql("BEGIN;LOCK TABLE farm_visual_layout_operation IN SHARE ROW EXCLUSIVE MODE");
        var q = request("0");
        try {
            code("FV_STORE_BUSY", () -> service.save(1, q));
        } finally {
            sql("ROLLBACK");
        }
        assertThat(receipts()).isZero();
        assertThat(number("SELECT count(*) FROM farm_visual_layout")).isZero();
        code("FV_OPERATION_NOT_FOUND", () -> service.operation(1, q.operationId()));
    }

}
