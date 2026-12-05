package ctu.project.duricare.knowledge.publication.client;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.google.common.util.concurrent.ListenableFuture;
import io.grpc.Status;
import io.qdrant.client.ConditionFactory;
import io.qdrant.client.PointIdFactory;
import io.qdrant.client.QdrantClient;
import io.qdrant.client.ValueFactory;
import io.qdrant.client.VectorsFactory;
import io.qdrant.client.WithPayloadSelectorFactory;
import io.qdrant.client.grpc.Collections.Distance;
import io.qdrant.client.grpc.Common;
import io.qdrant.client.grpc.JsonWithInt;
import io.qdrant.client.grpc.Points;
import lombok.extern.slf4j.Slf4j;

import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;
import ctu.project.duricare.knowledge.publication.port.PublicationVectorPort;
import ctu.project.duricare.knowledge.publication.service.PublicationWorkerVerification;

import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.CollectionInfo;
import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.Failure;
import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.Point;
import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.mismatch;

/**
 * Qdrant SDK1.18.0. Explicit binding only; constructor performs zero network calls.
 */
@Slf4j
public final class QdrantPublicationVector implements PublicationVectorPort {
    private final QdrantClient client;
    private final PublicationDtos.Fingerprint identity;
    private static final Duration DEADLINE = Duration.ofSeconds(30);

    public QdrantPublicationVector(QdrantClient client, PublicationDtos.Fingerprint verifiedIdentity,
            String legacyCollection) {
        this.client = Objects.requireNonNull(client);
        this.identity = Objects.requireNonNull(verifiedIdentity);
        if (identity.collection() == null || identity.collection().isBlank()
                || identity.collection().equals(legacyCollection) || identity.dimension() < 1
                || !"COSINE".equals(identity.distance())) {
            throw new Failure("FINGERPRINT_MISMATCH", true);
        }
    }

    @Override
    public PublicationDtos.Fingerprint fingerprint() {
        return identity;
    }

    private enum Operation {
        DESCRIBE, UPSERT, READ, COUNT, DELETE
    }

