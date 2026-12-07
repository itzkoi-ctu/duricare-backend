package ctu.project.duricare.care.planning;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CarePlanDocuments;

/** Fictional arithmetic fixtures only, not an approved agronomic recipe or field data. */
public final class CareAiTestData {
    public static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-07T03:00:00Z"), ZoneOffset.UTC);
    public static final String RULE = "11111111-1111-4111-8111-111111111111";

    private CareAiTestData() {
    }

    public static ObjectNode nutrients(String n, String p, String k) {
        return CarePlanDocuments.object().put("N", n).put("P2O5", p).put("K2O", k);
    }

    public static ObjectNode envelope() {
        var value = CarePlanDocuments.object().put("schemaVersion", "CCP-ENVELOPE-2").put("ruleKey", "TEST-ONLY")
                .put("species", "DURIAN").put("minAgeYears", "0").put("maxAgeYears", "4")
                .put("ageConvention", "COMPLETED_YEARS").put("applicationRoute", "SOIL_GRANULAR")
                .put("nutritionBasis", "N-P2O5-K2O").put("validFrom", "2026-01-01").put("validUntil", "2026-12-31")
                .put("simulationOnly", false);
        value.set("varieties", CareCommandCodec.JSON.createArrayNode().add("TEST-VARIETY"));
        value.set("growthStages", CareCommandCodec.JSON.createArrayNode().add("KIEN_THIET_CO_BAN"));
        value.set("sourceReferences", CareCommandCodec.JSON.createArrayNode()
                .add(CarePlanDocuments.object().put("fixture", "ISOLATED_PORT_FAKE")));
        value.set("requiredInputs", CareCommandCodec.JSON.createArrayNode());
        var product = CarePlanDocuments.object().put("productId", "TEST-LABEL").put("name", "Fictional test product")
                .put("labelEvidence", "SOFTWARE TEST ONLY").put("gramsPerTreeMin", "50").put("gramsPerTreeMax", "200")
                .put("gramsPerTreeStep", "10").put("mixtureGroup", "SINGLE_ONLY");
        product.set("fractions", nutrients("0.1", "0.05", "0.1"));
        value.set("allowedProducts", CareCommandCodec.JSON.createArrayNode().add(product));
        var event = CarePlanDocuments.object().put("constraintId", "test-window").put("windowStart", "2026-12-07")
                .put("windowEnd", "2026-12-30").put("maxEvents", "2").put("minimumSpacingDays", "3");
        event.set("minimumPerTree", nutrients("0", "0", "0"));
        event.set("maximumPerTree", nutrients("20", "20", "20"));
        value.set("eventConstraints", CareCommandCodec.JSON.createArrayNode().add(event));
        value.set("ceilingPerTree", nutrients("100", "100", "100"));
        return value;
    }

    public static ObjectNode request(String profileHash, String version) {
        var request = CarePlanDocuments.object().put("schemaVersion", "CCP-AI-1")
                .put("operationId", UUID.randomUUID().toString()).put("farmId", "4").put("zoneId", "12")
                .put("windowStart", "2026-12-07").put("windowEnd", "2026-12-20").put("objective", "TEST proposal")
                .put("expectedProfileHash", profileHash).put("expectedCycleVersion", version);
        request.set("requestedKinds", CareCommandCodec.JSON.createArrayNode().add("FERTILIZE"));
        return request;
    }

    public static ObjectNode context() {
        var context = CarePlanDocuments.object().put("envelopeId", RULE);
        context.set("request", request("a".repeat(64), "1"));
        context.set("profile", CarePlanDocuments.object().put("treeCount", "2"));
        context.set("envelope", envelope());
        context.set("sources",
                CareCommandCodec.JSON.createArrayNode().add(CarePlanDocuments.object().put("handle", "source-1")));
        context.set("observations", CareCommandCodec.JSON.createArrayNode());
        context.set("history", CareCommandCodec.JSON.createArrayNode());
        context.set("priorEvents", CareCommandCodec.JSON.createArrayNode());
        context.set("inputFacts", CareCommandCodec.JSON.createArrayNode());
        var ledger = CarePlanDocuments.object().put("status", "COMPLETE");
        ledger.set("completedTotal", nutrients("0", "0", "0"));
        ledger.set("reservedTotal", nutrients("0", "0", "0"));
        context.set("ledger", ledger);
        return context;
    }

    public static ObjectNode output(String kind) {
        var task = CarePlanDocuments.object().put("localId", "one").put("kind", kind).put("title", "TEST suggestion")
                .put("scheduledDate", "2026-12-07").put("reason", "TEST evidence and limitations");
        task.set("evidenceHandles", CareCommandCodec.JSON.createArrayNode().add("source-1"));
        task.set("preconditions", CareCommandCodec.JSON.createArrayNode());
        var products = CareCommandCodec.JSON.createArrayNode();
        if ("FERTILIZE".equals(kind)) {
            task.put("envelopeId", RULE).put("eventConstraintId", "test-window");
            products.add(CarePlanDocuments.object().put("productId", "TEST-LABEL").put("gramsPerTree", "100"));
        } else {
            task.putNull("envelopeId");
            task.putNull("eventConstraintId");
        }
        task.set("products", products);
        var result = CarePlanDocuments.object().put("schemaVersion", "CCP-AI-OUTPUT-1").put("disposition", "PROPOSED")
                .put("summary", "SYNTHETIC SOFTWARE TEST ONLY");
        result.set("limitations", CareCommandCodec.JSON.createArrayNode().add("NOT AGRONOMIC VALIDATION"));
        result.set("missingInputs", CareCommandCodec.JSON.createArrayNode());
        result.set("tasks", CareCommandCodec.JSON.createArrayNode().add(task));
        return result;
    }
}
