package ctu.project.duricare.telemetry.source.service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;

import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.dto.SourceDtos;
import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;
import ctu.project.duricare.telemetry.source.repository.SourceDiscoveryRepository;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;

import static ctu.project.duricare.telemetry.source.dto.SourceDiscoveryDtos.Inventory;
import static ctu.project.duricare.telemetry.source.dto.SourceDiscoveryDtos.Node;
import static ctu.project.duricare.telemetry.source.dto.SourceDiscoveryDtos.Page;
import static ctu.project.duricare.telemetry.source.dto.SourceDiscoveryDtos.Provider;
import static ctu.project.duricare.telemetry.source.dto.SourceDiscoveryDtos.Stream;

/** Bounded database inventory only. No adapter/provider requests. */
@Service
public class SourceDiscoveryService implements ISourceDiscoveryService {
    private final SourceDiscoveryRepository jdbc;
    private final CurrentUserContext users;
    private final FarmVisualSettings visual;
    private final SourceIdentityProperties properties;
    private final SourceSchemaCheck schema;
    private final MqttRoutingValidator mqtt;
    public SourceDiscoveryService(SourceDiscoveryRepository jdbc, CurrentUserContext users, FarmVisualSettings visual,
            SourceIdentityProperties properties, SourceSchemaCheck schema, MqttRoutingValidator mqtt) {
        this.jdbc = jdbc;
        this.users = users;
        this.visual = visual;
        this.properties = properties;
        this.schema = schema;
        this.mqtt = mqtt;
    }
    private String ready() {
        if (users.getCurrentUser().role() != Role.ADMIN) {
            throw new ForbiddenException();
        }
        if (!visual.enabled()) {
            throw new SourceIdentityException(HttpStatus.SERVICE_UNAVAILABLE, "FV_DISABLED");
        }
        if (!properties.metadataEnabled()) {
            throw new SourceIdentityException(HttpStatus.SERVICE_UNAVAILABLE, "SOURCE_METADATA_DISABLED");
        }
        schema.requireExpanded();
        return schema.schema();
    }
    public Inventory<Provider> providers(Map<String, String[]> request) {
        String s = ready();
        var q = query(request, Set.of("afterId", "limit", "adapterKind", "includeRetired"));
        long after = id(q.getOrDefault("afterId", "0"), true);
        int limit = limit(q);
        boolean retired = retired(q);
        String kind = q.get("adapterKind");
        if (kind != null && !Set.of("MQTT", "IOTLAB_HTTP").contains(kind)) {
            throw invalid();
        }
        var args = new ArrayList<Object>(List.of(after));
        String filter = "";
        if (kind != null) {
            filter = " AND adapter_kind=?";
            args.add(kind);
        }
        args.add(limit + 1);
        var found = jdbc.query(
                "SELECT id,code,adapter_kind,display_name,retired_at,config_ref FROM " + s
                        + ".source_provider WHERE id>?" + (!retired ? " AND retired_at IS NULL" : "") + filter
                        + " ORDER BY id LIMIT ?",
                (rs, n) -> new Provider(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        instant(rs, "retired_at"),
                        legacy(rs.getString(3), rs.getString(6)) ? "LEGACY_CONFIGURED" : "REGISTRY_ONLY"),
                args.toArray());
        boolean more = found.size() > limit;
        var page = found.stream().limit(limit).toList();
        return result(new Inventory<>(page, new Page(limit, more ? page.get(page.size() - 1).id() : null)));
    }
    private static final String SELECT = """
     SELECT s.id,s.provider_id,s.node_id,s.external_namespace,s.external_id,s.sensor_type,s.retired_at,
       p.code,p.adapter_kind,p.display_name,p.retired_at AS provider_retired,p.config_ref,
       n.kind AS node_kind,n.external_id AS node_external,n.display_name AS node_name,n.retired_at AS node_retired,
       a.id AS assignment_id,a.version,a.sensor_id,a.zone_id,a.farm_id,a.effective_from,a.effective_to,a.expected_unit,a.mqtt_topic,
       EXISTS(SELECT 1 FROM __S__.iotlab_stream_mapping m WHERE m.source_stream_id=s.id) AS bound
     FROM __S__.source_stream s JOIN __S__.source_provider p ON p.id=s.provider_id
     LEFT JOIN __S__.source_node n ON n.id=s.node_id
     LEFT JOIN LATERAL (SELECT * FROM __S__.source_assignment WHERE source_stream_id=s.id ORDER BY version DESC LIMIT 1) a ON true
     """;
    private String selection(String schema) {
        return SELECT.replace("__S__", schema).replace("SELECT s.id", "SELECT "
                + (mqtt.expanded() ? "s.data_basis" : "'UNSPECIFIED'::text") + " AS data_basis,s.id");
    }

