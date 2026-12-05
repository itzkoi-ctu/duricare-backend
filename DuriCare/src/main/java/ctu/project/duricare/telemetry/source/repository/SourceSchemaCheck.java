package ctu.project.duricare.telemetry.source.repository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.regex.Pattern;

import jakarta.persistence.EntityManagerFactory;

import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;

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
        if (!s.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            throw new IllegalStateException("SOURCE_SCHEMA_INVALID");
        }
        return s;
    }

    public void requireExpanded() {
        String s = schema();
        try {
            // One fresh catalog snapshot per invocation. No readiness cache crosses calls or transactions.
            var state = jdbc.queryForMap(
                    """
                    WITH scope AS (SELECT ?::text AS s, ?::text AS projection_hash)
                    SELECT
                      EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid=to_regclass(s||'.sensor_reading') AND tgname='source_reading_guard' AND tgenabled='O')
                        AND EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid=to_regclass(s||'.source_assignment') AND tgname='source_assignment_guard' AND tgenabled='O') AS ready,
                      (SELECT count(*) FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace
                        WHERE n.nspname=s AND NOT t.tgisinternal AND t.tgenabled='O' AND
                        ((t.tgname='source_identity_immutable' AND c.relname IN ('source_provider','source_node','source_stream'))
                        OR (t.tgname='source_registry_guard' AND c.relname IN ('source_provider','source_node','source_stream'))
                        OR (t.tgname='source_stream_guard' AND c.relname='source_stream')
                        OR (t.tgname='source_assignment_guard' AND c.relname='source_assignment')
                        OR (t.tgname='source_reading_guard' AND c.relname='sensor_reading')
                        OR (t.tgname='source_location_guard' AND c.relname IN ('sensor','zone'))
                        OR (t.tgname='iotlab_source_mapping_guard' AND c.relname='iotlab_stream_mapping'))) AS guards,
                      (SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace
                        WHERE n.nspname=s AND c.relrowsecurity AND c.relname IN ('source_provider','source_node','source_stream','source_assignment')) AS private_tables,
                      (SELECT NOT attnotnull FROM pg_attribute WHERE attrelid=to_regclass(s||'.iotlab_stream_mapping') AND attname='expected_sensor_id' AND NOT attisdropped) AS nullable_expected,
                      EXISTS(SELECT 1 FROM pg_trigger t JOIN pg_proc p ON p.oid=t.tgfoid
                        WHERE t.tgrelid=to_regclass(s||'.iotlab_stream_mapping') AND t.tgname='iotlab_source_mapping_guard'
                        AND NOT p.prosecdef AND p.pronargs=0 AND p.prorettype='trigger'::regtype
                        AND md5(replace(p.prosrc,chr(13)||chr(10),chr(10)))=projection_hash) AS projection_current,
                      (SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conrelid=to_regclass(s||'.source_stream') AND conname='fk_source_stream_node' AND convalidated) AS stream_node,
                      (SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conrelid=to_regclass(s||'.source_stream') AND conname='uq_iotlab_stream_address' AND convalidated) AS stream_address,
                      (SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conrelid=to_regclass(s||'.source_assignment') AND conname='fk_source_assignment_sensor' AND convalidated) AS assignment_sensor,
                      (SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conrelid=to_regclass(s||'.source_assignment') AND conname='fk_source_assignment_zone' AND convalidated) AS assignment_zone,
                      (SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conrelid=to_regclass(s||'.sensor_reading') AND conname='fk_source_reading_assignment' AND convalidated) AS reading_assignment,
                      (SELECT pg_get_constraintdef(oid) FROM pg_constraint WHERE conrelid=to_regclass(s||'.iotlab_stream_mapping') AND conname='fk_iotlab_source_stream' AND convalidated) AS mapping_stream,
                      EXISTS(SELECT 1 FROM pg_roles r CROSS JOIN (VALUES ('source_provider'),('source_node'),('source_stream'),('source_assignment')) AS tables(name)
                        WHERE r.rolname IN ('anon','authenticated') AND
                        (has_table_privilege(r.rolname,s||'.'||tables.name,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER')
                        OR has_sequence_privilege(r.rolname,pg_get_serial_sequence(s||'.'||tables.name,'id'),'USAGE,SELECT,UPDATE'))) AS browser_privileges
                    FROM scope
                    """,
                    s, PROJECTION_BODY_MD5);
            if (!Boolean.TRUE.equals(state.get("ready")) || ((Number) state.get("guards")).intValue() != 12
                    || ((Number) state.get("private_tables")).intValue() != 4
                    || !Boolean.TRUE.equals(state.get("nullable_expected"))
                    || !Boolean.TRUE.equals(state.get("projection_current"))
                    || !Boolean.FALSE.equals(state.get("browser_privileges"))) {
                throw new IllegalStateException();
            }
            constraint(state, "stream_node",
                    "FOREIGN KEY (node_id, provider_id) REFERENCES source_node(id, provider_id) ON DELETE RESTRICT");
            constraint(state, "stream_address", "UNIQUE (provider_id, iotlab_raw_stream_id)");
            constraint(state, "assignment_sensor",
                    "FOREIGN KEY (sensor_id, zone_id, sensor_type) REFERENCES sensor(id, zone_id, type) ON DELETE RESTRICT");
            constraint(state, "assignment_zone",
                    "FOREIGN KEY (zone_id, farm_id) REFERENCES zone(id, farm_id) ON DELETE RESTRICT");
            constraint(state, "reading_assignment",
                    "FOREIGN KEY (source_assignment_id, source_stream_id, sensor_id) REFERENCES source_assignment(id, source_stream_id, sensor_id) ON DELETE RESTRICT");
            constraint(state, "mapping_stream",
                    "FOREIGN KEY (source_stream_id, provider_id) REFERENCES source_stream(id, provider_id) ON DELETE RESTRICT");
        } catch (RuntimeException e) {
            throw new SourceIdentityException(HttpStatus.SERVICE_UNAVAILABLE, "SOURCE_SCHEMA_NOT_READY");
        }
    }

    private static String projectionBodyHash() {
        try (var input = new ClassPathResource("db/iot-004-expand.sql").getInputStream()) {
            String sql = new String(input.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
            var body = Pattern.compile(
                    "CREATE OR REPLACE FUNCTION iotlab_source_mapping_guard\\(\\) RETURNS trigger LANGUAGE plpgsql SET search_path FROM CURRENT AS \\$\\$(.*?)\\$\\$;",
                    Pattern.DOTALL).matcher(sql);
            if (!body.find()) {
                throw new IllegalStateException("SOURCE_PROJECTION_CONTRACT_MISSING");
            }
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("MD5").digest(body.group(1).getBytes(StandardCharsets.UTF_8)));
        } catch (IOException | NoSuchAlgorithmException failure) {
            throw new IllegalStateException("SOURCE_PROJECTION_CONTRACT_UNAVAILABLE", failure);
        }
    }

    private void constraint(Map<String, Object> state, String name, String expected) {
        String actual = (String) state.get(name);
        if (actual == null || !normalize(actual).equals(normalize(expected))) {
            throw new IllegalStateException();
        }
    }

    private String normalize(String definition) {
        return definition.replace("\"", "").replace(schema() + ".", "").replaceAll("[\\s()]", "");
    }

    public boolean legacyUniquePresent() {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists(select 1 from pg_constraint where conrelid=to_regclass(?) and contype='u' and convalidated and pg_get_constraintdef(oid)='UNIQUE (source, external_id)')",
                Boolean.class, schema() + ".sensor_reading"));
    }

    public void requireScoped() {
        requireExpanded();
        String s = schema();
        Boolean ready = jdbc.queryForObject(
                "select exists(select 1 from pg_trigger where tgrelid=to_regclass(?) and tgname='source_scoped_insert_guard' and tgenabled='O')",
                Boolean.class, s + ".sensor_reading");
        if (legacyUniquePresent() || !Boolean.TRUE.equals(ready)) {
            throw new SourceIdentityException(HttpStatus.SERVICE_UNAVAILABLE, "SOURCE_SWITCH_NOT_APPROVED");
        }
    }
}
