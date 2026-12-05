package ctu.project.duricare.telemetry.source.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.iotlab.service.IotLabSourceBindingService;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.config.ZoneSourceSettings;
import ctu.project.duricare.telemetry.source.dto.SourceDtos;
import ctu.project.duricare.telemetry.source.entity.SourceNode;
import ctu.project.duricare.telemetry.source.entity.SourceProvider;
import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;
import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceCatalog;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceDatabase;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceSqlDiagnostics;

/** Commands reuse existing registry/routing/binding in the one managed transaction. */
@Service
@RequiredArgsConstructor
public class ZoneSourceService implements IZoneSourceService {
    private final ZoneSourceSettings settings;
    private final ZoneSourceDatabase db;
    private final ZoneSourceCatalog catalog;
    private final CurrentUserContext users;
    private final SourceIdentityProperties identity;
    private final FarmVisualSettings visual;
    private final SourceRegistryService registry;
    private final SourceRoutingService routing;
    private final IotLabSourceBindingService binding;
    private final ZoneSourceRoutingCoordinator coordination;

    void configuration() {
        settings.requireEnabled();
        if (!identity.metadataEnabled() || identity.scopedWriterEnabled() || !visual.enabled()) {
            throw new ZoneSourceFailure(503, "ZS_SCHEMA_NOT_READY");
        }
        db.requirePoolBound();
    }
    void ready() {
        configuration();
        catalog.requireReady();
    }
    private void admin() {
        var u = users.getCurrentUser();
        if (u.role() != Role.ADMIN || u.systemInvocation() || u.farmId() != null) {
            throw new ForbiddenException();
        }
    }
    private long actor(boolean lock) {
        admin();
        var ids = db.jdbc().queryForList("SELECT id FROM " + db.app("app_user")
                + " WHERE email=? AND role='ADMIN' AND enabled AND farm_id IS NULL" + (lock ? " FOR SHARE" : ""),
                Long.class, users.getCurrentUser().email());
        if (ids.size() != 1) {
            throw new ForbiddenException();
        }
        return ids.get(0);
    }
    @Override
    public Applied command(ZoneSourceCodec.Command command) {
        try (var sqlDiagnostics = ZoneSourceSqlDiagnostics.suppressSqlCauses()) {
            return applyCommand(command);
        }
    }
    private Applied applyCommand(ZoneSourceCodec.Command command) {
        admin();
        configuration();
        long actor = db.transaction(true, () -> actor(false));
        try {
            return db.transaction(false, () -> {
                ready();
                db.jdbc().queryForObject("SELECT pg_advisory_xact_lock(?)", Object.class,
                        ZoneSourceCodec.lock(actor, command.operationId()));
                var previous = stored(actor, command.operationId());
                if (actor(true) != actor) {
                    throw new ForbiddenException();
                }
                if (previous != null) {
                    if (!previous.hash().equals(command.hash())) {
                        throw ZoneSourceFailure.conflict("ZS_OPERATION_BODY_CONFLICT");
                    }
                    var receipt = new LinkedHashMap<>(previous.receipt());
                    receipt.put("replayed", true);
                    return new Applied(receipt, true);
                }
                var receipt = apply(command);
                if (ZoneSourceCodec.JSON.writeValueAsBytes(receipt).length > 32768) {
                    throw ZoneSourceFailure.invalid("$request");
                }
                db.jdbc().update("INSERT INTO " + db.receipts()
                        + "(actor_id,operation_id,contract_version,kind,request_sha256,reason,applied_at,zone_id,sensor_id,before_snapshot,after_snapshot,effects) VALUES(?,?,'ZS-1',?,decode(?,'hex'),?,?,?,?,?::jsonb,?::jsonb,?::jsonb)",
                        actor, command.operationId(), command.kind(), command.hash(), command.text("reason"),
                        Timestamp.from(Instant.parse((String) receipt.get("appliedAt"))),
                        receipt.get("zoneId") == null ? null : Long.valueOf((String) receipt.remove("zoneId")),
                        receipt.get("sensorId") == null ? null : Long.valueOf((String) receipt.remove("sensorId")),
                        ZoneSourceCodec.JSON.writeValueAsString(receipt.get("before")),
                        ZoneSourceCodec.JSON.writeValueAsString(receipt.get("after")),
                        ZoneSourceCodec.JSON.writeValueAsString(receipt.get("effects")));
                return new Applied(receipt, false);
            });
        } catch (SourceIdentityException e) {
            throw mapped(e);
        }
    }
    @Override
    public Map<String, Object> operation(UUID id) {
        admin();
        configuration();
        return db.transaction(true, () -> {
            ready();
            var row = stored(actor(false), id);
            if (row == null) {
                throw new ZoneSourceFailure(404, "ZS_OPERATION_NOT_FOUND");
            }
            return row.receipt();
        });
    }
    private record Stored(String hash, Map<String, Object> receipt) {
    }
    private Stored stored(long actor, UUID id) {
        var rows = db.jdbc().query(
                "SELECT encode(request_sha256,'hex'),kind,reason,applied_at,before_snapshot::text,after_snapshot::text,effects::text FROM "
                        + db.receipts() + " WHERE actor_id=? AND operation_id=?",
                (r, n) -> {
                    var result = map("operationId", id.toString(), "kind", r.getString(2), "appliedAt",
                            r.getTimestamp(4).toInstant().toString(), "reason", r.getString(3), "resultSemantics",
                            "HISTORICAL_APPLIED", "before", ZoneSourceCodec.readTree(r.getString(5)), "after",
                            ZoneSourceCodec.readTree(r.getString(6)), "effects",
                            ZoneSourceCodec.readTree(r.getString(7)), "replayed", false);
                    return new Stored(r.getString(1), result);
                }, actor, id);
        return rows.isEmpty() ? null : rows.get(0);
    }
    private Map<String, Object> apply(ZoneSourceCodec.Command c) {
        Map<String, Object> before = new LinkedHashMap<>(), after = new LinkedHashMap<>();
        boolean closed = false, opened = false, pollChanged = false, mqtt = false;
        Long zoneId = null, sensorId = null;
        Instant at;
        if (c.kind().startsWith("REGISTER_")) {
            registryParents(c);
            if (c.kind().equals("REGISTER_NODE")) {
                var n = registry.createNode(new SourceDtos.NodeRequest(c.id("providerId"), c.text("nodeKind"),
                        c.text("externalId"), c.text("displayName")));
                after = map("id", n.id().toString(), "providerId", n.providerId().toString(), "kind", n.kind(),
                        "externalId", n.externalId(), "displayName", n.displayName());
            } else {
                var s = registry.createReceiptedStream(new SourceDtos.StreamRequest(c.id("providerId"), c.nullableId("nodeId"),
                        c.text("mqttTopic"), c.text("externalId"), SensorType.valueOf(c.text("sensorType"))),
                        c.text("dataBasis"));
                after = map("id", s.id().toString(), "providerId", s.providerId().toString(), "nodeId",
                        s.nodeId() == null ? null : s.nodeId().toString(), "externalNamespace", s.externalNamespace(),
                        "externalId", s.externalId(), "sensorType", s.sensorType().name());
                after.put("dataBasis", registry.dataBasis(s.id()));
            }
            at = coordination.now();
        } else {
            sensorId = c.id("sensorId");
            users.assertZoneAccess(c.text("zoneCode"));
            var targets = db.jdbc().queryForList(
                    "SELECT s.id,s.zone_id,z.farm_id,z.code,s.unit,s.type FROM " + db.app("sensor") + " s JOIN "
                            + db.app("zone") + " z ON z.id=s.zone_id WHERE s.id=? AND z.code=?",
                    sensorId, c.text("zoneCode"));
            if (targets.size() != 1) {
                throw ZoneSourceFailure.conflict("ZS_TARGET_MISMATCH");
            }
            zoneId = ((Number) targets.get(0).get("zone_id")).longValue();
            var streams = new TreeSet<Long>();
            if (c.body().containsKey("oldStreamId")) {
                streams.add(c.id("oldStreamId"));
            }
            if (c.body().containsKey("newStreamId")) {
                streams.add(c.id("newStreamId"));
            }
            if (c.kind().equals("REPLACE") && c.id("oldStreamId") == c.id("newStreamId")) {
                throw ZoneSourceFailure.invalid("newStreamId");
            }
            var locks = coordination.lock(streams, sensorId, c.nullableId("mappingId"));
            var target = db.jdbc().queryForList("SELECT s.zone_id,z.code,z.farm_id,s.unit,s.type FROM "
                    + db.app("sensor") + " s JOIN " + db.app("zone") + " z ON z.id=s.zone_id WHERE s.id=?", sensorId);
            if (target.size() != 1 || !c.text("zoneCode").equals(target.get(0).get("code"))
                    || !zoneId.equals(((Number) target.get(0).get("zone_id")).longValue())
                    || number(targets.get(0), "farm_id") != number(target.get(0), "farm_id")) {
                throw ZoneSourceFailure.conflict("ZS_TARGET_MISMATCH");
            }
            var beforeState = snapshotState(streams, c.nullableId("mappingId"));
            before = map("streams", beforeState.streams());
            var enabledBefore = beforeState.pollStates();
            if (c.body().containsKey("mappingId")) {
                before.put("selectedMapping", beforeState.selectedMapping());
            }
            Map<String, Object> newStream = null;
            Map<String, Object> latest = null;
            Long mapping = null;
            boolean bind = false;
            if (!c.kind().equals("DISABLE")) {
                newStream = stream(c.id("newStreamId"));
                latest = latest(c.id("newStreamId"));
                checkExpected(c, latest);
                if (latest != null && "IOTLAB_HTTP".equals(newStream.get("adapter_kind"))
                        && !sensorId.equals(number(latest, "sensor_id"))) {
                    throw ZoneSourceFailure.conflict("ZS_HANDOFF_REVIEW_REQUIRED");
                }
                if (latest != null && latest.get("effective_to") == null
                        && !Objects.equals(sensorId, number(latest, "sensor_id"))) {
                    throw ZoneSourceFailure.conflict("ZS_ASSIGNMENT_CONFLICT");
                }
                if (c.kind().equals("REPLACE") && latest != null && latest.get("effective_to") == null) {
                    throw ZoneSourceFailure.conflict("ZS_ASSIGNMENT_CONFLICT");
                }
                if (!Objects.equals(c.text("expectedUnit"), target.get(0).get("unit"))
                        && c.text("expectedUnit") != null) {
                    throw ZoneSourceFailure.conflict("ZS_UNIT_MISMATCH");
                }
                if (!Objects.equals(newStream.get("sensor_type"), target.get(0).get("type"))) {
                    throw ZoneSourceFailure.conflict("ZS_TARGET_MISMATCH");
                }
                mqtt = "MQTT".equals(newStream.get("adapter_kind"));
                boolean iot = "IOTLAB_HTTP".equals(newStream.get("adapter_kind"));
                if (newStream.get("retired_at") != null || newStream.get("provider_retired") != null
                        || newStream.get("node_retired") != null) {
                    throw ZoneSourceFailure.conflict("ZS_SOURCE_RETIRED");
                }
                if (mqtt) {
                    if (!"legacy-mqtt".equals(newStream.get("config_ref")) || newStream.get("node_id") != null
                            || !coordination.mqttSupported(SensorType.valueOf((String) newStream.get("sensor_type")))
                            || c.bool("reactivatePolling") || c.text("expectedExternalSensorId") != null
                            || c.text("mqttTopic") == null) {
                        throw ZoneSourceFailure.conflict("ZS_TRANSPORT_MISMATCH");
                    }
                    for (String key : List.of("mappingId", "expectedMappingVersion", "bindIfUnbound")) {
                        if (c.body().containsKey(key)) {
                            throw ZoneSourceFailure.invalid(key);
                        }
                    }
                } else if (iot) {
                    if (!"legacy-iotlab".equals(newStream.get("config_ref")) || c.text("mqttTopic") != null
                            || newStream.get("node_id") == null) {
                        throw ZoneSourceFailure.conflict("ZS_TRANSPORT_MISMATCH");
                    }
                    for (String key : List.of("mappingId", "expectedMappingVersion", "bindIfUnbound")) {
                        if (!c.body().containsKey(key)) {
                            throw ZoneSourceFailure.invalid(key);
                        }
                    }
                    mapping = c.id("mappingId");
                    var rows = db.jdbc()
                            .queryForList("SELECT * FROM " + db.app("iotlab_stream_mapping") + " WHERE id=?", mapping);
                    if (rows.size() != 1) {
                        throw ZoneSourceFailure.conflict("ZS_MAPPING_CONFLICT");
                    }
                    var m = rows.get(0);
                    if (c.id("expectedMappingVersion") != number(m, "version") || !zoneId.equals(number(m, "zone_id"))
                            || !newStream.get("external_id").equals(String.valueOf(m.get("stream_id")))
                            || !newStream.get("node_external").equals(String.valueOf(m.get("station_id")))
                            || !"STATION".equals(newStream.get("node_kind"))
                            || !Objects.equals(c.text("expectedExternalSensorId"),
                                    m.get("expected_sensor_id") == null ? null : m.get("expected_sensor_id").toString())
                            || !Objects.equals(c.text("expectedUnit"), m.get("expected_unit"))) {
                        throw ZoneSourceFailure.conflict("ZS_MAPPING_CONFLICT");
                    }
                    bind = m.get("source_stream_id") == null;
                    if (bind && (!c.bool("bindIfUnbound") || Boolean.TRUE.equals(m.get("enabled")))
                            || !bind && !Objects.equals(number(m, "source_stream_id"), c.id("newStreamId"))) {
                        throw ZoneSourceFailure.conflict("ZS_MAPPING_CONFLICT");
                    }
                } else {
                    throw ZoneSourceFailure.conflict("ZS_TRANSPORT_MISMATCH");
                }
            }
            if (!c.kind().equals("ASSIGN")) {
                var old = latest(c.id("oldStreamId"));
                if (old == null || old.get("effective_to") != null || number(old, "id") != c.id("oldAssignmentId")
                        || number(old, "version") != c.id("oldExpectedVersion")
                        || !sensorId.equals(number(old, "sensor_id"))) {
                    throw ZoneSourceFailure.conflict("ZS_ASSIGNMENT_CONFLICT");
                }
                mqtt |= "MQTT".equals(stream(c.id("oldStreamId")).get("adapter_kind"));
            }
            at = coordination.now();
            if (!c.kind().equals("ASSIGN")) {
                routing.disablePrepared(c.id("oldStreamId"), c.id("oldExpectedVersion"), locks, at);
                closed = true;
            }
            if (!c.kind().equals("DISABLE")) {
                if (latest != null && number(latest, "version") == Long.MAX_VALUE) {
                    throw ZoneSourceFailure.conflict("ZS_VERSION_EXHAUSTED");
                }
                var request = new SourceDtos.AssignmentRequest(sensorId, c.id("newExpectedVersion"),
                        c.text("expectedUnit"), c.text("expectedExternalSensorId"), c.text("mqttTopic"),
                        c.text("reason"), c.bool("reactivatePolling"));
                var result = routing.assignPrepared(c.id("newStreamId"), request, locks, at);
                opened = latest == null || !Objects.equals(number(latest, "id"), result.id());
                if (bind) {
                    binding.bindPrepared(mapping, c.id("newStreamId"), c.id("expectedMappingVersion"), locks);
                    if (c.bool("reactivatePolling")) {
                        routing.assignPrepared(c.id("newStreamId"),
                                new SourceDtos.AssignmentRequest(sensorId, result.version(), request.expectedUnit(),
                                        request.expectedExternalSensorId(), null, request.reason(), true),
                                locks, at);
                    }
                }
            }
            var afterState = snapshotState(streams, c.nullableId("mappingId"));
            after = map("streams", afterState.streams());
            if (c.body().containsKey("mappingId")) {
                after.put("selectedMapping", afterState.selectedMapping());
            }
            pollChanged = !enabledBefore.equals(afterState.pollStates());
        }
        var receipt = map("operationId", c.operationId().toString(), "kind", c.kind(), "appliedAt", at.toString(),
                "reason", c.text("reason"), "resultSemantics", "HISTORICAL_APPLIED", "before", before, "after", after,
                "effects", map("assignmentClosed", closed, "assignmentOpened", opened, "pollingStateChanged",
                        pollChanged, "legacyMqttMayContinue", mqtt, "deviceOrBrokerStopped", false),
                "replayed", false);
        if (zoneId != null) {
            receipt.put("zoneId", zoneId.toString());
        }
        if (sensorId != null) {
            receipt.put("sensorId", sensorId.toString());
        }
        return receipt;
    }
    private void registryParents(ZoneSourceCodec.Command c) {
        var providers = db.jdbc().queryForList(
                "SELECT retired_at FROM " + db.app("source_provider") + " WHERE id=? FOR SHARE", c.id("providerId"));
        if (providers.isEmpty()) {
            throw new ZoneSourceFailure(404, "ZS_SOURCE_NOT_FOUND");
        }
        if (providers.get(0).get("retired_at") != null) {
            throw ZoneSourceFailure.conflict("ZS_SOURCE_RETIRED");
        }
        coordination.refreshed(SourceProvider.class, c.id("providerId"));
        if (c.body().get("nodeId") != null) {
            var nodes = db.jdbc().queryForList(
                    "SELECT provider_id,retired_at FROM " + db.app("source_node") + " WHERE id=? FOR SHARE",
                    c.id("nodeId"));
            if (nodes.isEmpty()) {
                throw new ZoneSourceFailure(404, "ZS_SOURCE_NOT_FOUND");
            }
            if (nodes.get(0).get("retired_at") != null) {
                throw ZoneSourceFailure.conflict("ZS_SOURCE_RETIRED");
            }
            if (number(nodes.get(0), "provider_id") != c.id("providerId")) {
                throw ZoneSourceFailure.conflict("ZS_TARGET_MISMATCH");
            }
            coordination.refreshed(SourceNode.class, c.id("nodeId"));
        }
    }
    private void checkExpected(ZoneSourceCodec.Command c, Map<String, Object> latest) {
        long version = latest == null ? 0 : number(latest, "version");
        String state = latest == null ? "NONE" : latest.get("effective_to") == null ? "OPEN" : "CLOSED";
        if (version != c.id("newExpectedVersion") || !Objects.equals(c.text("expectedCurrentState"), state) || !Objects
                .equals(c.nullableId("expectedCurrentAssignmentId"), latest == null ? null : number(latest, "id"))) {
            throw ZoneSourceFailure.conflict("ZS_ASSIGNMENT_CONFLICT");
        }
    }
    private Map<String, Object> latest(long id) {
        var rows = db.jdbc().queryForList("SELECT id,version,sensor_id,effective_to FROM " + db.app("source_assignment")
                + " WHERE source_stream_id=? ORDER BY version DESC LIMIT 1", id);
        return rows.isEmpty() ? null : rows.get(0);
    }
    private Map<String, Object> stream(long id) {
        var rows = db.jdbc().queryForList(
                "SELECT s.*,p.adapter_kind,p.config_ref,p.retired_at AS provider_retired,n.retired_at AS node_retired,n.kind AS node_kind,n.external_id AS node_external FROM "
                        + db.app("source_stream") + " s JOIN " + db.app("source_provider")
                        + " p ON p.id=s.provider_id LEFT JOIN " + db.app("source_node")
                        + " n ON n.id=s.node_id WHERE s.id=?",
                id);
        if (rows.size() != 1) {
            throw new ZoneSourceFailure(404, "ZS_SOURCE_NOT_FOUND");
        }
        return rows.get(0);
    }
    private record SnapshotState(List<Map<String, Object>> streams, Map<String, Object> selectedMapping,
            Map<Long, Boolean> pollStates) {
    }
    /** One statement per phase; the before and after snapshots remain separate fresh reads. */
    private SnapshotState snapshotState(Set<Long> streams, Long selected) {
        String placeholders = String.join(",", Collections.nCopies(streams.size(), "?"));
        var args = new ArrayList<Object>(streams);
        args.addAll(streams);
        args.add(selected);
        var rows = db.jdbc().queryForList(
                """
                SELECT 'assignment' AS kind,a.source_stream_id AS stream_id,a.id,a.version,a.sensor_id,a.zone_id,a.farm_id,
                       a.effective_from,a.effective_to,a.expected_unit,a.expected_external_sensor_id,a.mqtt_topic,
                       NULL::boolean AS enabled,NULL::bigint AS provider_id,NULL::bigint AS source_stream_id
                  FROM (SELECT DISTINCT ON (source_stream_id) * FROM %s WHERE source_stream_id IN (%s)
                        ORDER BY source_stream_id,version DESC) a
                UNION ALL
                SELECT 'mapping',m.source_stream_id,m.id,m.version,NULL::bigint,NULL::bigint,NULL::bigint,
                       NULL::timestamptz,NULL::timestamptz,NULL::varchar,NULL::varchar,NULL::varchar,
                       m.enabled,m.provider_id,m.source_stream_id
                  FROM %s m WHERE m.source_stream_id IN (%s) OR m.id=?
                """
                        .formatted(db.app("source_assignment"), placeholders, db.app("iotlab_stream_mapping"),
                                placeholders),
                args.toArray());
        var assignments = new HashMap<Long, Map<String, Object>>();
        var mappings = new HashMap<Long, Map<String, Object>>();
        var polling = new TreeMap<Long, Boolean>();
        Map<String, Object> selectedMapping = null;
        for (var row : rows) {
            boolean assignment = "assignment".equals(row.get("kind"));
            var data = new LinkedHashMap<String, Object>();
            var keys = assignment
                    ? List.of("id", "version", "sensor_id", "zone_id", "farm_id", "effective_from", "effective_to",
                            "expected_unit", "expected_external_sensor_id", "mqtt_topic")
                    : List.of("id", "version", "enabled", "provider_id", "source_stream_id");
            for (String key : keys) {
                data.put(key, row.get(key));
            }
            var exposed = publicRow(data, assignment);
            if (assignment) {
                assignments.put(number(row, "stream_id"), exposed);
            } else {
                if (row.get("stream_id") instanceof Number stream) {
                    mappings.put(stream.longValue(), exposed);
                }
                if (Objects.equals(selected, number(row, "id"))) {
                    selectedMapping = exposed;
                }
                polling.put(number(row, "id"), Boolean.TRUE.equals(row.get("enabled")));
            }
        }
        var result = new ArrayList<Map<String, Object>>();
        for (long id : streams) {
            result.add(
                    map("streamId", Long.toString(id), "assignment", assignments.get(id), "mapping", mappings.get(id)));
        }
        return new SnapshotState(result, selectedMapping, polling);
    }
    private static Map<String, Object> publicRow(Map<String, Object> row, boolean assignment) {
        var r = new LinkedHashMap<String, Object>();
        row.forEach((k, v) -> {
            String key = assignment && k.equals("id") ? "assignmentId" : k;
            for (int i = key.indexOf('_'); i >= 0; i = key.indexOf('_')) {
                key = key.substring(0, i) + Character.toUpperCase(key.charAt(i + 1)) + key.substring(i + 2);
            }
            r.put(key, v instanceof Number ? v.toString() : v instanceof Timestamp t ? t.toInstant().toString() : v);
        });
        return r;
    }
    static long number(Map<String, Object> row, String key) {
        return ((Number) row.get(key)).longValue();
    }
    static LinkedHashMap<String, Object> map(Object... values) {
        var r = new LinkedHashMap<String, Object>();
        for (int i = 0; i < values.length; i += 2) {
            r.put((String) values[i], values[i + 1]);
        }
        return r;
    }
    private static ZoneSourceFailure mapped(SourceIdentityException e) {
        if (e.getStatusCode().value() == 503) {
            return new ZoneSourceFailure(503, "ZS_SCHEMA_NOT_READY");
        }
        String reason = e.getReason() == null ? "" : e.getReason();
        String code = reason.contains("MQTT_CHANNEL_AMBIGUOUS")
                ? "ZS_MQTT_CHANNEL_AMBIGUOUS"
                : reason.contains("IOTLAB_STREAM_ADDRESS_AMBIGUOUS")
                        ? "ZS_IDENTITY_CONFLICT"
                        : reason.contains("RETIRED")
                                ? "ZS_SOURCE_RETIRED"
                                : reason.contains("UNIT")
                                        ? "ZS_UNIT_MISMATCH"
                                        : reason.contains("TIME")
                                                ? "ZS_ASSIGNMENT_TIME"
                                                : e.getStatusCode().value() == 400
                                                        ? "ZS_REQUEST_INVALID"
                                                        : "ZS_ASSIGNMENT_CONFLICT";
        return new ZoneSourceFailure(e.getStatusCode().value(), code);
    }
}
