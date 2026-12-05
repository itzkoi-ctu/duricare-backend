package ctu.project.duricare.telemetry.source.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import ctu.project.duricare.telemetry.mqtt.repository.MqttSoilRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.telemetry.iotlab.sample.service.SampleService.Permit;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;

/**
 * One transaction per observation. No alert/LLM/network calls. Legacy uniqueness remains authoritative until switch.
 */
@Service
public class IdempotentReadingWriter {
    private final JdbcTemplate jdbc;
    private final SourceSchemaCheck schema;
    private final SourceIdentityProperties properties;
    private final MqttSoilRepository soil;

    public IdempotentReadingWriter(JdbcTemplate jdbc, SourceSchemaCheck schema, SourceIdentityProperties properties) {
        this(jdbc, schema, properties, null);
    }

    @Autowired
    public IdempotentReadingWriter(JdbcTemplate jdbc, SourceSchemaCheck schema, SourceIdentityProperties properties,
            MqttSoilRepository soil) {
        this.jdbc = jdbc;
        this.schema = schema;
        this.properties = properties;
        this.soil = soil;
    }


    public record Acquisition(long streamId, long assignmentId, long sensorId, String source, String externalId,
            double value, Instant recordAt, Instant receivedAt, Instant acceptedAt, UUID receiptId, String timeBasis,
            String assurance, String observedUnit, Long mappingId, Long mappingVersion) {
    }

    public record Result(long readingId, boolean inserted) {
    }

    private record Existing(long id, double value, Instant at, String source, String unit) {
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Result write(Acquisition a) {
        return writeWithinTransaction(a, null);
    }

    /** Only an internal unforgeable run permit can authorize a paused mapping, within the caller's ledger transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public Result writeSample(Acquisition a, Permit permit) {
        if (permit == null) {
            throw new SourceIdentityException(HttpStatus.FORBIDDEN, "SOURCE_SAMPLE_PERMIT_REQUIRED");
        }
        permit.validate(a, jdbc.getDataSource());
        return writeWithinTransaction(a, permit);
    }

    private Result writeWithinTransaction(Acquisition a, Permit permit) {
        if (!properties.metadataEnabled()) {
            throw new SourceIdentityException(HttpStatus.SERVICE_UNAVAILABLE, "SOURCE_METADATA_DISABLED");
        }
        if (properties.scopedWriterEnabled()) {
            schema.requireScoped();
        } else {
            schema.requireExpanded();
            if (!schema.legacyUniquePresent()) {
                throw new SourceIdentityException(HttpStatus.SERVICE_UNAVAILABLE, "SOURCE_LEGACY_WRITER_FORBIDDEN");
            }
        }
        if (!Double.isFinite(a.value()) || a.recordAt() == null || a.receivedAt() == null || a.acceptedAt() == null
                || a.receiptId() == null) {
            throw new SourceIdentityException(HttpStatus.BAD_REQUEST, "SOURCE_OBSERVATION_INVALID");
        }
        if (a.externalId() != null) {
            SourceRegistryService.identifier(a.externalId(), 255);
        }
        String prefix = "\"" + schema.schema() + "\".";
        var streams = jdbc.queryForList("select s.id from " + prefix + "source_stream s join " + prefix
                + "source_provider p on p.id=s.provider_id where s.id=? and s.retired_at is null and p.retired_at is null for update of s",
                a.streamId());
        if (streams.isEmpty()) {
            throw SourceIdentityException.conflict("SOURCE_STREAM_UNAVAILABLE");
        }
        if (soil != null && soil.expanded()) {
            soil.lockAcquisition(a);
        }
        String key = a.externalId() != null ? "external_id=?" : "receipt_id=?";
        Object value = a.externalId() != null ? a.externalId() : a.receiptId();
        var existing = jdbc.query(
                "select id,value,record_at,source,observed_unit from " + prefix
                        + "sensor_reading where source_stream_id=? and " + key,
                (r, n) -> new Existing(r.getLong(1), r.getDouble(2), r.getTimestamp(3).toInstant(), r.getString(4),
                        r.getString(5)),
                a.streamId(), value);
        if (!existing.isEmpty()) {
            return duplicate(existing.get(0), a);
        }
        if (a.source() != null && a.externalId() != null) {
            var legacy = jdbc.queryForList(
                    "select source_stream_id from " + prefix + "sensor_reading where source=? and external_id=?",
                    a.source(), a.externalId());
            for (var row : legacy) {
                if (row.get("source_stream_id") == null) {
                    throw SourceIdentityException.conflict("LEGACY_IDENTITY_AMBIGUOUS");
                }
                if (!properties.scopedWriterEnabled()) {
                    throw SourceIdentityException.conflict("LEGACY_SCOPE_COLLISION");
                }
            }
        }
        if (a.mappingId() != null) {
            var mapping = jdbc.queryForList("select version,source_stream_id,enabled from " + prefix
                    + "iotlab_stream_mapping where id=? for update", a.mappingId());
            if (mapping.size() != 1
                    || (permit == null
                            ? !Boolean.TRUE.equals(mapping.get(0).get("enabled"))
                            : Boolean.TRUE.equals(mapping.get(0).get("enabled")))
                    || !Objects.equals(mapping.get(0).get("version"), a.mappingVersion())
                    || !Objects.equals(mapping.get(0).get("source_stream_id"), a.streamId())) {
                throw SourceIdentityException.conflict("SOURCE_STALE_MAPPING");
            }
        }
        var ids = soil != null && soil.expanded() ? soil.insert(rounded(a), soil.readingBasis(a))
                : jdbc.query("insert into " + prefix
                + "sensor_reading(sensor_id,value,record_at,source,external_id,identity_version,source_stream_id,source_assignment_id,received_at,accepted_at,receipt_id,time_basis,identity_assurance,observed_unit) values(?,?,?,?,?,1,?,?,?,?,?,?,?,?) on conflict do nothing returning id",
                (r, n) -> r.getLong(1), a.sensorId(), a.value(), Timestamp.from(precision(a.recordAt())), a.source(),
                a.externalId(), a.streamId(), a.assignmentId(), Timestamp.from(precision(a.receivedAt())),
                Timestamp.from(precision(a.acceptedAt())), a.receiptId(), a.timeBasis(), a.assurance(),
                a.observedUnit());
        if (ids.isEmpty()) {
            throw SourceIdentityException.conflict("SOURCE_UNEXPECTED_UNIQUENESS_CONFLICT");
        }
        return new Result(ids.get(0), true);
    }


    private static Acquisition rounded(Acquisition a) {
        return new Acquisition(a.streamId(), a.assignmentId(), a.sensorId(), a.source(), a.externalId(), a.value(),
                precision(a.recordAt()), precision(a.receivedAt()), precision(a.acceptedAt()), a.receiptId(),
                a.timeBasis(), a.assurance(), a.observedUnit(), a.mappingId(), a.mappingVersion());
    }

    private Result duplicate(Existing r, Acquisition a) {
        if (Double.compare(r.value(), a.value()) != 0 || !r.at().equals(precision(a.recordAt()))
                || !Objects.equals(r.source(), a.source()) || !Objects.equals(r.unit(), a.observedUnit())) {
            throw SourceIdentityException.conflict("IDENTITY_CONTENT_CONFLICT");
        }
        return new Result(r.id(), false);
    }

    static Instant precision(Instant value) {
        return value.truncatedTo(ChronoUnit.SECONDS).plusNanos(((value.getNano() + 500L) / 1000) * 1000);
    }
}
