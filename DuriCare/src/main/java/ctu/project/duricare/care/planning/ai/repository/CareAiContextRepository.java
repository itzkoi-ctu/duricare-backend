package ctu.project.duricare.care.planning.ai.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.ai.service.CareAiFailure;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CareExecutionService;
import ctu.project.duricare.care.planning.service.CarePlanDocuments;

/** Bounded private read projection; never emits email, device keys, external identifiers or raw identity evidence. */
public final class CareAiContextRepository {
    private final CarePlanRepository store;

    public CareAiContextRepository(CarePlanRepository store) {
        this.store = store;
    }

    public List<Map<String, Object>> envelopes() {
        return store.jdbc().queryForList("SELECT * FROM " + store.table("ccp_rule_revision")
                + " WHERE review_state='APPROVED' ORDER BY id LIMIT 1001");
    }

    private static ObjectNode eventIdentity(JsonNode payload) {
        var result = CarePlanDocuments.object();
        for (String field : new String[]{"kind", "ruleEventId", "ruleRevisionId", "minimumSpacingDays", "maximumEvents",
                "envelopeVersion"}) {
            if (payload.has(field)) {
                result.set(field, payload.get(field).deepCopy());
            }
        }
        return result;
    }

    private static JsonNode products(JsonNode original) {
        var result = CareCommandCodec.JSON.createArrayNode();
        if (original != null && original.isArray()) {
            for (var product : original) {
                var item = CarePlanDocuments.object();
                for (String field : new String[]{"productCode", "gramsPerTree", "fractions"}) {
                    item.set(field, product.get(field).deepCopy());
                }
                result.add(item);
            }
        }
        return result;
    }

    public static JsonNode scheduledEvent(JsonNode payload, String date) {
        var result = eventIdentity(payload).put("scheduledDate", date).put("recordSemantics",
                "SCHEDULED_RESERVATION_NOT_EXECUTED");
        if (payload.has("treeCount")) {
            result.set("plannedTreeCount", payload.get("treeCount").deepCopy());
            result.set("plannedProducts", products(payload.get("products")));
        }
        result.set("plannedReservation", payload.get("reservation").deepCopy());
        return result;
    }

    public static JsonNode effectiveEvent(JsonNode payload, Map<String, Object> execution) {
        var actuals = CarePlanRepository.json(execution, "actuals");
        var result = eventIdentity(payload).put("recordSemantics", "EFFECTIVE_REPORTED_EXECUTION_NOT_PLANNED_DOSE")
                .put("scheduledDate",
                        ((Timestamp) execution.get("performed_at")).toInstant().atZone(CareExecutionService.ZONE)
                                .toLocalDate().toString())
                .put("executionId", execution.get("id").toString())
                .put("factualValidation", execution.get("factual_validation").toString());
        result.set("actualTreeCount", actuals.get("actualTreeCount").deepCopy());
        result.set("actualProducts", products(actuals.get("actualProducts")));
        result.set("actualContribution", CarePlanRepository.json(execution, "contribution"));
        return result;
    }

    public JsonNode history(long zone) {
        var rows = store.jdbc()
                .queryForList("SELECT c.id,c.action_type,c.performed_at FROM " + store.table("care_log")
                        + " c WHERE c.zone_id=? OR c.tree_id IN(SELECT id FROM " + store.table("tree")
                        + " WHERE zone_id=?) ORDER BY c.performed_at DESC,c.id DESC LIMIT 20", zone, zone);
        var result = CareCommandCodec.JSON.createArrayNode();
        for (var row : rows) {
            var value = (ObjectNode) CarePlanDocuments.row(row);
            value.put("handle", "history-" + (result.size() + 1));
            result.add(value);
        }
        return result;
    }

    public JsonNode telemetry(long zone, Instant now) {
        String reading = store.table("sensor_reading"), sensor = store.table("sensor");
        // At most eight types, one exact latest record per type. Seven-day aggregates exclude future observations.
        var rows = store.jdbc().queryForList("SELECT s.type,s.unit,x.id AS reading_id,x.value,x.record_at,"
                + "to_jsonb(x)->>'data_basis' AS data_basis,to_jsonb(x)->>'identity_assurance' AS identity_assurance,"
                + "to_jsonb(x)->>'observed_unit' AS observed_unit,a.points,a.minimum,a.maximum,a.mean"
                + " FROM (SELECT DISTINCT type FROM " + sensor + " WHERE zone_id=? ORDER BY type LIMIT 9) types"
                + " JOIN LATERAL(SELECT r.* FROM " + reading + " r JOIN " + sensor
                + " q ON q.id=r.sensor_id WHERE q.zone_id=? AND q.type=types.type AND r.record_at<=?"
                + " ORDER BY r.record_at DESC,r.id DESC LIMIT 1)x ON true JOIN " + sensor + " s ON s.id=x.sensor_id"
                + " LEFT JOIN LATERAL(SELECT count(*) AS points,min(r.value) AS minimum,max(r.value) AS maximum,"
                + "avg(r.value) AS mean FROM " + reading + " r JOIN " + sensor
                + " q ON q.id=r.sensor_id WHERE q.zone_id=? AND q.type=types.type AND r.record_at BETWEEN ? AND ?)a ON true",
                zone, zone, Timestamp.from(now), zone, Timestamp.from(now.minusSeconds(7 * 86400)),
                Timestamp.from(now));
        if (rows.size() > 8) {
            throw new CareAiFailure(422, "CCPA_NEEDS_INPUT");
        }
        var result = CareCommandCodec.JSON.createArrayNode();
        for (var row : rows) {
            var value = CarePlanDocuments.object().put("handle", "observation-" + (result.size() + 1))
                    .put("type", row.get("type").toString()).put("readingId", row.get("reading_id").toString())
                    .put("value", row.get("value").toString())
                    .put("observedAt", ((Timestamp) row.get("record_at")).toInstant().toString())
                    .put("dataBasis", row.get("data_basis") == null ? "UNSPECIFIED" : row.get("data_basis").toString())
                    .put("identityAssurance",
                            row.get("identity_assurance") == null
                                    ? "UNVERIFIED"
                                    : row.get("identity_assurance").toString())
                    .put("numericAdjustmentEligible", false);
            if (row.get("unit") == null) {
                value.putNull("unit");
            } else {
                value.put("unit", row.get("unit").toString());
            }
            if (row.get("observed_unit") == null) {
                value.putNull("observedUnit");
            } else {
                value.put("observedUnit", row.get("observed_unit").toString());
            }
            value.put("freshness",
                    ((Timestamp) row.get("record_at")).toInstant().isBefore(now.minusSeconds(3600))
                            ? "STALE_DESCRIPTIVE_ONLY"
                            : "RECENT_UNVERIFIED");
            var stats = CarePlanDocuments.object().put("points", row.get("points").toString())
                    .put("unitAssurance", "UNVERIFIED").put("semantics", "RAW_MIXED_SOURCE_DESCRIPTIVE_ONLY");
            for (String field : new String[]{"minimum", "maximum", "mean"}) {
                if (row.get(field) == null) {
                    stats.putNull(field);
                } else {
                    stats.put(field, row.get(field).toString());
                }
            }
            value.set("sevenDays", stats);
            result.add(value);
        }
        return result;
    }
}
