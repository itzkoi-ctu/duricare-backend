package ctu.project.duricare.telemetry.mqtt.repository;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.mqtt.dto.MqttSoilMetric;
import ctu.project.duricare.telemetry.mqtt.exception.MqttSoilFailure;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.service.IdempotentReadingWriter.Acquisition;

/** All new soil SQL lives in the persistence layer, on the caller's managed connection. */
@Repository
@RequiredArgsConstructor
public class MqttSoilRepository {
    private final JdbcTemplate jdbc;
    private final SourceSchemaCheck schema;
    private volatile Boolean expanded;

    public String schema() { return schema.schema(); }
    private String table(String name) { return "\"" + schema() + "\"." + name; }

    public boolean expanded() {
        Boolean known = expanded;
        if (known == null) {
            synchronized (this) {
                if (expanded == null) {
                    expanded = Boolean.TRUE.equals(jdbc.queryForObject(
                            "SELECT count(*)=2 FROM information_schema.columns WHERE table_schema=? "
                                    + "AND table_name IN ('source_stream','sensor_reading') AND column_name='data_basis'",
                            Boolean.class, schema()));
                }
                known = expanded;
            }
        }
        return Boolean.TRUE.equals(known);
    }

    public boolean guardsMatch(Map<String, String> hashes) {
        if (!expanded()) {
            return false;
        }

        var targets = Map.of("ms_stream_basis_guard", "source_stream", "ms_reading_basis_guard", "sensor_reading",
                "ms_sensor_unit_guard", "sensor");
        var triggerTypes = Map.of("ms_stream_basis_guard", 23, "ms_reading_basis_guard", 7,
                "ms_sensor_unit_guard", 19);
        for (var e : hashes.entrySet()) {
            if (!Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM pg_proc p "
                    + "JOIN pg_namespace n ON n.oid=p.pronamespace JOIN pg_trigger t ON t.tgfoid=p.oid "
                    + "JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace cn ON cn.oid=c.relnamespace "
                    + "WHERE n.nspname=? AND p.proname=? AND p.pronargs=0 AND NOT p.prosecdef "
                    + "AND p.prorettype='trigger'::regtype AND p.prokind='f' "
                    + "AND p.proconfig=ARRAY['search_path='||quote_ident(?)||',pg_catalog'] "
                    + "AND cn.nspname=? AND c.relname=? AND t.tgname=p.proname AND t.tgenabled='O' "
                    + "AND NOT t.tgisinternal AND t.tgtype=? AND t.tgnargs=0 AND t.tgqual IS NULL "
                    + "AND md5(replace(p.prosrc,chr(13)||chr(10),chr(10)))=?)", Boolean.class,
                    schema(), e.getKey(), schema(), schema(), targets.get(e.getKey()),
                    triggerTypes.get(e.getKey()), e.getValue()))) {
                return false;
            }
        }
        String check = "CHECK (((data_basis)::text = ANY ((ARRAY['UNSPECIFIED'::character varying, "
                + "'SYNTHETIC_TEST'::character varying, 'UNVERIFIED_TELEMETRY'::character varying])::text[])))";
        if (!Boolean.TRUE.equals(jdbc.queryForObject("SELECT count(*)=2 FROM information_schema.columns "
                + "WHERE table_schema=? AND table_name IN ('source_stream','sensor_reading') "
                + "AND column_name='data_basis' AND is_nullable='NO' AND data_type='character varying' "
                + "AND character_maximum_length=32 AND column_default=?", Boolean.class,
                schema(), "'UNSPECIFIED'::character varying"))) {
            return false;
        }
        return Boolean.TRUE.equals(jdbc.queryForObject("SELECT count(*)=2 FROM pg_constraint c "
                + "JOIN pg_namespace n ON n.oid=c.connamespace JOIN pg_class t ON t.oid=c.conrelid "
                + "WHERE n.nspname=? AND c.convalidated AND c.contype='c' AND pg_get_constraintdef(c.oid)=? "
                + "AND ((c.conname='ms_stream_basis_ck' AND t.relname='source_stream') "
                + "OR (c.conname='ms_reading_basis_ck' AND t.relname='sensor_reading'))", Boolean.class,
                schema(), check));
    }

    public long actor(String email) {
        var ids = jdbc.queryForList("SELECT id FROM " + table("app_user")
                + " WHERE email=? AND enabled AND role='ADMIN' AND farm_id IS NULL FOR SHARE", Long.class, email);
        if (ids.size() != 1) {
            throw new ForbiddenException();
        }
        return ids.get(0);
    }

    public record LogicalSensor(long id, long zoneId, String zoneCode, SensorType type, String unit,
            boolean created) { }

    public LogicalSensor ensure(long zoneId, SensorType type, String unit, boolean allowCreate) {
        jdbc.queryForObject("SELECT pg_advisory_xact_lock(hashtextextended(?,0))", Object.class,
                "MS-SENSOR-1:" + zoneId + ":" + type.name());
        var zones = jdbc.queryForList("SELECT id,code FROM " + table("zone") + " WHERE id=? FOR SHARE", zoneId);
        if (zones.size() != 1) {
            throw new MqttSoilFailure(404, "MS_ZONE_NOT_FOUND");
        }
        String code = (String) zones.get(0).get("code");
        var existing = jdbc.queryForList("SELECT id,unit FROM " + table("sensor")
                + " WHERE zone_id=? AND type=?", zoneId, type.name());
        if (existing.size() > 1) {
            throw new MqttSoilFailure(503, "MS_SENSOR_CATALOG_INVALID");
        }
        if (!existing.isEmpty()) {
            String found = (String) existing.get(0).get("unit");
            if (type.isMappingCreated() && !java.util.Objects.equals(unit, found)) {
                throw new MqttSoilFailure(409, "MS_UNIT_MISMATCH");
            }
            return new LogicalSensor(((Number) existing.get(0).get("id")).longValue(), zoneId, code, type,
                    found, false);
        }
        if (!allowCreate) {
            throw new MqttSoilFailure(409, "MS_SENSOR_MISSING");
        }
        Long id = jdbc.queryForObject("INSERT INTO " + table("sensor")
                + "(zone_id,type,unit) VALUES(?,?,?) RETURNING id", Long.class, zoneId, type.name(), unit);
        return new LogicalSensor(id, zoneId, code, type, unit, true);
    }

    public long zone(String code) {
        var ids = jdbc.queryForList("SELECT id FROM " + table("zone") + " WHERE code=?", Long.class, code);
        if (ids.size() != 1) {
            throw new MqttSoilFailure(404, "MS_ZONE_NOT_FOUND");
        }
        return ids.get(0);
    }

    public void limits() {
        jdbc.execute("SET LOCAL lock_timeout='2s'");
        jdbc.execute("SET LOCAL statement_timeout='5s'");
    }

    public void lockSensorForMapping(long sensor) {
        jdbc.queryForList("SELECT id FROM " + table("sensor") + " WHERE id=? FOR NO KEY UPDATE", sensor);
    }

    public String streamBasis(long stream) {
        if (!expanded()) {
            return "UNSPECIFIED";
        }
        return jdbc.queryForObject("SELECT data_basis FROM " + table("source_stream") + " WHERE id=?",
                String.class, stream);
    }


    public long register(long provider, Long node, String namespace, String external, SensorType type,
            java.time.Instant at, String basis) {
        return jdbc.queryForObject("INSERT INTO " + table("source_stream")
                + "(provider_id,node_id,external_namespace,external_id,sensor_type,created_at,data_basis) "
                + "VALUES(?,?,?,?,?,?,?) RETURNING id", Long.class, provider, node, namespace, external, type.name(),
                Timestamp.from(at), basis);
    }

    public void admission(long stream, long sensor, String topic) {
        var rows = jdbc.queryForList("SELECT se.type,se.unit,st.data_basis FROM " + table("sensor")
                + " se JOIN " + table("source_stream") + " st ON st.id=? JOIN " + table("source_provider")
                + " p ON p.id=st.provider_id JOIN " + table("zone") + " z ON z.id=se.zone_id "
                + "WHERE se.id=? AND st.sensor_type=se.type AND st.node_id IS NULL "
                + "AND p.adapter_kind='MQTT' AND p.config_ref='legacy-mqtt' AND p.retired_at IS NULL "
                + "AND st.retired_at IS NULL AND st.external_namespace='TOPIC:'||? "
                + "AND array_length(string_to_array(?, '/'),1)=3 AND z.code=split_part(?, '/', 2)",
                stream, sensor, topic, topic, topic);
        if (rows.size() != 1) {
            throw new MqttSoilFailure(409, "MS_TARGET_MISMATCH");
        }
        var metric = MqttSoilMetric.forType(SensorType.valueOf((String) rows.get(0).get("type"))).orElseThrow();
        if (!metric.unit().equals(rows.get(0).get("unit"))) {
            throw new MqttSoilFailure(409, "MS_UNIT_MISMATCH");
        }
        if ("UNSPECIFIED".equals(rows.get(0).get("data_basis"))) {
            throw new MqttSoilFailure(409, "MS_UNIT_UNVERIFIED");
        }
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM " + table("sensor_reading")
                + " WHERE sensor_id=? AND (identity_version<>1 OR observed_unit IS DISTINCT FROM ?))",
                Boolean.class, sensor, metric.unit()))) {
            throw new MqttSoilFailure(409, "MS_UNIT_HISTORY_UNVERIFIED");
        }
        if (Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM " + table("iotlab_stream_mapping")
                + " m JOIN " + table("sensor") + " se ON se.zone_id=m.zone_id AND se.type=m.sensor_type "
                + "WHERE se.id=? AND m.expected_unit IS DISTINCT FROM ?)", Boolean.class, sensor, metric.unit()))) {
            throw new MqttSoilFailure(409, "MS_UNIT_MISMATCH");
        }
    }

    public boolean hasSoilMqtt(long sensor) {
        return expanded() && Boolean.TRUE.equals(jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM "
                + table("source_assignment") + " a JOIN " + table("source_stream") + " st ON st.id=a.source_stream_id "
                + "JOIN " + table("source_provider") + " p ON p.id=st.provider_id WHERE a.sensor_id=? "
                + "AND a.effective_to IS NULL AND st.node_id IS NULL AND p.adapter_kind='MQTT' "
                + "AND p.config_ref='legacy-mqtt' AND st.sensor_type IN ('SOIL_PH','SOIL_EC','SOIL_N','SOIL_P','SOIL_K'))",
                Boolean.class, sensor));
    }

    public void mappingUnit(long sensor, String unit) {
        if (hasSoilMqtt(sensor)) {
            var found = jdbc.queryForObject("SELECT unit FROM " + table("sensor") + " WHERE id=?", String.class,
                    sensor);
            if (!java.util.Objects.equals(unit, found)) {
                throw new MqttSoilFailure(409, "MS_UNIT_MISMATCH");
            }
        }
    }

    public void lockAcquisition(Acquisition a) {
        jdbc.queryForList("SELECT id FROM " + table("source_provider") + " WHERE id=(SELECT provider_id FROM "
                + table("source_stream") + " WHERE id=?) AND retired_at IS NULL FOR SHARE", a.streamId());
        jdbc.queryForList("SELECT z.id FROM " + table("zone") + " z JOIN " + table("sensor")
                + " se ON se.zone_id=z.id WHERE se.id=? FOR SHARE OF z", a.sensorId());
        jdbc.queryForList("SELECT id FROM " + table("sensor") + " WHERE id=? FOR SHARE", a.sensorId());
        var providers = jdbc.queryForList("SELECT p.id FROM " + table("source_provider") + " p JOIN "
                + table("source_stream") + " st ON st.provider_id=p.id WHERE st.id=? "
                + "AND p.retired_at IS NULL AND st.retired_at IS NULL", a.streamId());
        if (providers.size() != 1) {
            throw new MqttSoilFailure(409, "MS_SOURCE_RETIRED");
        }
    }

    public String readingBasis(Acquisition a) {
        var routes = jdbc.queryForList("SELECT a.mqtt_topic,se.type,se.unit,a.expected_unit,p.adapter_kind,p.config_ref,st.node_id "
                + "FROM " + table("source_assignment") + " a JOIN " + table("sensor") + " se ON se.id=a.sensor_id "
                + "JOIN " + table("source_stream") + " st ON st.id=a.source_stream_id JOIN "
                + table("source_provider") + " p ON p.id=st.provider_id WHERE a.id=? AND a.sensor_id=? "
                + "AND a.source_stream_id=? AND a.effective_to IS NULL AND a.effective_from<=?",
                a.assignmentId(), a.sensorId(), a.streamId(), Timestamp.from(a.acceptedAt()));
        if (routes.size() != 1) {
            throw new MqttSoilFailure(409, "SOURCE_STALE_ASSIGNMENT");
        }
        var r = routes.get(0);
        boolean mqtt = "MQTT".equals(r.get("adapter_kind")) && "legacy-mqtt".equals(r.get("config_ref"))
                && r.get("node_id") == null;
        if (MqttSoilMetric.forType(SensorType.valueOf((String) r.get("type"))).isPresent()) {
            if (mqtt) {
                if (!java.util.Objects.equals(r.get("unit"), r.get("expected_unit"))) {
                    throw new MqttSoilFailure(409, "MS_UNIT_MISMATCH");
                }
                admission(a.streamId(), a.sensorId(), (String) r.get("mqtt_topic"));
            } else if (hasSoilMqtt(a.sensorId()) && !java.util.Objects.equals(a.observedUnit(), r.get("unit"))) {
                throw new MqttSoilFailure(409, "MS_UNIT_MISMATCH");
            }
        }
        return mqtt ? streamBasis(a.streamId()) : "UNSPECIFIED";
    }


    public void annotate(java.util.Collection<ctu.project.duricare.telemetry.entity.SensorReading> rows) {
        if (rows.isEmpty() || !expanded()) {
            return;
        }
        var ids = rows.stream().map(ctu.project.duricare.telemetry.entity.SensorReading::getId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        var bases = new java.util.HashMap<Long, String>();
        for (int offset = 0; offset < ids.size(); offset += 512) {
            var batch = ids.subList(offset, Math.min(offset + 512, ids.size()));
            String marks = String.join(",", java.util.Collections.nCopies(batch.size(), "?"));
            jdbc.query("SELECT id,data_basis FROM " + table("sensor_reading") + " WHERE id IN (" + marks + ")",
                    r -> { bases.put(r.getLong(1), r.getString(2)); }, batch.toArray());
        }
        rows.forEach(r -> r.setDataBasis(bases.getOrDefault(r.getId(), "UNSPECIFIED")));
    }

    public void legacyUnitBarrier(long sensor) {
        if (!expanded()) {
            return;
        }
        jdbc.queryForList("SELECT z.id FROM " + table("zone") + " z JOIN " + table("sensor")
                + " se ON se.zone_id=z.id WHERE se.id=? FOR SHARE OF z", sensor);
        jdbc.queryForList("SELECT id FROM " + table("sensor") + " WHERE id=? FOR SHARE", sensor);
        if (hasSoilMqtt(sensor)) {
            throw new MqttSoilFailure(409, "MS_UNIT_UNVERIFIED");
        }
    }

    public List<Long> insert(Acquisition a, String basis) {
        return jdbc.query("INSERT INTO " + table("sensor_reading")
                + "(sensor_id,value,record_at,source,external_id,identity_version,source_stream_id,source_assignment_id,"
                + "received_at,accepted_at,receipt_id,time_basis,identity_assurance,observed_unit,data_basis) "
                + "VALUES(?,?,?,?,?,1,?,?,?,?,?,?,?,?,?) ON CONFLICT DO NOTHING RETURNING id", (r, n) -> r.getLong(1),
                a.sensorId(), a.value(), Timestamp.from(a.recordAt()), a.source(), a.externalId(), a.streamId(),
                a.assignmentId(), Timestamp.from(a.receivedAt()), Timestamp.from(a.acceptedAt()), a.receiptId(),
                a.timeBasis(), a.assurance(), a.observedUnit(), basis);
    }
}
