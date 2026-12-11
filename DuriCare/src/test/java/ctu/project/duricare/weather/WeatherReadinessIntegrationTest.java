package ctu.project.duricare.weather;

import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;

import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;
import ctu.project.duricare.weather.config.WeatherConfiguration;
import ctu.project.duricare.weather.config.WeatherSettings;
import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.repository.WeatherAcquisitionRepository;
import ctu.project.duricare.weather.repository.WeatherCatalog;
import ctu.project.duricare.weather.repository.WeatherDatabase;
import ctu.project.duricare.weather.service.IWeatherHistoryService;
import ctu.project.duricare.weather.worker.WeatherWorker;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

@IsolatedDatabaseTest
class WeatherReadinessIntegrationTest {
    ApplicationContextRunner context(WeatherTestDatabase f, boolean enabled) {
        return new ApplicationContextRunner().withUserConfiguration(WeatherConfiguration.class, WeatherSettings.class)
                .withBean(DataSource.class, () -> f.runtime)
                .withBean(PlatformTransactionManager.class, () -> new JdbcTransactionManager(f.runtime))
                .withBean(CurrentUserContext.class,
                        () -> new CurrentUserContext(new FarmZoneScopeLookupAdapter(mock(ZoneRepository.class))))
                .withBean(JwtService.class, () -> mock(JwtService.class))
                .withPropertyValues("weather.history.enabled=" + enabled,
                        "spring.jpa.properties.hibernate.default_schema=" + f.schema);
    }
    @Test
    void expandedOffOnAndMalformedCatalogStartupMatrix() throws Exception {
        try (var f = new WeatherTestDatabase()) {
            long farm = f.farm();
            var before = f.db.jdbc.queryForMap("SELECT * FROM " + f.schema + ".farm WHERE id=?", farm);
            context(f, false).run(c -> {
                assertNull(c.getStartupFailure());
                assertTrue(c.getBeansOfType(WeatherDatabase.class).isEmpty());
            });
            context(f, true).run(c -> {
                assertNull(c.getStartupFailure());
                assertNotNull(c.getBean(IWeatherHistoryService.class));
                assertTrue(c.getBeansOfType(WeatherWorker.class).isEmpty());
            });
            assertEquals(before, f.db.jdbc.queryForMap("SELECT * FROM " + f.schema + ".farm WHERE id=?", farm));
            f.admin("ALTER TABLE @.wx_job ALTER COLUMN next_chunk SET DEFAULT 7");
            context(f, true).run(c -> assertNotNull(c.getStartupFailure()));
            context(f, false).run(c -> assertNull(c.getStartupFailure()));
        }
    }
    @Test
    void candidateOffBeforeExpansionDoesNotInstallAnythingAndOnFailsClosed() throws Exception {
        String schema = "test_wx_legacy_" + UUID.randomUUID().toString().replace("-", "");
        try (var c = TestDatabaseGuard.connection(); var s = c.createStatement()) {
            s.execute("SET ROLE test_wx_owner;CREATE SCHEMA " + schema + ";CREATE TABLE " + schema
                    + ".farm(id bigint PRIMARY KEY,latitude double precision,longitude double precision);INSERT INTO "
                    + schema + ".farm VALUES(77,10,105);GRANT USAGE ON SCHEMA " + schema
                    + " TO test_wx_runtime;GRANT SELECT ON " + schema + ".farm TO test_wx_runtime;RESET ROLE");
        }
        var source = new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"), "test_wx_runtime",
                "TEST_ONLY_WX_RUNTIME");
        var runner = new ApplicationContextRunner()
                .withUserConfiguration(WeatherConfiguration.class, WeatherSettings.class)
                .withBean(DataSource.class, () -> source)
                .withBean(PlatformTransactionManager.class, () -> new JdbcTransactionManager(source))
                .withPropertyValues("spring.jpa.properties.hibernate.default_schema=" + schema);
        runner.run(c -> {
            assertNull(c.getStartupFailure());
            assertTrue(c.getBeansOfType(WeatherDatabase.class).isEmpty());
        });
        runner.withPropertyValues("weather.history.enabled=true").run(c -> assertNotNull(c.getStartupFailure()));
        var jdbc = new JdbcTemplate(source);
        assertEquals(0, jdbc.queryForObject(
                "SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relname LIKE 'wx_%'",
                Integer.class, schema));
        assertEquals(10.0, jdbc.queryForObject("SELECT latitude FROM " + schema + ".farm WHERE id=77", Double.class));
    }
    @Test
    void unknownTriggerFunctionIndexRlsAndSearchPathDriftAreRejected() throws Exception {
        for (String mutation : List.of(
                "CREATE TRIGGER unexpected_audit BEFORE INSERT ON @.wx_capture FOR EACH ROW EXECUTE FUNCTION @.wx_fence_guard()",
                "ALTER FUNCTION @.wx_fence_guard() SET search_path=public", "DROP INDEX @.wx_query_snapshot_actor",
                "ALTER TABLE @.wx_capture ENABLE ROW LEVEL SECURITY",
                "CREATE OR REPLACE FUNCTION @.wx_fence_guard() RETURNS trigger LANGUAGE plpgsql SET search_path=pg_catalog AS $$ BEGIN RETURN NEW; END $$")) {
            try (var f = new WeatherTestDatabase()) {
                f.admin(mutation);
                assertThrows(WeatherFailure.class, () -> WeatherCatalog.requireReady(f.db), mutation);
            }
        }
    }
    @Test
    void cleanupIsExpiredOnlyBoundedToTenAndPublicCannotExecute() throws Exception {
        try (var f = new WeatherTestDatabase()) {
            long farm = f.farm();
            var repo = new WeatherAcquisitionRepository(f.db);
            var loc = f.db.tx(() -> repo.currentLocation(farm, true));
            String sql = "INSERT INTO " + f.schema
                    + ".wx_query_snapshot(id,actor_ref,farm_id,location_id,location_revision,query_type,filter_sha256,selection_sha256,known_at,created_at,expires_at,result_count,selection) SELECT gen_random_uuid(),'USER:101',?,?,1,'HISTORY',repeat('a',64),repeat('b',64),clock_timestamp(),clock_timestamp()-interval '25 hours',clock_timestamp()-interval '1 hour',0,'[]'::jsonb FROM generate_series(1,12)";
            // Freeze both timestamps in one statement to preserve the exact 24h check.
            f.db.jdbc.update(sql.replace("clock_timestamp()", "statement_timestamp()"), farm, loc.id());
            f.db.jdbc.update(
                    sql.replace("clock_timestamp()", "statement_timestamp()").replace("'25 hours'", "'0 hours'")
                            .replace("-interval '1 hour'", "+interval '24 hours'").replace("1,12", "1,1"),
                    farm, loc.id());
            assertEquals(10L,
                    f.db.jdbc.queryForObject("SELECT " + f.schema + ".wx_expire_query_snapshots()", Long.class));
            assertEquals(3,
                    f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_query_snapshot", Integer.class));
            assertEquals(2L,
                    f.db.jdbc.queryForObject("SELECT " + f.schema + ".wx_expire_query_snapshots()", Long.class));
            assertEquals(1,
                    f.db.jdbc.queryForObject("SELECT count(*) FROM " + f.schema + ".wx_query_snapshot", Integer.class));
            assertEquals(0, f.db.jdbc.queryForObject(
                    "SELECT count(*) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace CROSS JOIN LATERAL aclexplode(p.proacl) a WHERE n.nspname=? AND p.proname='wx_expire_query_snapshots' AND a.grantee=0 AND a.privilege_type='EXECUTE'",
                    Integer.class, f.schema));
        }
    }
}
