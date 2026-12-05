package ctu.project.duricare.telemetry.source.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.Set;
import java.util.TreeSet;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Component;
import org.springframework.beans.factory.annotation.Autowired;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.mqtt.dto.MqttSoilMetric;
import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.source.config.ZoneSourceSettings;
import ctu.project.duricare.telemetry.source.entity.SourceStream;
import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;
import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;
import ctu.project.duricare.telemetry.source.repository.ZoneSourceDatabase;

/** Cross-stream admission on the primary transaction; never used by ingestion. */
@Component
public class ZoneSourceRoutingCoordinator {
    private final ZoneSourceSettings settings;
    private final ZoneSourceDatabase db;
    private final CurrentUserContext users;
    private final EntityManager em;
    private final MqttRoutingValidator mqtt;
    public ZoneSourceRoutingCoordinator(ZoneSourceSettings settings, ZoneSourceDatabase db, CurrentUserContext users,
            EntityManager em) {
        this(settings, db, users, em, null);
    }

    @Autowired
    public ZoneSourceRoutingCoordinator(ZoneSourceSettings settings, ZoneSourceDatabase db, CurrentUserContext users,
            EntityManager em, MqttRoutingValidator mqtt) {
        this.mqtt = mqtt;
        this.settings = settings;
        this.db = db;
        this.users = users;
        this.em = em;
    }
    /** Unforgeable, transaction-bound witness for locks actually acquired by this coordinator. */
    public static final class Locked {
        private final ZoneSourceRoutingCoordinator owner;
        private final Object transaction;
        private final Set<Long> streams, sensors, mappings;
        private Locked(ZoneSourceRoutingCoordinator owner, Set<Long> streams, Set<Long> sensors, Set<Long> mappings) {
            this.owner = owner;
            this.transaction = owner.db.transactionResource();
            this.streams = Set.copyOf(streams);
            this.sensors = Set.copyOf(sensors);
            this.mappings = Set.copyOf(mappings);
        }
        public Set<Long> streams() {
            requireCurrent();
            return streams;
        }
        public Set<Long> sensors() {
            requireCurrent();
            return sensors;
        }
        private void requireCurrent() {
            if (owner.db.transactionResource() != transaction) {
                throw ZoneSourceFailure.conflict("ZS_ASSIGNMENT_CONFLICT");
            }
        }
        public void covers(long stream, long sensor) {
            requireCurrent();
            if (!streams.contains(stream) || !sensors.contains(sensor)) {
                throw ZoneSourceFailure.conflict("ZS_ASSIGNMENT_CONFLICT");
            }
        }
    }
    public void requireBindingLocks(Locked locked, long stream, long mapping) {
        if (locked == null || locked.owner != this) {
            throw ZoneSourceFailure.conflict("ZS_ASSIGNMENT_CONFLICT");
        }
        locked.requireCurrent();
        if (!locked.streams.contains(stream) || !locked.mappings.contains(mapping)) {
            throw ZoneSourceFailure.conflict("ZS_ASSIGNMENT_CONFLICT");
        }
    }
    public boolean enabled() {
        return settings.enabled();
    }
    public Instant now() {
        return db.jdbc().queryForObject("SELECT clock_timestamp()", Timestamp.class).toInstant();
    }
    public <T> T refresh(T entity) {
        if (entity != null) {
            em.refresh(entity);
        }
        return entity;
    }
    public <T> T refreshed(Class<T> type, long id) {
        return refresh(em.getReference(type, id));
    }
    public Locked lock(Collection<Long> requestedStreams, Long requestedSensor, Long extraMapping) {
        settings.requireEnabled();
        db.routingLimits();
        var user = users.getCurrentUser();
        if (user.role() != Role.ADMIN || user.systemInvocation() || user.farmId() != null) {
            throw new ForbiddenException();
        }
        if (db.jdbc()
                .queryForList(
                        "SELECT id FROM " + db.app("app_user")
                                + " WHERE email=? AND role='ADMIN' AND enabled AND farm_id IS NULL FOR SHARE",
                        user.email())
                .size() != 1) {
            throw new ForbiddenException();
        }
        var ids = new TreeSet<Long>(requestedStreams);
        if (ids.isEmpty() || ids.stream().anyMatch(x -> x == null || x <= 0)) {
            throw ZoneSourceFailure.invalid("streamId");
        }
        var sensors = new TreeSet<Long>();
        if (requestedSensor != null) {
            sensors.add(requestedSensor);
        }
        var providers = new TreeSet<Long>();
        var nodes = new TreeSet<Long>();
        var mappingIds = new TreeSet<Long>();
        for (long id : ids) {
            var rows = db.jdbc().queryForList(
                    "SELECT provider_id,node_id FROM " + db.app("source_stream") + " WHERE id=? FOR UPDATE", id);
            if (rows.isEmpty()) {
                throw new ZoneSourceFailure(404, "ZS_SOURCE_NOT_FOUND");
            }
            providers.add(((Number) rows.get(0).get("provider_id")).longValue());
            if (rows.get(0).get("node_id") instanceof Number n) {
                nodes.add(n.longValue());
            }
            db.jdbc()
                    .queryForList("SELECT sensor_id FROM " + db.app("source_assignment")
                            + " WHERE source_stream_id=? ORDER BY version DESC LIMIT 1", Long.class, id)
                    .forEach(sensors::add);
            db.jdbc().queryForList("SELECT id FROM " + db.app("iotlab_stream_mapping") + " WHERE source_stream_id=?",
                    Long.class, id).forEach(mappingIds::add);
        }
        if (extraMapping != null) {
            mappingIds.add(extraMapping);
            db.jdbc()
                    .queryForList(
                            "SELECT s.id FROM " + db.app("sensor") + " s JOIN " + db.app("iotlab_stream_mapping")
                                    + " m ON m.zone_id=s.zone_id AND m.sensor_type=s.type WHERE m.id=?",
                            Long.class, extraMapping)
                    .forEach(sensors::add);
        }
        for (long id : providers) {
            lockRow("source_provider", id, "SHARE");
        }
        for (long id : nodes) {
            lockRow("source_node", id, "SHARE");
        }
        var zones = new TreeSet<Long>();
        for (long id : sensors) {
            var found = db.jdbc().queryForList("SELECT zone_id FROM " + db.app("sensor") + " WHERE id=?", Long.class,
                    id);
            if (found.size() != 1 || found.get(0) == null) {
                throw ZoneSourceFailure.conflict("ZS_TARGET_MISMATCH");
            }
            zones.add(found.get(0));
        }
        for (long id : zones) {
            users.assertZoneIdAccess(id);
            lockRow("zone", id, "SHARE");
        }
        for (long id : sensors) {
            lockRow("sensor", id, "NO KEY UPDATE");
        }
        for (long id : mappingIds) {
            lockRow("iotlab_stream_mapping", id, "UPDATE");
        }
        // Fresh statements AFTER every waiting lock. Never decide membership in the lock SELECT.
        for (long id : sensors) {
            var z = db.jdbc().queryForList("SELECT zone_id FROM " + db.app("sensor") + " WHERE id=?", Long.class, id);
            if (z.size() != 1 || !zones.contains(z.get(0))) {
                throw ZoneSourceFailure.conflict("ZS_TARGET_MISMATCH");
            }
        }
        for (long id : mappingIds) {
            var target = db.jdbc()
                    .queryForList(
                            "SELECT s.id FROM " + db.app("sensor") + " s JOIN " + db.app("iotlab_stream_mapping")
                                    + " m ON m.zone_id=s.zone_id AND m.sensor_type=s.type WHERE m.id=?",
                            Long.class, id);
            if (target.size() != 1 || !sensors.contains(target.get(0))) {
                throw ZoneSourceFailure.conflict("ZS_MAPPING_CONFLICT");
            }
        }
        return new Locked(this, ids, sensors, mappingIds);
    }
    private void lockRow(String table, long id, String mode) {
        if (db.jdbc().queryForList("SELECT id FROM " + db.app(table) + " WHERE id=? FOR " + mode, id).size() != 1) {
            throw ZoneSourceFailure.conflict("ZS_ASSIGNMENT_CONFLICT");
        }
    }
    public boolean mqttSupported(SensorType type) {
        return mqtt == null ? type == SensorType.TEMPERATURE || type == SensorType.HUMIDITY
                || type == SensorType.SOIL_MOISTURE : mqtt.supports(type);
    }

