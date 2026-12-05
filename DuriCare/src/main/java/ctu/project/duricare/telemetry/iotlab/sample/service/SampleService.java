package ctu.project.duricare.telemetry.iotlab.sample.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;

import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.telemetry.iotlab.client.IotLabClient;
import ctu.project.duricare.telemetry.iotlab.client.ObservationResultParser;
import ctu.project.duricare.telemetry.iotlab.sample.client.SampleTransport;
import ctu.project.duricare.telemetry.iotlab.sample.exception.SampleFailure;
import ctu.project.duricare.telemetry.iotlab.sample.repository.SampleStore;
import ctu.project.duricare.telemetry.iotlab.service.IotLabExecutionGate;
import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;
import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;
import ctu.project.duricare.telemetry.source.service.IdempotentReadingWriter;

@Service
public class SampleService implements ISampleService {
    private final SampleStore store;
    private final SampleTransport transport;
    private final IdempotentReadingWriter writer;
    private final IotLabExecutionGate gate;
    public SampleService(SampleStore store, SampleTransport transport, IdempotentReadingWriter writer,
            IotLabExecutionGate gate) {
        this.store = store;
        this.transport = transport;
        this.writer = writer;
        this.gate = gate;
    }
    /** Constructor inaccessible to callers; durable secret and current DB transaction are required too. */
    public static final class Permit {
        private final SampleStore store;
        private final SampleStore.Admission admission;
        private Permit(SampleStore store, SampleStore.Admission a) {
            this.store = store;
            this.admission = a;
        }
        public void validate(IdempotentReadingWriter.Acquisition value, DataSource writerDataSource) {
            store.requireTransaction(writerDataSource);
            if (!TransactionSynchronizationManager.isActualTransactionActive()) {
                throw new SampleFailure(503, "ITS_STORE_UNAVAILABLE");
            }
            var c = admission.command();
            if (value.streamId() != c.id("sourceStreamId") || value.assignmentId() != c.id("assignmentId")
                    || value.sensorId() != c.id("sensorId") || !Objects.equals(value.mappingId(), c.id("mappingId"))
                    || !Objects.equals(value.mappingVersion(), c.id("expectedMappingVersion"))
                    || !"IOTLAB".equals(value.source()) || value.externalId() == null
                    || value.recordAt().isBefore(c.from()) || value.recordAt().isAfter(c.to())
                    || !"PROVIDER_RESULT_TIME".equals(value.timeBasis())
                    || !"PROVIDER_AUTH".equals(value.assurance())) {
                throw SampleFailure.conflict("ITS_TARGET_CHANGED");
            }
            var r = store.fence(admission);
            if (!"RUNNING".equals(r.get("state")) || ((Number) r.get("reserved_http")).intValue() < 2) {
                throw SampleFailure.conflict("ITS_TARGET_CHANGED");
            }
            if (!ObservationResultParser.matchesUnit(value.observedUnit(),
                    admission.target().get("expectedUnit").toString())) {
                throw SampleFailure.conflict("ITS_TARGET_CHANGED");
            }
        }
    }
    @Override
    public void authorize() {
        store.identity();
        store.tx(true, () -> store.actor());
    }
    @Override
    public Map<String, Object> read(UUID op) {
        return store.read(op, true);
    }
    @Override
    public Response execute(SampleCodec.Command c) {
        try {
            return executeOnce(c);
        } catch (SampleFailure e) {
            throw e.operation(c.operationId());
        }
    }
    private Response executeOnce(SampleCodec.Command c) {
        var a = store.admit(c, transport::preflight);
        if (!a.fresh()) {
            var body = store.read(c.operationId(), true);
            return new Response(Set.of("ADMITTED", "RUNNING").contains(body.get("state")) ? 202 : 200, body);
        }
        boolean entered = false;
        String failure = null;
        try {
            entered = gate.enter();
            if (!entered) {
                throw new SampleFailure(409, "ITS_TARGET_CHANGED");
            }
            store.start(a);
            var page = transport.fetch(c, Long.parseLong(a.target().get("rawStreamId").toString()),
                    () -> store.reserve(a));
            store.page(a, page.count(), page.rows().size());
            Map<String, String> seen = new HashMap<>();
            for (var row : page.rows()) {
                String id = row.id();
                try {
                    SampleCodec.text(id, 255);
                } catch (SampleFailure invalid) {
                    throw new SampleFailure(409, "ITS_PROVIDER_RESPONSE_INVALID");
                }
                // A repeated provider ID must not consume two ledger entries or hide contradictory content.
                String previous = seen.putIfAbsent(id, contentHash(row));
                if (previous != null) {
                    if (!previous.equals(contentHash(row))) {
                        throw new SampleFailure(409, "ITS_CONTENT_CONFLICT");
                    }
                    continue;
                }
                save(a, row);
            }
        } catch (SampleFailure e) {
            if (e.code.equals("ITS_STORE_UNAVAILABLE")) {
                throw e;
            }
            failure = safe(e.code);
        } catch (ForbiddenException | SourceIdentityException | ZoneSourceFailure e) {
            failure = "ITS_TARGET_CHANGED";
        } finally {
            if (entered) {
                gate.leave();
            }
        }
        store.finish(a, failure);
        return new Response(201, store.read(c.operationId(), false));
    }
    private static String safe(String code) {
        return Set.of("ITS_AUTH_FAILED", "ITS_HTTP_LIMIT", "ITS_PROVIDER_REJECTED", "ITS_PROVIDER_TIMEOUT",
                "ITS_PROVIDER_RESPONSE_INVALID", "ITS_EXPIRED", "ITS_LEGACY_COLLISION", "ITS_CONTENT_CONFLICT",
                "ITS_TARGET_CHANGED", "ITS_RUNTIME_NOT_READY", "ITS_REQUEST_INTERRUPTED").contains(code)
                        ? code
                        : "ITS_TARGET_CHANGED";
    }
    private void save(SampleStore.Admission a, IotLabClient.Observation row) {
        var parsed = ObservationResultParser.parse(row.result());
        Instant at = null;
        String outcome = null;
        if (!a.target().get("rawStreamId").equals(row.dataStreamId())) {
            outcome = "SKIPPED_UNMAPPED";
        } else if (parsed.classification() != ObservationResultParser.Classification.NUMERIC) {
            outcome = "SKIPPED_MALFORMED";
        } else if (!ObservationResultParser.matchesUnit(parsed.unit(), a.target().get("expectedUnit").toString())
                || parsed.unit().length() > 64) {
            outcome = "SKIPPED_UNIT";
        } else {
            try {
                at = ObservationResultParser.timestamp(row.resultTime());
                if (at.isBefore(a.command().from()) || at.isAfter(a.command().to())) {
                    outcome = "REJECTED_WINDOW";
                }
            } catch (RuntimeException e) {
                outcome = "SKIPPED_MALFORMED";
            }
        }
        final Instant time = at;
        final String rejected = outcome;
        String hash = contentHash(row);
        store.tx(false, () -> {
            store.fence(a);
            if (rejected != null) {
                store.item(a, row.id(), rejected, null, time,
                        parsed.unit() == null || parsed.unit().length() > 64 ? null : parsed.unit(), hash);
                return null;
            }
            // Detect collisions before invoking the writer: a failed SQL statement must never be caught and committed.
            var existing = store.existingReading(row.id());
            if (!existing.isEmpty()) {
                var old = existing.get(0);
                String collision = old.get("source_stream_id") == null
                        ? "LEGACY_COLLISION"
                        : !Objects.equals(old.get("source_stream_id"), a.command().id("sourceStreamId"))
                                ? "CONTENT_CONFLICT"
                                : null;
                if (collision == null && (!Objects.equals(old.get("sensor_id"), a.command().id("sensorId"))
                        || !Objects.equals(old.get("source_assignment_id"), a.command().id("assignmentId"))
                        || Double.compare(((Number) old.get("value")).doubleValue(), parsed.value()) != 0
                        || !SampleStore.instant(old.get("record_at")).equals(precision(time))
                        || !Objects.equals(old.get("observed_unit"), parsed.unit()))) {
                    collision = "CONTENT_CONFLICT";
                }
                if (collision != null) {
                    store.item(a, row.id(), collision, null, precision(time), parsed.unit(), hash);
                    return null;
                }
            }
            var c = a.command();
            Instant n = store.now();
            var acquired = new IdempotentReadingWriter.Acquisition(c.id("sourceStreamId"), c.id("assignmentId"),
                    c.id("sensorId"), "IOTLAB", row.id(), parsed.value(), time, n, n, UUID.randomUUID(),
                    "PROVIDER_RESULT_TIME", "PROVIDER_AUTH", parsed.unit(), c.id("mappingId"),
                    c.id("expectedMappingVersion"));
            var result = store.sampleWriter(writer).writeSample(acquired, new Permit(store, a));
            store.item(a, row.id(), result.inserted() ? "INSERTED" : "DUPLICATE", result.readingId(), precision(time),
                    parsed.unit(), hash);
            return null;
        });
    }
    private static String contentHash(IotLabClient.Observation row) {
        var parsed = ObservationResultParser.parse(row.result());
        if (parsed.classification() == ObservationResultParser.Classification.NUMERIC) {
            try {
                return SampleCodec.sha(SampleCodec.json(Arrays.asList(row.dataStreamId(), row.id(), parsed.value(),
                        precision(ObservationResultParser.timestamp(row.resultTime())).toString(), parsed.unit())));
            } catch (RuntimeException invalid) {
                /* Preserve invalid input identity as a hash only. */}
        }
        return SampleCodec
                .sha(SampleCodec.json(Arrays.asList(row.dataStreamId(), row.id(), row.result(), row.resultTime())));
    }
    private static Instant precision(Instant t) {
        return t.truncatedTo(ChronoUnit.SECONDS).plusNanos(((t.getNano() + 500L) / 1000) * 1000);
    }
}
