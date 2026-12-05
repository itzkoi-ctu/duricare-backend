package ctu.project.duricare.telemetry.source.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator;
import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceDatabase;

import static ctu.project.duricare.telemetry.source.service.ZoneSourceService.map;

/** SQL-scoped diagnostic evidence only. No adapter/network/probe dependency. */
@Service
public class ZoneSourceReader implements IZoneSourceReader {
    private final ZoneSourceDatabase db;
    private final ZoneSourceService ready;
    private final CurrentUserContext users;
    private final MqttRoutingValidator mqtt;
    private final IotLabProperties iotlab;
    private final Clock clock;
    public ZoneSourceReader(ZoneSourceDatabase db, ZoneSourceService ready, CurrentUserContext users,
            MqttRoutingValidator mqtt, IotLabProperties iotlab, @Qualifier("iotLabClock") Clock clock) {
        this.db = db;
        this.ready = ready;
        this.users = users;
        this.mqtt = mqtt;
        this.iotlab = iotlab;
        this.clock = clock;
    }
    @Override
    public Map<String, Object> nodes(Map<String, String[]> request) {
        if (users.getCurrentUser().role() != Role.ADMIN) {
            throw new ForbiddenException();
        }
        ready.configuration();
        return db.transaction(true, () -> {
            ready.ready();
            var q = query(request, Set.of("providerId", "afterId", "limit", "includeRetired"));
            long provider = id(q, "providerId", false, null), after = id(q, "afterId", true, "0");
            int limit = limit(q);
            boolean retired = bool(q, "includeRetired");
            if (db.jdbc().queryForList("SELECT id FROM " + db.app("source_provider") + " WHERE id=?", provider)
                    .isEmpty()) {
                throw new ZoneSourceFailure(404, "ZS_SOURCE_NOT_FOUND");
            }
            var rows = db.jdbc()
                    .queryForList("SELECT n.id,n.provider_id,n.kind,n.external_id,n.display_name,n.retired_at FROM "
                            + db.app("source_node") + " n JOIN " + db.app("source_provider")
                            + " p ON p.id=n.provider_id WHERE n.provider_id=? AND n.id>?"
                            + (retired ? "" : " AND n.retired_at IS NULL AND p.retired_at IS NULL")
                            + " ORDER BY n.id LIMIT ?", provider, after, limit + 1);
            var items = rows.stream().limit(limit)
                    .map(r -> map("id", s(r.get("id")), "providerId", s(r.get("provider_id")), "kind", r.get("kind"),
                            "externalId", r.get("external_id"), "displayName", r.get("display_name"), "retiredAt",
                            s(r.get("retired_at"))))
                    .toList();
            return bounded(map("items", items, "page",
                    map("limit", limit, "nextAfterId", rows.size() > limit ? s(rows.get(limit - 1).get("id")) : null)));
        });
    }
    private Map<String, Object> zone(String code) {
        users.assertZoneAccess(code);
        var rows = db.jdbc().queryForList("SELECT id,farm_id FROM " + db.app("zone") + " WHERE code=?", code);
        if (rows.size() != 1) {
            throw new ZoneSourceFailure(404, "ZS_ZONE_NOT_FOUND");
        }
        users.assertFarmAccess(((Number) rows.get(0).get("farm_id")).longValue());
        return rows.get(0);
    }
    @Override
    public Map<String, Object> status(String code, Map<String, String[]> request) {
        users.requireOperationalUser();
        users.assertZoneAccess(code);
        ready.configuration();
        return db.transaction(true, () -> {
            var z = zone(code);
            ready.ready();
            var q = query(request, Set.of("afterSensorId", "limit"));
            int limit = limit(q);
            long after = id(q, "afterSensorId", true, "0");
            var sensors = db.jdbc()
                    .queryForList("SELECT s.id,s.type,s.unit FROM " + db.app("sensor") + " s JOIN " + db.app("zone")
                            + " z ON z.id=s.zone_id WHERE s.zone_id=? AND z.farm_id=? AND s.id>? ORDER BY s.id LIMIT ?",
                            z.get("id"), z.get("farm_id"), after, limit + 1);
            var page = sensors.stream().limit(limit).toList();
            Instant observed = clock.instant();
            boolean admin = users.getCurrentUser().role() == Role.ADMIN;
            var grouped = new HashMap<Long, List<Map<String, Object>>>();
            if (!page.isEmpty()) {
                String marks = String.join(",", Collections.nCopies(page.size(), "?"));
                var args = new ArrayList<Object>(List.of(z.get("id"), z.get("farm_id")));
                page.forEach(r -> args.add(r.get("id")));
                String source = "(SELECT a.*,row_number() over(partition by sensor_id order by id) AS rn FROM "
                        + db.app("source_assignment")
                        + " a WHERE a.zone_id=? AND a.farm_id=? AND a.effective_to IS NULL AND a.sensor_id IN (" + marks
                        + ")) a";
                var rows = db.jdbc().queryForList(selection(source) + " WHERE a.rn<=101 ORDER BY a.sensor_id,a.id",
                        args.toArray());
                for (var r : rows) {
                    grouped.computeIfAbsent(((Number) r.get("sensor_id")).longValue(), k -> new ArrayList<>()).add(r);
                }
            }
            var items = new ArrayList<Map<String, Object>>();
            for (var sensor : page) {
                long sensorId = ((Number) sensor.get("id")).longValue();
                var rows = grouped.getOrDefault(sensorId, List.of());
                if (rows.size() > 100) {
                    throw new ZoneSourceFailure(400, "ZS_STATUS_OVERFLOW");
                }
                items.add(map("sensorId", Long.toString(sensorId), "sensorType", sensor.get("type"), "unit",
                        sensor.get("unit"), "currentAssignments",
                        rows.stream().map(r -> assignment(r, admin, observed)).toList(), "recordingEvidence",
                        rows.stream().map(r -> evidence(r, observed)).toList()));
            }
            return bounded(map("zoneCode", code, "farmId", s(z.get("farm_id")), "observedAt", observed.toString(),
                    "items", items, "page",
                    map("limit", limit, "nextAfterSensorId",
                            sensors.size() > limit ? s(sensors.get(limit - 1).get("id")) : null),
                    "view", "LIVE_OPERATIONAL"));
        });
    }
    private void assertSensorScope(Map<String, Object> zone, long sensor) {
        try {
            if (db.jdbc()
                    .queryForList(
                            "SELECT s.id FROM " + db.app("sensor") + " s JOIN " + db.app("zone")
                                    + " z ON z.id=s.zone_id WHERE s.id=? AND s.zone_id=? AND z.farm_id=?",
                            sensor, zone.get("id"), zone.get("farm_id"))
                    .isEmpty()) {
                throw new ForbiddenException();
            }
        } catch (DataAccessException failure) {
            throw new ZoneSourceFailure(503, "ZS_STORE_UNAVAILABLE");
        }
    }
    @Override
    public Map<String, Object> assignments(String code, Map<String, String[]> request) {
        users.requireOperationalUser();
        users.assertZoneAccess(code);
        // Resolve only the authorization target before exposing new feature/schema state.
        // These are existing application tables; no receipt/registry lookup is needed.
        var values = request.get("sensorId");
        if (values == null || values.length != 1) {
            throw ZoneSourceFailure.invalid("sensorId");
        }
        long sensor = ZoneSourceCodec.id(values[0], "sensorId", false);
        assertSensorScope(zone(code), sensor);
        ready.configuration();
        return db.transaction(true, () -> {
            var z = zone(code);
            assertSensorScope(z, sensor);
            ready.ready();
            var q = query(request, Set.of("sensorId", "afterAssignmentId", "limit"));
            long after = id(q, "afterAssignmentId", true, "0");
            int limit = limit(q);
            var rows = db.jdbc()
                    .queryForList(selection(db.app("source_assignment") + " a")
                            + " WHERE a.zone_id=? AND a.farm_id=? AND a.sensor_id=? AND a.id>? ORDER BY a.id LIMIT ?",
                            z.get("id"), z.get("farm_id"), sensor, after, limit + 1);
            Instant observed = clock.instant();
            boolean admin = users.getCurrentUser().role() == Role.ADMIN;
            var items = rows.stream().limit(limit).map(r -> assignment(r, admin, observed)).toList();
            if (admin) {
                closeAudits(items, z, sensor);
            }
            return bounded(map("items", items, "page",
                    map("limit", limit, "nextAfterAssignmentId",
                            rows.size() > limit ? s(rows.get(limit - 1).get("id")) : null),
                    "view", "LIVE_OPERATIONAL"));
        });
    }
    private String selection(String source) {
        return "SELECT " + (mqtt.expanded() ? "s.data_basis" : "'UNSPECIFIED'::text")
                + " AS stream_data_basis,e.reading_data_basis,a.id,a.source_stream_id,a.version,a.sensor_id,a.zone_id,a.farm_id,a.effective_from,a.effective_to,a.created_by,a.reason,a.expected_unit,a.expected_external_sensor_id,a.mqtt_topic,"
                + "s.sensor_type,s.node_id,s.external_namespace,s.retired_at AS stream_retired,p.adapter_kind,p.config_ref,p.code,p.display_name,p.retired_at AS provider_retired,n.retired_at AS node_retired,"
                + "e.reading_id,e.record_at,e.received_at,e.accepted_at,mx.latest_measurement_at,m.id AS mapping_id,m.version AS mapping_version,m.enabled,m.pending_from,m.pending_to,m.pending_end,g.blocked_since,"
                + "(SELECT max(v.version) FROM " + db.app("source_assignment")
                + " v WHERE v.source_stream_id=a.source_stream_id) AS latest_version " + "FROM " + source + " JOIN "
                + db.app("source_stream") + " s ON s.id=a.source_stream_id JOIN " + db.app("source_provider")
                + " p ON p.id=s.provider_id LEFT JOIN " + db.app("source_node") + " n ON n.id=s.node_id "
                + "LEFT JOIN LATERAL(SELECT " + (mqtt.expanded() ? "r.data_basis" : "'UNSPECIFIED'::text")
                + " AS reading_data_basis,id AS reading_id,record_at,received_at,accepted_at FROM "
                + db.app("sensor_reading")
                + " r WHERE r.identity_version=1 AND r.source_assignment_id=a.id AND r.source_stream_id=a.source_stream_id AND r.sensor_id=a.sensor_id ORDER BY received_at DESC,id DESC LIMIT 1)e ON true "
                + "LEFT JOIN LATERAL(SELECT max(record_at) AS latest_measurement_at FROM " + db.app("sensor_reading")
                + " r WHERE r.identity_version=1 AND r.source_assignment_id=a.id AND r.source_stream_id=a.source_stream_id AND r.sensor_id=a.sensor_id)mx ON true "
                + "LEFT JOIN " + db.app("iotlab_stream_mapping") + " m ON m.source_stream_id=s.id LEFT JOIN "
                + db.app("iotlab_mapping_progress") + " g ON g.mapping_id=m.id";
    }
    private Map<String, Object> assignment(Map<String, Object> r, boolean admin, Instant at) {
        boolean retired = r.get("stream_retired") != null || r.get("provider_retired") != null
                || r.get("node_retired") != null;
        String support = "REGISTRY_ONLY";
        if (!retired && "IOTLAB_HTTP".equals(r.get("adapter_kind")) && "legacy-iotlab".equals(r.get("config_ref"))
                && r.get("mapping_id") != null) {
            support = "IOTLAB_BOUND_MAPPING";
        }
        if (!retired && "MQTT".equals(r.get("adapter_kind")) && "legacy-mqtt".equals(r.get("config_ref"))
                && r.get("node_id") == null
                && mqtt.supports(ctu.project.duricare.telemetry.dto.SensorType.valueOf((String) r.get("sensor_type")))
                && (ctu.project.duricare.telemetry.mqtt.dto.MqttSoilMetric.forType(
                        ctu.project.duricare.telemetry.dto.SensorType.valueOf((String) r.get("sensor_type"))).isEmpty()
                        || !"UNSPECIFIED".equals(r.get("stream_data_basis")))) {
            String ns = (String) r.get("external_namespace");
            if (ns != null && ns.startsWith("TOPIC:")) {
                String topic = ns.substring(6);
                String[] levels = topic.split("/", -1);
                if (levels.length == 3 && mqtt.rejection(topic, levels[1]) == null) {
                    support = "LEGACY_MQTT_COMPATIBLE";
                }
            }
        }
        var result = map("assignmentId", s(r.get("id")), "streamId", s(r.get("source_stream_id")), "version",
                s(r.get("version")), "sensorId", s(r.get("sensor_id")), "sensorType", r.get("sensor_type"),
                "effectiveFrom", s(r.get("effective_from")), "effectiveTo", s(r.get("effective_to")),
                "publicProviderLabel", r.get("display_name") == null ? r.get("code") : r.get("display_name"),
                "publicStreamLabel", r.get("sensor_type") + " #" + r.get("source_stream_id"), "registryState",
                retired ? "RETIRED" : "ACTIVE", "assignmentState", r.get("effective_to") == null ? "OPEN" : "CLOSED",
                "acquisitionSupport", support, "streamDataBasis", r.get("stream_data_basis"),
                "recordingEvidence", evidence(r, at));
        if (admin) {
            result.putAll(map("createdBy", s(r.get("created_by")), "reason", r.get("reason"), "expectedUnit",
                    r.get("expected_unit"), "expectedExternalSensorId", r.get("expected_external_sensor_id"),
                    "mqttTopic", r.get("mqtt_topic"), "latestAssignmentVersion", s(r.get("latest_version"))));
            result.put("mapping",
                    r.get("mapping_id") == null
                            ? null
                            : map("id", s(r.get("mapping_id")), "version", s(r.get("mapping_version")), "enabled",
                                    r.get("enabled"), "globallyEnabled", iotlab.isEnabled(), "pendingFrom",
                                    s(r.get("pending_from")), "pendingTo", s(r.get("pending_to")), "pendingEnd",
                                    s(r.get("pending_end")), "blockedSince", s(r.get("blocked_since")), "state",
                                    r.get("blocked_since") != null
                                            ? "BLOCKED"
                                            : Boolean.TRUE.equals(r.get("enabled")) ? "READY" : "DISABLED"));
            result.put("closeAudit", map("status", r.get("effective_to") == null ? "NOT_CLOSED" : "UNAVAILABLE"));
        }
        return result;
    }
    @SuppressWarnings("unchecked")
    private void closeAudits(List<Map<String, Object>> items, Map<String, Object> zone, long sensor) {
        var closed = items.stream().filter(r -> r.get("effectiveTo") != null).map(r -> (String) r.get("assignmentId"))
                .toList();
        if (closed.isEmpty()) {
            return;
        }
        String marks = String.join(",", Collections.nCopies(closed.size(), "?"));
        var args = new ArrayList<Object>(List.of(zone.get("id"), sensor));
        args.addAll(closed);
        var rows = db.jdbc().queryForList(
                "SELECT DISTINCT ON (part->'assignment'->>'assignmentId') part->'assignment'->>'assignmentId' AS assignment_id,o.actor_id,o.operation_id,o.reason,o.applied_at FROM "
                        + db.receipts()
                        + " o CROSS JOIN LATERAL jsonb_array_elements(coalesce(o.before_snapshot->'streams','[]'::jsonb)) part WHERE o.zone_id=? AND o.sensor_id=? AND o.kind IN ('REPLACE','DISABLE') AND part->'assignment'->>'effectiveTo' IS NULL AND part->'assignment'->>'assignmentId' IN ("
                        + marks + ") ORDER BY part->'assignment'->>'assignmentId',o.applied_at DESC",
                args.toArray());
        var byId = new HashMap<String, Map<String, Object>>();
        for (var row : rows) {
            byId.put(s(row.get("assignment_id")),
                    map("status", "RECORDED", "actorId", s(row.get("actor_id")), "operationId",
                            s(row.get("operation_id")), "reason", row.get("reason"), "appliedAt",
                            s(row.get("applied_at"))));
        }
        for (var item : items) {
            if (byId.containsKey(item.get("assignmentId"))) {
                item.put("closeAudit", byId.get(item.get("assignmentId")));
            }
        }
    }
    static Map<String, Object> evidence(Map<String, Object> row, Instant now) {
        Instant received = row.get("received_at") instanceof Timestamp t ? t.toInstant() : null;
        Long age = received == null ? null : Duration.between(received, now).getSeconds();
        String state = received == null
                ? "NEVER_RECORDED"
                : received.isAfter(now)
                        ? "TIME_INCONSISTENT"
                        : !received.isBefore(now.minusSeconds(7200)) ? "RECORDED_RECENTLY" : "RECORDED_OLD";
        return map("assignmentId", s(row.get("id")), "streamId", s(row.get("source_stream_id")), "state", state,
                "readingId", s(row.get("reading_id")), "recordAt", s(row.get("record_at")), "receivedAt",
                s(row.get("received_at")), "acceptedAt", s(row.get("accepted_at")), "latestMeasurementAt",
                s(row.get("latest_measurement_at")), "receiptTimestampBasis",
                "MQTT".equals(row.get("adapter_kind")) ? "SERVER_METRIC_PROCESSING" : "INGEST_ROW_PROCESSING",
                "ageSeconds", age, "thresholdSeconds", 7200, "algorithmVersion", "ZS-AGE-1",
                "dataBasis", row.get("reading_id") == null ? null : row.get("reading_data_basis"));
    }
    static String s(Object v) {
        return v == null ? null : v instanceof Timestamp t ? t.toInstant().toString() : v.toString();
    }
    static Map<String, String> query(Map<String, String[]> request, Set<String> allowed) {
        var result = new HashMap<String, String>();
        request.forEach((k, v) -> {
            if (!allowed.contains(k) || v == null || v.length != 1) {
                throw ZoneSourceFailure.invalid(k);
            }
            result.put(k, v[0]);
        });
        return result;
    }
    static long id(Map<String, String> q, String key, boolean zero, String fallback) {
        return ZoneSourceCodec.id(q.getOrDefault(key, fallback), key, zero);
    }
    static int limit(Map<String, String> q) {
        long n = id(q, "limit", false, "20");
        if (n > 100) {
            throw ZoneSourceFailure.invalid("limit");
        }
        return (int) n;
    }
    static boolean bool(Map<String, String> q, String key) {
        String v = q.getOrDefault(key, "false");
        if (!Set.of("true", "false").contains(v)) {
            throw ZoneSourceFailure.invalid(key);
        }
        return v.equals("true");
    }
    static Map<String, Object> bounded(Map<String, Object> result) {
        if (ZoneSourceCodec.JSON.writeValueAsBytes(result).length > 262144) {
            throw new ZoneSourceFailure(400, "ZS_STATUS_OVERFLOW");
        }
        return result;
    }
}
