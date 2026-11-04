package ctu.project.DuriCare.device.source;

import jakarta.persistence.EntityManagerFactory;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Read-only readiness; Hibernate-created tables alone do not authorize identity writes.
 */
@Component
@RequiredArgsConstructor
public class SourceSchemaCheck {
    private static final String PROJECTION_BODY_MD5 = projectionBodyHash();
    private final JdbcTemplate jdbc;
    private final EntityManagerFactory factory;

    public String schema() {
        String s = String.valueOf(factory.getProperties().getOrDefault("hibernate.default_schema", "public"));
        if (!s.matches("[A-Za-z_][A-Za-z0-9_]*")) throw new IllegalStateException("SOURCE_SCHEMA_INVALID");
        return s;
    }

    public void requireExpanded() {
        String s = schema();
        try {
            Boolean ready = jdbc.queryForObject("select exists(select 1 from pg_trigger where tgrelid=to_regclass(?) and tgname='source_reading_guard' and tgenabled='O') and exists(select 1 from pg_trigger where tgrelid=to_regclass(?) and tgname='source_assignment_guard' and tgenabled='O')", Boolean.class, s + ".sensor_reading", s + ".source_assignment");
            if (!Boolean.TRUE.equals(ready)) throw new IllegalStateException();
            Integer guards = jdbc.queryForObject("select count(*) from pg_trigger t join pg_class c on c.oid=t.tgrelid join pg_namespace n on n.oid=c.relnamespace where n.nspname=? and not t.tgisinternal and t.tgenabled='O' and ((t.tgname='source_identity_immutable' and c.relname in ('source_provider','source_node','source_stream')) or (t.tgname='source_registry_guard' and c.relname in ('source_provider','source_node','source_stream')) or (t.tgname='source_stream_guard' and c.relname='source_stream') or (t.tgname='source_assignment_guard' and c.relname='source_assignment') or (t.tgname='source_reading_guard' and c.relname='sensor_reading') or (t.tgname='source_location_guard' and c.relname in ('sensor','zone')) or (t.tgname='iotlab_source_mapping_guard' and c.relname='iotlab_stream_mapping'))", Integer.class, s);
            Integer privateTables = jdbc.queryForObject("select count(*) from pg_class c join pg_namespace n on n.oid=c.relnamespace where n.nspname=? and c.relrowsecurity and c.relname in ('source_provider','source_node','source_stream','source_assignment')", Integer.class, s);
            if (guards == null || guards != 12 || privateTables == null || privateTables != 4)
                throw new IllegalStateException();
            Boolean nullableExpected = jdbc.queryForObject("select not attnotnull from pg_attribute where attrelid=to_regclass(?) and attname='expected_sensor_id' and not attisdropped", Boolean.class, s + ".iotlab_stream_mapping");
            if (!Boolean.TRUE.equals(nullableExpected)) throw new IllegalStateException();
            Boolean projectionCurrent = jdbc.queryForObject("select exists(select 1 from pg_trigger t join pg_proc p on p.oid=t.tgfoid where t.tgrelid=to_regclass(?) and t.tgname='iotlab_source_mapping_guard' and not p.prosecdef and p.pronargs=0 and p.prorettype='trigger'::regtype and md5(replace(p.prosrc,E'\\r\\n',E'\\n'))=?)", Boolean.class, s + ".iotlab_stream_mapping", PROJECTION_BODY_MD5);
            if (!Boolean.TRUE.equals(projectionCurrent)) throw new IllegalStateException();
            constraint("source_stream", "fk_source_stream_node", "FOREIGN KEY (node_id, provider_id) REFERENCES source_node(id, provider_id) ON DELETE RESTRICT");
            constraint("source_stream", "uq_iotlab_stream_address", "UNIQUE (provider_id, iotlab_raw_stream_id)");
            constraint("source_assignment", "fk_source_assignment_sensor", "FOREIGN KEY (sensor_id, zone_id, sensor_type) REFERENCES sensor(id, zone_id, type) ON DELETE RESTRICT");
            constraint("source_assignment", "fk_source_assignment_zone", "FOREIGN KEY (zone_id, farm_id) REFERENCES zone(id, farm_id) ON DELETE RESTRICT");
            constraint("sensor_reading", "fk_source_reading_assignment", "FOREIGN KEY (source_assignment_id, source_stream_id, sensor_id) REFERENCES source_assignment(id, source_stream_id, sensor_id) ON DELETE RESTRICT");
            constraint("iotlab_stream_mapping", "fk_iotlab_source_stream", "FOREIGN KEY (source_stream_id, provider_id) REFERENCES source_stream(id, provider_id) ON DELETE RESTRICT");
            for (String role : java.util.List.of("anon", "authenticated")) {
                if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from pg_roles where rolname=?)", Boolean.class, role)))
                    continue;
                for (String table : java.util.List.of("source_provider", "source_node", "source_stream", "source_assignment")) {
                    if (Boolean.TRUE.equals(jdbc.queryForObject("select has_table_privilege(?,?,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER') or has_sequence_privilege(?,pg_get_serial_sequence(?,'id'),'USAGE,SELECT,UPDATE')", Boolean.class, role, s + "." + table, role, s + "." + table)))
                        throw new IllegalStateException();
                }
            }
        } catch (RuntimeException e) {
            throw new SourceIdentityException(HttpStatus.SERVICE_UNAVAILABLE, "SOURCE_SCHEMA_NOT_READY");
        }
    }

    private static String projectionBodyHash() {
        try (var input = new org.springframework.core.io.ClassPathResource("db/iot-004-expand.sql").getInputStream()) {
            String sql = new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).replace("\r\n", "\n");
            var body = java.util.regex.Pattern.compile("CREATE OR REPLACE FUNCTION iotlab_source_mapping_guard\\(\\) RETURNS trigger LANGUAGE plpgsql SET search_path FROM CURRENT AS \\$\\$(.*?)\\$\\$;", java.util.regex.Pattern.DOTALL).matcher(sql);
            if (!body.find()) throw new IllegalStateException("SOURCE_PROJECTION_CONTRACT_MISSING");
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("MD5").digest(body.group(1).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.io.IOException | java.security.NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SOURCE_PROJECTION_CONTRACT_UNAVAILABLE", failure);
        }
    }

    private void constraint(String table, String name, String expected) {
        String actual = jdbc.queryForObject("select pg_get_constraintdef(oid) from pg_constraint where conrelid=to_regclass(?) and conname=? and convalidated", String.class, schema() + "." + table, name);
        if (actual == null || !normalize(actual).equals(normalize(expected))) throw new IllegalStateException();
    }

    private String normalize(String definition) {
        return definition.replace("\"", "").replace(schema() + ".", "").replaceAll("[\\s()]", "");
    }

    public boolean legacyUniquePresent() {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from pg_constraint where conrelid=to_regclass(?) and contype='u' and convalidated and pg_get_constraintdef(oid)='UNIQUE (source, external_id)')", Boolean.class, schema() + ".sensor_reading"));
    }

    public void requireScoped() {
        requireExpanded();
        String s = schema();
        Boolean ready = jdbc.queryForObject("select exists(select 1 from pg_trigger where tgrelid=to_regclass(?) and tgname='source_scoped_insert_guard' and tgenabled='O')", Boolean.class, s + ".sensor_reading");
        if (legacyUniquePresent() || !Boolean.TRUE.equals(ready))
            throw new SourceIdentityException(HttpStatus.SERVICE_UNAVAILABLE, "SOURCE_SWITCH_NOT_APPROVED");
    }
}
