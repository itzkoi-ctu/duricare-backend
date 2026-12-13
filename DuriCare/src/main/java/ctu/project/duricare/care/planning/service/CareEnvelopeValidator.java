package ctu.project.duricare.care.planning.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.exception.CarePlanFailure.ValidationReason;

/** Shared exact variable-dose validation. No provider calls, database writes or inferred agronomy. */
public final class CareEnvelopeValidator {
    public static final String VERSION = "CCP-ENVELOPE-2";
    private static final Set<String> ENVELOPE_KEYS = Set.of("schemaVersion", "ruleKey", "species", "varieties",
            "growthStages", "minAgeYears", "maxAgeYears", "ageConvention", "applicationRoute", "nutritionBasis",
            "validFrom", "validUntil", "simulationOnly", "sourceReferences", "requiredInputs", "allowedProducts",
            "eventConstraints", "ceilingPerTree");

    public static boolean variable(JsonNode artifact) {
        return VERSION.equals(artifact.path("schemaVersion").asString());
    }

    public void requireEnvelope(JsonNode artifact) {
        CareCommandCodec.exact(artifact, ENVELOPE_KEYS);
        if (!variable(artifact) || !artifact.get("simulationOnly").isBoolean()
                || artifact.get("simulationOnly").booleanValue()) {
            throw new CarePlanFailure(422, "CCPA_NO_APPROVED_ENVELOPE");
        }
        boundedArray(artifact.get("allowedProducts"), 20, false);
        boundedArray(artifact.get("eventConstraints"), 20, false);
        boundedArray(artifact.get("requiredInputs"), 20, true);
        boundedArray(artifact.get("sourceReferences"), 8, false);
        var codes = new HashSet<String>();
        for (var product : artifact.get("allowedProducts")) {
            CareCommandCodec.exact(product, Set.of("productId", "name", "labelEvidence", "fractions", "gramsPerTreeMin",
                    "gramsPerTreeMax", "gramsPerTreeStep", "mixtureGroup"));
            if (!codes.add(CareValue.text(product, "productId", 160))) {
                throw CarePlanFailure.invalid("productId");
            }
            CareValue.text(product, "name", 160);
            CareValue.text(product, "labelEvidence", 2000);
            CareValue.text(product, "mixtureGroup", 160);
            var min = CareValue.amount(product, "gramsPerTreeMin");
            var max = CareValue.amount(product, "gramsPerTreeMax");
            var step = CareValue.amount(product, "gramsPerTreeStep");
            if (min.signum() <= 0 || min.compareTo(max) > 0 || step.signum() <= 0) {
                throw CarePlanFailure.invalid("doseRange");
            }
            new FertilizerDoseCalculator.Product(product.get("productId").asString(), max,
                    CarePlanDocuments.nutrients(product.get("fractions")));
        }
        var ids = new HashSet<String>();
        for (var event : artifact.get("eventConstraints")) {
            CareCommandCodec.exact(event, Set.of("constraintId", "windowStart", "windowEnd", "maxEvents",
                    "minimumSpacingDays", "minimumPerTree", "maximumPerTree"));
            if (!ids.add(CareValue.text(event, "constraintId", 160))
                    || CareValue.date(event, "windowStart").isAfter(CareValue.date(event, "windowEnd"))
                    || CareValue.version(event, "maxEvents", false) > 20
                    || CareValue.version(event, "minimumSpacingDays", true) > 366) {
                throw CarePlanFailure.invalid("eventConstraint");
            }
            if (CarePlanDocuments.nutrients(event.get("minimumPerTree"))
                    .exceeds(CarePlanDocuments.nutrients(event.get("maximumPerTree")))) {
                throw CarePlanFailure.invalid("eventNutrients");
            }
        }
        CarePlanDocuments.nutrients(artifact.get("ceilingPerTree"));
    }