    void mqttAdmission(SourceStream stream, long sensor, String topic) {
        var eligible = db.jdbc().queryForList("SELECT s.id FROM " + db.app("source_stream") + " s JOIN "
                + db.app("source_provider")
                + " p ON p.id=s.provider_id WHERE s.id=? AND p.adapter_kind='MQTT' AND p.config_ref='legacy-mqtt' AND p.retired_at IS NULL AND s.node_id IS NULL AND s.retired_at IS NULL AND s.sensor_type IN ('TEMPERATURE','HUMIDITY','SOIL_MOISTURE','SOIL_PH','SOIL_EC','SOIL_N','SOIL_P','SOIL_K')",
                stream.getId());
        if (eligible.isEmpty()) {
            return;
        }
        if (MqttSoilMetric.forType(stream.getSensorType()).isPresent()) {
            if (mqtt == null) {
                throw SourceIdentityException.conflict("MS_DISABLED");
            }
            mqtt.admitSoil(stream.getId(), sensor, topic);
        }
        // Same predicate as findLegacyMqttRoute across ALL eligible providers; exclude only self.
        var competing = db.jdbc().queryForList("SELECT a.id FROM " + db.app("source_assignment") + " a JOIN "
                + db.app("source_stream") + " s ON s.id=a.source_stream_id JOIN " + db.app("source_provider")
                + " p ON p.id=s.provider_id WHERE p.adapter_kind='MQTT' AND p.config_ref='legacy-mqtt' AND p.retired_at IS NULL AND s.node_id IS NULL AND s.retired_at IS NULL AND a.effective_to IS NULL AND a.mqtt_topic=? AND a.sensor_id=? AND a.source_stream_id<>? LIMIT 1",
                topic, sensor, stream.getId());
        if (!competing.isEmpty()) {
            throw SourceIdentityException.conflict("SOURCE_MQTT_CHANNEL_AMBIGUOUS");
        }
    }
}
