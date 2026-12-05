package ctu.project.duricare.telemetry.iotlab.sample.repository;

import java.util.Objects;

import org.springframework.jdbc.core.JdbcTemplate;

import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.iotlab.sample.exception.SampleFailure;
import ctu.project.duricare.telemetry.iotlab.sample.service.SampleCodec;

/** Exact ordered source locks on the sample connection; no primary JPA access. */
final class SampleRouting {
    private final JdbcTemplate jdbc;
    private final String app;
    private final CurrentUserContext users;
    SampleRouting(JdbcTemplate jdbc, String app, CurrentUserContext users) {
        this.jdbc = jdbc;
        this.app = app;
        this.users = users;
    }
    void zone(String code) {
        var ids = jdbc.queryForList("SELECT farm_id FROM " + app + "zone WHERE code=?", Long.class, code);
        if (ids.size() != 1) {
            throw SampleFailure.conflict("ITS_TARGET_CHANGED");
        }
        users.assertFarmAccess(ids.get(0));
    }
    void lock(SampleCodec.Command c) {
        long stream = c.id("sourceStreamId"), sensor = c.id("sensorId"), mapping = c.id("mappingId");
        var source = jdbc.queryForList("SELECT provider_id,node_id FROM " + app + "source_stream WHERE id=? FOR UPDATE",
                stream);
        if (source.size() != 1) {
            throw SampleFailure.conflict("ITS_TARGET_CHANGED");
        }
        row("source_provider", ((Number) source.get(0).get("provider_id")).longValue(), "SHARE");
        if (!(source.get(0).get("node_id") instanceof Number n)) {
            throw SampleFailure.conflict("ITS_TARGET_CHANGED");
        }
        row("source_node", n.longValue(), "SHARE");
        var zones = jdbc.queryForList("SELECT zone_id FROM " + app + "sensor WHERE id=?", Long.class, sensor);
        if (zones.size() != 1) {
            throw SampleFailure.conflict("ITS_TARGET_CHANGED");
        }
        long zone = zones.get(0);
        row("zone", zone, "SHARE");
        row("sensor", sensor, "NO KEY UPDATE");
        row("iotlab_stream_mapping", mapping, "UPDATE");
        var fresh = jdbc.queryForList("SELECT s.zone_id,z.farm_id,z.code FROM " + app + "sensor s JOIN " + app
                + "zone z ON z.id=s.zone_id WHERE s.id=?", sensor);
        if (fresh.size() != 1 || !Objects.equals(fresh.get(0).get("zone_id"), zone)
                || !c.text("zoneCode").equals(fresh.get(0).get("code"))) {
            throw SampleFailure.conflict("ITS_TARGET_CHANGED");
        }
        users.assertFarmAccess(((Number) fresh.get(0).get("farm_id")).longValue());
        var resolved = jdbc.queryForList(
                "SELECT s.id FROM " + app + "sensor s JOIN " + app
                        + "iotlab_stream_mapping m ON m.zone_id=s.zone_id AND m.sensor_type=s.type WHERE m.id=?",
                Long.class, mapping);
        if (resolved.size() != 1 || resolved.get(0) != sensor) {
            throw SampleFailure.conflict("ITS_TARGET_CHANGED");
        }
        var target = jdbc.queryForList(
                "SELECT source_stream_id,zone_id FROM " + app + "iotlab_stream_mapping WHERE id=?", mapping);
        if (target.size() != 1 || !Objects.equals(target.get(0).get("source_stream_id"), stream)
                || !Objects.equals(target.get(0).get("zone_id"), zone)) {
            throw SampleFailure.conflict("ITS_TARGET_CHANGED");
        }
    }
    private void row(String table, long id, String mode) {
        if (jdbc.queryForList("SELECT id FROM " + app + table + " WHERE id=? FOR " + mode, id).size() != 1) {
            throw SampleFailure.conflict("ITS_TARGET_CHANGED");
        }
    }
}