    private static <T> T await(Operation operation, ListenableFuture<T> future) {
        try {
            return future.get(30, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            log.warn("Publication vector unavailable operation={} status=CANCELLED", operation);
            throw new Failure("VECTOR_UNAVAILABLE", false);
        } catch (TimeoutException timeout) {
            future.cancel(true);
            log.warn("Publication vector unavailable operation={} status=DEADLINE_EXCEEDED", operation);
            throw new Failure("VECTOR_UNAVAILABLE", false);
        } catch (ExecutionException unavailable) {
            // Only closed operation/status enums are logged, never upstream descriptions or causes.
            log.warn("Publication vector unavailable operation={} status={}", operation,
                    Status.fromThrowable(unavailable.getCause()).getCode().name());
            throw new Failure("VECTOR_UNAVAILABLE", false);
        }
    }

    @Override
    public CollectionInfo describe() {
        var config = await(Operation.DESCRIBE, client.getCollectionInfoAsync(identity.collection(), DEADLINE))
                .getConfig().getParams();
        var vectors = config.getVectorsConfig();
        if (!vectors.hasParams() || vectors.hasParamsMap() || config.hasSparseVectorsConfig()
                || vectors.getParams().getSize() != identity.dimension()
                || vectors.getParams().getDistance() != Distance.Cosine) {
            throw new Failure("FINGERPRINT_MISMATCH", true);
        }
        return new CollectionInfo(identity.collection(), identity.dimension(), "COSINE");
    }

    static Common.Filter namespace(UUID publication, UUID run) {
        Objects.requireNonNull(publication);
        Objects.requireNonNull(run);
        return Common.Filter.newBuilder()
                .addMust(ConditionFactory.matchKeyword("publicationId", publication.toString()))
                .addMust(ConditionFactory.matchKeyword("indexRunId", run.toString())).build();
    }

    private static JsonWithInt.Value encodeValue(Object value) {
        if (value == null) {
            return ValueFactory.nullValue();
        }
        if (value instanceof String s) {
            return ValueFactory.value(s);
        }
        if (value instanceof Integer n) {
            return ValueFactory.value(n.longValue());
        }
        if (value instanceof Long n) {
            return ValueFactory.value(n);
        }
        throw mismatch();
    }

    private static Object decodeValue(JsonWithInt.Value v) {
        if (v.hasNullValue()) {
            return null;
        }
        if (v.hasStringValue()) {
            return v.getStringValue();
        }
        if (v.hasIntegerValue()) {
            return v.getIntegerValue();
        }
        throw mismatch();
    }

    @Override
    public void upsert(UUID publication, UUID run, List<Point> points) {
        namespace(publication, run);
        if (points == null || points.isEmpty() || points.size() > 20
                || points.stream().map(Point::id).distinct().count() != points.size()) {
            throw mismatch();
        }
        var structs = new ArrayList<Points.PointStruct>();
        for (var p : points) {
            if (!p.payload().keySet().equals(PublicationWorkerVerification.PAYLOAD_KEYS)
                    || !publication.toString().equals(p.payload().get("publicationId"))
                    || !run.toString().equals(p.payload().get("indexRunId"))
                    || !p.id().equals(PublicationWorkerVerification.pointId(publication, run,
                            UUID.fromString(p.payload().get("chunkId").toString())))) {
                throw mismatch();
            }
            PublicationWorkerVerification.vector(p.vector(), identity.dimension());
            var payload = new LinkedHashMap<String, JsonWithInt.Value>();
            p.payload().forEach((k, v) -> payload.put(k, encodeValue(v)));
            structs.add(Points.PointStruct.newBuilder().setId(PointIdFactory.id(p.id()))
                    .setVectors(VectorsFactory.vectors(p.vector())).putAllPayload(payload).build());
        }
        await(Operation.UPSERT, client.upsertAsync(Points.UpsertPoints.newBuilder()
                .setCollectionName(identity.collection()).setWait(true).addAllPoints(structs).build(), DEADLINE));
    }

    @Override
    public List<Point> read(UUID publication, UUID run, List<UUID> exactPointIds) {
        namespace(publication, run);
        if (exactPointIds == null || exactPointIds.isEmpty() || exactPointIds.size() > 20
                || new HashSet<>(exactPointIds).size() != exactPointIds.size()) {
            throw mismatch();
        }
        var request = Points.GetPoints.newBuilder().setCollectionName(identity.collection()).setTimeout(30)
                .addAllIds(exactPointIds.stream().map(PointIdFactory::id).toList())
                .setWithPayload(WithPayloadSelectorFactory.enable(true))
                .setWithVectors(Points.WithVectorsSelector.newBuilder().setEnable(true)).build();
        var result = new ArrayList<Point>();
        for (var point : await(Operation.READ, client.retrieveAsync(request, DEADLINE))) {
            if (!point.getId().hasUuid() || !point.hasVectors() || !point.getVectors().hasVector()) {
                throw mismatch();
            }
            var vector = point.getVectors().getVector();
            if (vector.hasSparse() || vector.hasMultiDense() || vector.hasDense() && vector.getDataCount() > 0) {
                throw mismatch();
            }
            var values = vector.hasDense() ? vector.getDense().getDataList() : vector.getDataList();
            float[] numbers = new float[values.size()];
            for (int i = 0; i < numbers.length; i++) {
                numbers[i] = values.get(i);
            }
            PublicationWorkerVerification.vector(numbers, identity.dimension());
            var payload = new LinkedHashMap<String, Object>();
            point.getPayloadMap().forEach((key, value) -> payload.put(key, decodeValue(value)));
            if (!publication.toString().equals(payload.get("publicationId"))
                    || !run.toString().equals(payload.get("indexRunId"))) {
                throw mismatch();
            }
            result.add(new Point(UUID.fromString(point.getId().getUuid()), payload, numbers));
        }
        return result;
    }

    @Override
    public long countNamespace(UUID publication, UUID run) {
        return await(Operation.COUNT,
                client.countAsync(identity.collection(), namespace(publication, run), true, DEADLINE));
    }

    @Override
    public void deleteNamespace(UUID publication, UUID run) {
        var request = Points.DeletePoints.newBuilder().setCollectionName(identity.collection()).setWait(true)
                .setPoints(Points.PointsSelector.newBuilder().setFilter(namespace(publication, run))).build();
        await(Operation.DELETE, client.deleteAsync(request, DEADLINE));
    }
}
