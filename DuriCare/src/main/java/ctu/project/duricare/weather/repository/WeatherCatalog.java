package ctu.project.duricare.weather.repository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import ctu.project.duricare.weather.exception.WeatherFailure;
import ctu.project.duricare.weather.service.WeatherJson;

/** Read-only source-bound structural/ACL check. It never installs or repairs anything. */
public final class WeatherCatalog {
    private WeatherCatalog() {
    }
    public static String resource(String name) {
        try (var in = WeatherCatalog.class.getResourceAsStream("/db/" + name)) {
            if (in == null) {
                throw new IllegalStateException("Missing weather schema contract");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (IOException e) {
            throw new IllegalStateException("Missing weather schema contract");
        }
    }
    public static void requireReady(WeatherDatabase db) {
        requireReady(db, false);
    }
    public static void requireReady(WeatherDatabase db, boolean allowLegacyPostgres) {
        try {
            db.tx(() -> {
                Boolean unsafe = db.jdbc.queryForObject(
                        "SELECT r.rolsuper OR r.rolbypassrls OR r.rolcreaterole OR has_schema_privilege(current_user,?,'CREATE') OR pg_has_role(current_user,c.relowner,'MEMBER') FROM pg_catalog.pg_roles r CROSS JOIN pg_catalog.pg_class c WHERE r.rolname=current_user AND c.oid=to_regclass(?)",
                        Boolean.class, db.schema, db.table("farm"));
                boolean acceptedLegacy = allowLegacyPostgres
                        && "postgres".equals(db.jdbc.queryForObject("SELECT current_user", String.class));
                if (!Boolean.FALSE.equals(unsafe) && !acceptedLegacy) {
                    throw new WeatherFailure(503, "weather_schema_not_ready");
                }
                var expected = WeatherJson.JSON.readTree(resource("weather-history-catalog.json"));
                // Legacy owner reads must still validate the pinned restricted-role ACL, not relabel owner grants as runtime.
                String catalogSql = resource("weather-history-catalog-readonly.sql").replace("__SCHEMA__", db.schema);
                if (acceptedLegacy) {
                    catalogSql = catalogSql.replace("rolname=current_user", "rolname='duricare_runtime'");
                }
                var actual = WeatherJson.JSON.readTree(db.jdbc.queryForObject(catalogSql, String.class));
                if (!expected.equals(actual)) {
                    throw new WeatherFailure(503, "weather_schema_not_ready");
                }
                if (!Integer.valueOf(5).equals(
                        db.jdbc.queryForObject("SELECT count(*) FROM " + db.table("wx_worker_slot"), Integer.class))) {
                    throw new WeatherFailure(503, "weather_schema_not_ready");
                }
                return null;
            });
        } catch (WeatherFailure failure) {
            throw failure;
        } catch (RuntimeException failure) {
            throw new WeatherFailure(503, "weather_schema_not_ready");
        }
    }
}