    public Inventory<Stream> streams(Map<String, String[]> request) {
        String s = ready();
        var q = query(request, Set.of("afterId", "limit", "providerId", "nodeId", "sensorType", "includeRetired"));
        long after = id(q.getOrDefault("afterId", "0"), true);
        int limit = limit(q);
        var args = new ArrayList<Object>(List.of(after));
        var where = new StringBuilder(" WHERE s.id>?");
        if (!retired(q)) {
            where.append(" AND s.retired_at IS NULL AND p.retired_at IS NULL AND n.retired_at IS NULL");
        }
        for (String key : List.of("providerId", "nodeId")) {
            if (q.containsKey(key)) {
                where.append(key.equals("providerId") ? " AND s.provider_id=?" : " AND s.node_id=?");
                args.add(id(q.get(key), false));
            }
        }
        if (q.containsKey("sensorType")) {
            try {
                SensorType.valueOf(q.get("sensorType"));
            } catch (RuntimeException bad) {
                throw invalid();
            }
            where.append(" AND s.sensor_type=?");
            args.add(q.get("sensorType"));
        }
        args.add(limit + 1);
        var found = jdbc.query(selection(s) + where + " ORDER BY s.id LIMIT ?", (rs, n) -> stream(rs),
                args.toArray());
        boolean more = found.size() > limit;
        var page = found.stream().limit(limit).toList();
        return result(new Inventory<>(page, new Page(limit, more ? page.get(page.size() - 1).id() : null)));
    }
    public Stream detail(String id, Map<String, String[]> request) {
        String s = ready();
        query(request, Set.of());
        var rows = jdbc.query(selection(s) + " WHERE s.id=?", (rs, n) -> stream(rs), id(id, false));
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("Source stream not found");
        }
        return result(rows.get(0));
    }
    public Map<String, Object> contract(Map<String, String[]> request) {
        ready();
        query(request, Set.of());
        var levels = mqtt.topicFilter().split("/", -1);
        var contract = new java.util.LinkedHashMap<String, Object>(Map.of("grammar", "THREE_LEVEL_EXACT_ZONE", "namespace", levels[0], "messageKind", levels[2],
                "zoneFilter", levels[1], "zoneCaseSensitive", true, "publisherAuthentication",
                "NOT_ESTABLISHED_BY_TOPIC_VALIDATION", "legacyUnsignedAccepted", true, "sourceMetadataEnabled",
                properties.metadataEnabled(), "scopedWriterEnabled", properties.scopedWriterEnabled()));
        contract.put("mqttSoilEnabled", mqtt.soilEnabled());
        contract.put("mqttSoilReady", mqtt.soilReady());
        contract.put("mqttSoilSupportedTypes", java.util.Arrays.stream(
                ctu.project.duricare.telemetry.mqtt.dto.MqttSoilMetric.values()).map(m -> m.type().name()).toList());
        contract.put("mqttSoilCanonicalUnits", java.util.Arrays.stream(
                ctu.project.duricare.telemetry.mqtt.dto.MqttSoilMetric.values()).collect(java.util.stream.Collectors
                        .toMap(m -> m.type().name(), m -> m.unit())));
        return result(contract);
    }
    private Stream stream(ResultSet r) throws SQLException {
        long sid = r.getLong("id"), pid = r.getLong("provider_id");
        Long nodeId = r.getObject("node_id", Long.class);
        String kind = r.getString("adapter_kind");
        SensorType type = SensorType.valueOf(r.getString("sensor_type"));
        var p = new SourceDtos.ProviderResponse(pid, r.getString("code"), kind, r.getString("display_name"),
                instant(r, "provider_retired"));
        var n = nodeId == null
                ? null
                : new Node(nodeId, pid, r.getString("node_kind"), r.getString("node_external"),
                        r.getString("node_name"), instant(r, "node_retired"));
        Long aid = r.getObject("assignment_id", Long.class);
        long version = aid == null ? 0 : r.getLong("version");
        var a = aid == null || r.getTimestamp("effective_to") != null
                ? null
                : new SourceDtos.AssignmentResponse(aid, sid, version, r.getLong("sensor_id"), r.getLong("zone_id"),
                        r.getLong("farm_id"), type, instant(r, "effective_from"), null, r.getString("expected_unit"),
                        r.getString("mqtt_topic"));
        String support = "REGISTRY_ONLY", namespace = r.getString("external_namespace");
        boolean active = instant(r, "retired_at") == null && p.retiredAt() == null
                && (n == null || n.retiredAt() == null);
        if (active && legacy(kind, r.getString("config_ref"))) {
            if (kind.equals("IOTLAB_HTTP") && r.getBoolean("bound")) {
                support = "IOTLAB_BOUND_MAPPING";
            }
            if (kind.equals("MQTT") && nodeId == null && namespace.startsWith("TOPIC:")
                    && mqtt.supports(type) && (ctu.project.duricare.telemetry.mqtt.dto.MqttSoilMetric.forType(type).isEmpty()
                            || !"UNSPECIFIED".equals(r.getString("data_basis")))) {
                String topic = namespace.substring(6);
                String[] parts = topic.split("/", -1);
                if (parts.length == 3 && mqtt.rejection(topic, parts[1]) == null) {
                    support = "LEGACY_MQTT_COMPATIBLE";
                }
            }
        }
        return new Stream(sid, pid, nodeId, namespace, r.getString("external_id"), type, instant(r, "retired_at"), p, n,
                version, a, support, r.getString("data_basis"));
    }
    private static boolean legacy(String kind, String ref) {
        return kind.equals("MQTT") && "legacy-mqtt".equals(ref)
                || kind.equals("IOTLAB_HTTP") && "legacy-iotlab".equals(ref);
    }
    private static Instant instant(ResultSet r, String key) throws SQLException {
        var t = r.getTimestamp(key);
        return t == null ? null : t.toInstant();
    }
    private static Map<String, String> query(Map<String, String[]> request, Set<String> allowed) {
        var q = new HashMap<String, String>();
        request.forEach((k, v) -> {
            if (!allowed.contains(k) || v.length != 1) {
                throw invalid();
            }
            q.put(k, v[0]);
        });
        return q;
    }
    private static long id(String value, boolean zero) {
        try {
            if (value == null || !value.matches("0|[1-9][0-9]{0,18}")) {
                throw invalid();
            }
            long n = Long.parseLong(value);
            if (n < 0 || !zero && n == 0) {
                throw invalid();
            }
            return n;
        } catch (NumberFormatException bad) {
            throw invalid();
        }
    }
    private static int limit(Map<String, String> q) {
        long n = id(q.getOrDefault("limit", "20"), false);
        if (n > 100) {
            throw invalid();
        }
        return (int) n;
    }
    private static boolean retired(Map<String, String> q) {
        String v = q.getOrDefault("includeRetired", "false");
        if (!v.equals("true") && !v.equals("false")) {
            throw invalid();
        }
        return v.equals("true");
    }
    private static SourceIdentityException invalid() {
        return new SourceIdentityException(HttpStatus.BAD_REQUEST, "SOURCE_REQUEST_INVALID");
    }
    private static <T> T result(T value) {
        return value;
    }
}
