package ctu.project.duricare.care.planning.ai.service;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.ai.repository.CareAiContextRepository;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CarePlanDocuments;

/** Versioned revalidation only. Original context, model evidence and receipt hashes are never rewritten. */
final class CareAiContextFreshness {
    private static final String POLICY = "IDENTICAL_TELEMETRY_1";
    private static final String FIELD = "revalidation";
    private final CareAiContextRepository readings;

    CareAiContextFreshness(CarePlanRepository store) {
        this.readings = new CareAiContextRepository(store);
    }

    void capture(long zone, ObjectNode context, Instant now) {
        var observations = context.get("observations");
        var rows = readings.observationContinuity(zone, observations, now, now);
        if (rows.size() != observations.size() || rows.size() > 8) {
            throw new CareAiFailure(409, "CCPA_STALE_CONTEXT");
        }
        var anchors = CareCommandCodec.JSON.createArrayNode();
        for (var row : rows) {
            anchors.add(CarePlanDocuments.object().put("readingId", row.get("id").toString())
                    .put("type", row.get("type").toString()).put("basisHash", basisHash(row))
                    .put("statisticsHash", statisticsHash(row))
                    .put("maxReadingId", row.get("max_reading_id").toString())
                    .put("observedAt", ((Timestamp) row.get("record_at")).toInstant().toString()));
        }
        var guard = CarePlanDocuments.object().put("policy", POLICY).put("capturedAt", now.toString())
                .put("stableFactsHash", stableFactsHash(context));
        guard.set("entries", anchors);
        context.set(FIELD, guard);
    }

    void requireFresh(long zone, JsonNode original, JsonNode fresh, Instant now) {
        if (!original.has(FIELD)) {
            // Legacy proposal/draft anchors keep their original strict behavior; no implicit migration or weakening.
            if (!original.path("factsHash").asString().equals(CareAiContextCollector.factsHash(fresh))) {
                throw stale();
            }
            return;
        }
        var guard = original.get(FIELD);
        if (!POLICY.equals(guard.path("policy").asString()) || !guard.path("entries").isArray()
                || guard.path("entries").size() > 8
                || !guard.path("stableFactsHash").asString().equals(stableFactsHash(fresh))) {
            throw stale();
        }
        Instant captured = Instant.parse(guard.path("capturedAt").asString());
        if (captured.isAfter(now) || !captured.plusSeconds(1800).isAfter(now)) {
            throw stale();
        }
        var current = observationsByType(fresh.get("observations"));
        var entries = guard.get("entries");
        var rows = readings.observationContinuity(zone, entries, now, captured);
        if (rows.size() != entries.size() || current.size() != entries.size()) {
            throw stale();
        }
        var anchors = new HashMap<String, JsonNode>();
        for (var entry : entries) {
            if (anchors.put(entry.path("type").asString(), entry) != null) {
                throw stale();
            }
        }
        for (var row : rows) {
            String type = row.get("type").toString();
            var entry = anchors.get(type);
            var observed = current.get(type);
            if (entry == null || observed == null || !Boolean.TRUE.equals(row.get("unchanged"))
                    || !entry.path("readingId").asString().equals(row.get("id").toString())
                    || !entry.path("basisHash").asString().equals(basisHash(row))
                    || !entry.path("statisticsHash").asString().equals(statisticsHash(row))
                    || !entry.path("observedAt").asString()
                            .equals(((Timestamp) row.get("record_at")).toInstant().toString())) {
                throw stale();
            }
            // A repeat is not allowed to promote a stale capture to a different quality category, or vice versa.
            Instant observedAt = ((Timestamp) row.get("record_at")).toInstant();
            String capturedQuality = observedAt.isBefore(captured.minusSeconds(3600))
                    ? "STALE_DESCRIPTIVE_ONLY" : "RECENT_UNVERIFIED";
            if (!capturedQuality.equals(observed.path("freshness").asString())) {
                throw stale();
            }
        }
    }

    private static Map<String, JsonNode> observationsByType(JsonNode observations) {
        var result = new HashMap<String, JsonNode>();
        for (var observation : observations) {
            if (result.put(observation.path("type").asString(), observation) != null) {
                throw stale();
            }
        }
        return result;
    }

    private static String stableFactsHash(JsonNode context) {
        var copy = (ObjectNode) context.deepCopy();
        copy.remove("observations");
        return CareAiContextCollector.factsHash(copy);
    }

    private static String basisHash(Map<String, Object> row) {
        return CareAiProtocol.hash("CCP-AI-OBSERVATION-1", CarePlanRepository.json(row, "basis"));
    }

    private static String statisticsHash(Map<String, Object> row) {
        return CareAiProtocol.hash("CCP-AI-OBSERVATION-STATS-1", CarePlanRepository.json(row, "statistics"));
    }

    private static CareAiFailure stale() {
        return new CareAiFailure(409, "CCPA_STALE_CONTEXT");
    }
}