    public ObjectNode normalize(JsonNode artifact, String constraintId, JsonNode choices, long count, LocalDate date,
            JsonNode facts, Instant now) {
        requireEnvelope(artifact);
        try {
            requireFacts(artifact.get("requiredInputs"), facts, now);
        } catch (CarePlanFailure failure) {
            throw failure.withValidationReason(ValidationReason.REQUIRED_INPUT);
        }
        JsonNode event = namedForValidation(artifact.get("eventConstraints"), "constraintId", constraintId,
                ValidationReason.EVENT_CONSTRAINT_LOOKUP);
        if (date.isBefore(CareValue.date(event, "windowStart")) || date.isAfter(CareValue.date(event, "windowEnd"))) {
            throw new CarePlanFailure(422, "CCP_RULE_NOT_APPLICABLE");
        }
        boundedArray(choices, 3, false);
        var products = CareCommandCodec.JSON.createArrayNode();
        var seen = new HashSet<String>();
        String group = null;
        for (JsonNode choice : choices) {
            CareCommandCodec.exact(choice, Set.of("productId", "gramsPerTree"));
            String id = CareValue.text(choice, "productId", 160);
            if (!seen.add(id)) {
                throw CarePlanFailure.invalid("productId");
            }
            var product = namedForValidation(artifact.get("allowedProducts"), "productId", id,
                    ValidationReason.PRODUCT_LOOKUP);
            BigDecimal grams = CareValue.amount(choice, "gramsPerTree");
            if (!CareValue.plain(grams).equals(choice.get("gramsPerTree").asString())) {
                throw CarePlanFailure.invalid("gramsPerTree");
            }
            BigDecimal min = CareValue.amount(product, "gramsPerTreeMin");
            if (grams.compareTo(min) < 0 || grams.compareTo(CareValue.amount(product, "gramsPerTreeMax")) > 0
                    || grams.subtract(min).remainder(CareValue.amount(product, "gramsPerTreeStep")).signum() != 0) {
                throw new CarePlanFailure(422, "CCP_INVALID_RECIPE").withValidationReason(ValidationReason.PRODUCT_DOSE);
            }
            String nextGroup = product.get("mixtureGroup").asString();
            if (group != null && (!group.equals(nextGroup) || "SINGLE_ONLY".equals(group))) {
                throw new CarePlanFailure(422, "CCP_INVALID_RECIPE")
                        .withValidationReason(ValidationReason.PRODUCT_MIXTURE);
            }
            group = nextGroup;
            var item = CarePlanDocuments.object().put("productCode", id).put("gramsPerTree", CareValue.plain(grams))
                    .put("labelEvidence", product.get("labelEvidence").asString());
            item.set("fractions", product.get("fractions").deepCopy());
            products.add(item);
        }
        var calculated = new FertilizerDoseCalculator().calculate(CarePlanDocuments.products(products), count);
        if (CarePlanDocuments.nutrients(event.get("minimumPerTree")).exceeds(calculated.perTree())
                || calculated.perTree().exceeds(CarePlanDocuments.nutrients(event.get("maximumPerTree")))) {
            throw new CarePlanFailure(422, "CCP_INVALID_RECIPE")
                    .withValidationReason(ValidationReason.EVENT_NUTRIENTS);
        }
        var result = CarePlanDocuments.object().put("envelopeVersion", VERSION).put("ruleEventId", constraintId)
                .put("minimumSpacingDays", event.get("minimumSpacingDays").asString())
                .put("maximumEvents", event.get("maxEvents").asString()).put("treeCount", Long.toString(count))
                .put("totalProductGrams", CareValue.plain(calculated.totalProductGrams()));
        result.set("products", products);
        result.set("perTreeNutrients", CarePlanDocuments.nutrients(calculated.perTree()));
        result.set("reservation", CarePlanDocuments.nutrients(calculated.total()));
        result.set("inputFacts", facts.deepCopy());
        return result;
    }

    public void revalidate(JsonNode artifact, JsonNode task, LocalDate day, Instant now) {
        var choices = CareCommandCodec.JSON.createArrayNode();
        for (var p : task.get("products")) {
            choices.add(CarePlanDocuments.object().put("productId", p.get("productCode").asString()).put("gramsPerTree",
                    p.get("gramsPerTree").asString()));
        }
        var normalized = normalize(artifact, CareValue.text(task, "ruleEventId", 160), choices,
                CareValue.version(task, "treeCount", false), day, task.get("inputFacts"), now);
        for (String field : new String[]{"products", "perTreeNutrients", "reservation", "totalProductGrams",
                "minimumSpacingDays", "maximumEvents"}) {
            if (!normalized.get(field).equals(task.get(field))) {
                throw CarePlanFailure.conflict("CCP_STALE_CONTEXT");
            }
        }
    }

    private void requireFacts(JsonNode required, JsonNode facts, Instant now) {
        boundedArray(facts, 20, true);
        for (var requirement : required) {
            CareCommandCodec.exact(requirement, Set.of("factId", "unit", "method", "maxAgeSeconds"));
            var fact = named(facts, "factId", CareValue.text(requirement, "factId", 160));
            if (!fact.path("verified").asBoolean(false) || !"FIELD_VERIFIED".equals(fact.path("assurance").asString())
                    || !fact.path("unit").equals(requirement.get("unit"))
                    || !fact.path("method").equals(requirement.get("method"))) {
                throw new CarePlanFailure(422, "CCPA_NEEDS_INPUT");
            }
            Instant measured;
            try {
                measured = Instant.parse(fact.get("observedAt").asString());
            } catch (RuntimeException invalid) {
                throw new CarePlanFailure(422, "CCPA_NEEDS_INPUT");
            }
            if (measured.isAfter(now)
                    || measured.plusSeconds(CareValue.version(requirement, "maxAgeSeconds", false)).isBefore(now)) {
                throw new CarePlanFailure(422, "CCPA_NEEDS_INPUT");
            }
        }
    }

    private static JsonNode namedForValidation(JsonNode values, String key, String id, ValidationReason reason) {
        try {
            return named(values, key, id);
        } catch (CarePlanFailure failure) {
            throw failure.withValidationReason(reason);
        }
    }

    public static JsonNode named(JsonNode values, String key, String id) {
        boundedArray(values, 100, true);
        JsonNode result = null;
        for (var value : values) {
            if (id.equals(value.path(key).asString())) {
                if (result != null) {
                    throw CarePlanFailure.invalid(key);
                }
                result = value;
            }
        }
        if (result == null) {
            throw new CarePlanFailure(422, "CCPA_NEEDS_INPUT");
        }
        return result;
    }

    public static void boundedArray(JsonNode value, int max, boolean empty) {
        if (value == null || !value.isArray() || value.size() > max || !empty && value.isEmpty()) {
            throw CarePlanFailure.invalid("array");
        }
    }
}
