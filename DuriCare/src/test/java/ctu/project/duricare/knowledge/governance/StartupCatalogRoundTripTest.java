package ctu.project.duricare.knowledge.governance;

import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import jakarta.persistence.EntityManagerFactory;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.assistant.conversation.repository.ConversationDatabasePrivacy;
import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.farm.layout.repository.FarmVisualCatalog;
import ctu.project.duricare.farm.layout.repository.FarmVisualDatabase;
import ctu.project.duricare.farm.setup.repository.FarmSetupCatalog;
import ctu.project.duricare.farm.setup.repository.FarmSetupDatabase;
import ctu.project.duricare.identity.owner.repository.OwnerSchemaCheck;
import ctu.project.duricare.knowledge.catalog.repository.OriginSchema;
import ctu.project.duricare.knowledge.governance.repository.GovernanceSchemaCheck;
import ctu.project.duricare.knowledge.governance.repository.GovernanceWorkflowSchema;
import ctu.project.duricare.knowledge.importing.repository.ImportCatalog;
import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.telemetry.iotlab.repository.IotLabDatabaseSafety;
import ctu.project.duricare.telemetry.iotlab.repository.SoilSensorDatabaseCompatibility;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.config.SourceIdentityStartup;
import ctu.project.duricare.telemetry.source.config.ZoneSourceSettings;
import ctu.project.duricare.telemetry.source.config.ZoneSourceStartup;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceCatalog;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceDatabase;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.weather.repository.WeatherCatalog;
import ctu.project.duricare.weather.repository.WeatherDatabase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Explicit local seed → external real pg_dump/pg_restore → independently run each DB guard. */
@IsolatedDatabaseTest
@EnabledIfSystemProperty(named = "pgstartup.phase", matches = "seed|verify")
class StartupCatalogRoundTripTest {
    static String resource(String n) {
        return ImportCatalog.resource(n);
    }
    @Test
    void allActiveDatabaseGuardsOnRealLogicalRestore() throws Exception {
        Path record = Path.of(System.getProperty("pgstartup.record"));
        boolean seed = System.getProperty("pgstartup.phase").equals("seed");
        String app, receipts, setup;
        if (seed) {
            app = "test_gov002_c_" + UUID.randomUUID().toString().replace("-", "");
            receipts = "duricare_source_ops";
            setup = "duricare_setup";
        } else {
            var saved = ImportJson.JSON.readTree(Files.readString(record));
            app = saved.path("app").asString();
            receipts = saved.path("receipts").asString();
            setup = saved.path("setup").asString();
        }
        assertTrue(app.matches("test_gov002_c_[a-f0-9]{32}"));
        assertEquals("duricare_source_ops", receipts);
        assertEquals("duricare_setup", setup);
        var config = new HikariConfig();
        config.setJdbcUrl(System.getenv("IOTLAB_TEST_DB_URL"));
        config.setUsername(System.getenv("IOTLAB_TEST_DB_USERNAME"));
        config.setPassword(System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        config.setMaximumPoolSize(5);
        config.setMinimumIdle(0);
        config.setConnectionTimeout(1500);
        config.setConnectionInitSql("SET search_path=pg_catalog");
        try (var ds = new HikariDataSource(config)) {
            var jdbc = new JdbcTemplate(ds);
            if (seed) {
                GovernanceHttpFixture.createModel(app);
                jdbc.execute("DROP TABLE " + app + ".knowledge_publication_event," + app + ".knowledge_publication_run,"
                        + app + ".knowledge_publication_job," + app + ".knowledge_publication," + app
                        + ".knowledge_publication_head CASCADE");
                for (String n : List.of("knowledge-import-expand.sql", "knowledge-publication-foundation.sql",
                        "knowledge-publication-worker.sql", "knowledge-origin-expand.sql",
                        "knowledge-origin-verifiers.sql", "postgres-catalog-compat-expand.sql", "iot-004-expand.sql",
                        "farm-visual-expand.sql")) {
                    jdbc.execute(resource(n).replace("__SCHEMA__", app));
                }
                jdbc.execute(resource("zone-source-expand.sql").replace("__APP_SCHEMA__", app)
                        .replace("__RUNTIME_ROLE__", "postgres").replace("duricare_source_ops", receipts));
                jdbc.execute(resource("farm-setup-expand.sql").replace("__SETUP_SCHEMA__", setup)
                        .replace("__RUNTIME_ROLE__", "postgres"));
                jdbc.execute(resource("weather-history-expansion.sql").replace("__SCHEMA__", app)
                        .replace("__OWNER__", "postgres").replace("__RUNTIME__", "duricare_runtime"));
                jdbc.execute("INSERT INTO " + app
                        + ".app_user(id,email,password_hash,role,created_at,enabled) VALUES(7001,'test-startup@example.invalid','TEST-only','ADMIN',now(),true)");
                jdbc.execute("INSERT INTO " + app
                        + ".owner_account_audit(owner_user_id,actor_user_id,action,reason,to_enabled,version,occurred_at) VALUES(7001,7001,'CREATE','TEST restore',true,0,now())");
            }
            var factory = mock(EntityManagerFactory.class);
            when(factory.getProperties()).thenReturn(Map.of("hibernate.default_schema", app));
            var source = new SourceSchemaCheck(jdbc, factory);
            var manager = new JdbcTransactionManager(ds);
            var zsdb = new ZoneSourceDatabase(ds, manager, app, receipts);
            var zscatalog = new ZoneSourceCatalog(zsdb, source);
            var checks = new LinkedHashMap<String, Runnable>();
            checks.put("OWNER", () -> new OwnerSchemaCheck(jdbc, app).afterPropertiesSet());
            checks.put("SOURCE_IDENTITY",
                    () -> new SourceIdentityStartup(new SourceIdentityProperties(true, false), source)
                            .afterSingletonsInstantiated());
            checks.put("ZONE_SOURCE",
                    () -> new ZoneSourceStartup(new ZoneSourceSettings(true), new SourceIdentityProperties(true, false),
                            new FarmVisualSettings(true), zsdb, zscatalog).afterSingletonsInstantiated());
            checks.put("FARM_VISUAL",
                    () -> new FarmVisualCatalog(new FarmVisualDatabase(ds, app), new FarmVisualSettings(true))
                            .afterPropertiesSet());
            checks.put("FARM_SETUP_RECEIPTS_REQUEST_GUARD",
                    () -> new FarmSetupDatabase(ds, manager, app, setup).transaction(true, () -> {
                        new FarmSetupCatalog(new FarmSetupDatabase(ds, manager, app, setup)).requireReady();
                        return null;
                    }));
            checks.put("WEATHER_HISTORY_LEGACY_ROLE",
                    () -> WeatherCatalog.requireReady(new WeatherDatabase(ds, app), true));
            checks.put("GOVERNANCE", () -> new GovernanceSchemaCheck(jdbc, app).requireReady());
            checks.put("GOVERNANCE_WORKFLOW", () -> new GovernanceWorkflowSchema(jdbc, app).requireReady());
            checks.put("ORIGIN", () -> OriginSchema.require(jdbc, app));
            checks.put("PUBLICATION_API", () -> new PublicationSchema(jdbc, app, true).afterPropertiesSet());
            checks.put("IMPORT_CATALOG", () -> ImportCatalog.requireReady(ds, app));
            var before = rows(jdbc, List.of(app, receipts, setup));
            var results = new LinkedHashMap<String, Object>();
            for (var entry : checks.entrySet()) {
                try {
                    entry.getValue().run();
                    results.put(entry.getKey(), Map.of("status", "PASS", "rowsUnchanged",
                            before.equals(rows(jdbc, List.of(app, receipts, setup)))));
                } catch (RuntimeException e) {
                    results.put(entry.getKey(), Map.of("status", "FAIL", "type", e.getClass().getName(), "safeCode",
                            String.valueOf(e.getMessage())));
                }
            }
            // Existing startup compatibility/privacy code is tested separately from read-only guards.
            for (var entry : Map.<String, Runnable>of("CONVERSATION_PRIVACY",
                    () -> new ConversationDatabasePrivacy(factory, jdbc).afterPropertiesSet(), "IOTLAB_DATABASE_SAFETY",
                    () -> new IotLabDatabaseSafety(factory, jdbc).afterPropertiesSet(), "SOIL_ENUM_COMPATIBILITY",
                    () -> new SoilSensorDatabaseCompatibility(factory, jdbc).afterPropertiesSet()).entrySet()) {
                try {
                    entry.getValue().run();
                    assertEquals(before, rows(jdbc, List.of(app, receipts, setup)));
                    results.put(entry.getKey(), Map.of("status", "PASS", "rowsUnchanged", true, "readOnly", false));
                } catch (RuntimeException e) {
                    results.put(entry.getKey(), Map.of("status", "FAIL", "type", e.getClass().getName(), "safeCode",
                            String.valueOf(e.getMessage())));
                }
            }
            String path = System.getProperty("pgstartup.output");
            Files.writeString(Path.of(path), ImportJson.JSON.writeValueAsString(results));
            if (seed) {
                var out = ImportJson.JSON.createObjectNode();
                out.put("app", app);
                out.put("receipts", receipts);
                out.put("setup", setup);
                out.set("rows", ImportJson.JSON.valueToTree(before));
                Files.writeString(record, ImportJson.JSON.writeValueAsString(out));
            } else {
                assertEquals(ImportJson.JSON.readTree(Files.readString(record)).path("rows"),
                        ImportJson.JSON.valueToTree(before));
            }
            // Bind the old comparator to the same source/restored fixture, without altering runtime classes.
            byte[] bytes = Files.readAllBytes(Path.of(System.getProperty("pgstartup.legacyClass")));
            String name = OwnerSchemaCheck.class.getName();
            var loader = new ClassLoader(OwnerSchemaCheck.class.getClassLoader()) {
                @Override
                protected Class<?> loadClass(String n, boolean resolve) throws ClassNotFoundException {
                    if (!n.equals(name)) {
                        return super.loadClass(n, resolve);
                    }
                    synchronized (getClassLoadingLock(n)) {
                        Class<?> c = findLoadedClass(n);
                        if (c == null) {
                            c = defineClass(n, bytes, 0, bytes.length);
                        }
                        if (resolve) {
                            resolveClass(c);
                        }
                        return c;
                    }
                }
            };
            var type = loader.loadClass(name);
            var old = type.getConstructor(JdbcTemplate.class, String.class).newInstance(jdbc, app);
            if (seed) {
                type.getMethod("afterPropertiesSet").invoke(old);
            } else {
                assertInstanceOf(IllegalStateException.class, assertThrows(InvocationTargetException.class,
                        () -> type.getMethod("afterPropertiesSet").invoke(old)).getCause());
            }
            var failures = results.entrySet().stream()
                    .filter(e -> !((Map<?, ?>) e.getValue()).get("status").equals("PASS")).toList();
            assertTrue(failures.isEmpty(), () -> "Independent guard matrix: " + failures);
        }
    }
    static Map<String, String> rows(JdbcTemplate jdbc, List<String> schemas) {
        var result = new TreeMap<String, String>();
        for (String schema : schemas) {
            for (String table : jdbc.queryForList(
                    "SELECT tablename FROM pg_tables WHERE schemaname=? ORDER BY tablename", String.class, schema)) {
                result.put(schema + "." + table, jdbc.queryForObject(
                        "SELECT count(*)::text||':'||md5(coalesce(string_agg(to_jsonb(t)::text,E'\\n' ORDER BY to_jsonb(t)::text COLLATE \"C\"),'')) FROM "
                                + schema + "." + table + " t",
                        String.class));
            }
        }
        return result;
    }
}
