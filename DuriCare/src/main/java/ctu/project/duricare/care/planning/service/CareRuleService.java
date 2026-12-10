package ctu.project.duricare.care.planning.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.Period;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.dto.Nutrients;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;

public final class CareRuleService {
    private final CarePlanRepository repository;
    private final CareRuleEvidence evidence;
    private final Clock clock;

    public CareRuleService(CarePlanRepository repository, CareRuleEvidence evidence, Clock clock) {
        this.repository = repository;
        this.evidence = evidence;
        this.clock = clock;
    }

    public JsonNode require(UUID id, JsonNode profile, LocalDate day) {
        return require(id, profile, day, false);
    }

    public JsonNode requireRead(UUID id, JsonNode profile, LocalDate day) {
        return require(id, profile, day, true);
    }

    private JsonNode require(UUID id, JsonNode profile, LocalDate day, boolean read) {
        var row = repository.rule(id);
        JsonNode artifact = CarePlanRepository.json(row, "artifact");
        String prefix = CareEnvelopeValidator.variable(artifact) ? "CCP-ENVELOPE-2\n" : "CCP-RULE-1\n";
        String hash = CareCommandCodec.hash(prefix + CareCommandCodec.canonical(artifact));
        if (!"APPROVED".equals(row.get("review_state")) || !hash.equals(row.get("artifact_hash"))
                || row.get("review_reference").toString().isBlank()
                || day.isBefore(LocalDate.parse(row.get("valid_from").toString()))
                || day.isAfter(LocalDate.parse(row.get("valid_until").toString()))
                || LocalDate.now(clock.withZone(CareExecutionService.ZONE))
                        .isAfter(LocalDate.parse(row.get("valid_until").toString()))
                || !(read ? evidence.eligibleRead(artifact.get("sourceReferences"))
                        : evidence.eligible(artifact.get("sourceReferences")))) {
            throw new CarePlanFailure(422, "CCP_NEEDS_AGRONOMIC_REVIEW");
        }
        if (CareEnvelopeValidator.variable(artifact)) {
            new CareEnvelopeValidator().requireEnvelope(artifact);
            if (!artifact.get("ruleKey").asString().equals(row.get("rule_key"))
                    || !artifact.get("validFrom").asString().equals(row.get("valid_from").toString())
                    || !artifact.get("validUntil").asString().equals(row.get("valid_until").toString())) {
                throw new CarePlanFailure(422, "CCPA_NO_APPROVED_ENVELOPE");
            }
        }
        long age = Period.between(CareValue.date(profile, "plantingDate"), day).getYears();
        if (!"SOIL_GRANULAR".equals(artifact.path("applicationRoute").asString())
                || !"N-P2O5-K2O".equals(artifact.path("nutritionBasis").asString())
                || !"COMPLETED_YEARS".equals(artifact.path("ageConvention").asString())
                || !"DURIAN".equals(artifact.path("species").asString())
                || !contains(artifact.path("varieties"), profile.path("variety").asString())
                || !contains(artifact.path("growthStages"), profile.path("growthStage").asString())
                || age < CareValue.version(artifact, "minAgeYears", true)
                || age > CareValue.version(artifact, "maxAgeYears", true)) {
            throw new CarePlanFailure(422, "CCP_RULE_NOT_APPLICABLE");
        }
        Nutrients ceiling = CarePlanDocuments.nutrients(artifact.get("ceilingPerTree"));
        BigDecimal max = new BigDecimal("1000000000000");
        if (ceiling.n().compareTo(max) > 0 || ceiling.p2o5().compareTo(max) > 0 || ceiling.k2o().compareTo(max) > 0) {
            throw CarePlanFailure.invalid("ceilingPerTree");
        }
        return artifact;
    }

    public JsonNode event(JsonNode artifact, String id, LocalDate date) {
        JsonNode events = artifact.get("events");
        if (events == null || !events.isArray() || events.isEmpty() || events.size() > 100) {
            throw new CarePlanFailure(422, "CCP_INVALID_RECIPE");
        }
        var matches = new ArrayList<JsonNode>();
        for (JsonNode event : events) {
            if (id.equals(event.path("eventId").asString())) {
                matches.add(event);
            }
        }
        if (matches.size() != 1) {
            throw new CarePlanFailure(422, "CCP_INVALID_RECIPE");
        }
        JsonNode event = matches.get(0);
        if (date.isBefore(CareValue.date(event, "windowStart")) || date.isAfter(CareValue.date(event, "windowEnd"))) {
            throw new CarePlanFailure(422, "CCP_RULE_NOT_APPLICABLE");
        }
        return event;
    }

    public void validateTask(JsonNode artifact, JsonNode task, LocalDate date) {
        if (CareEnvelopeValidator.variable(artifact)) {
            new CareEnvelopeValidator().revalidate(artifact, task, date, clock.instant());
        } else {
            event(artifact, task.get("ruleEventId").asString(), date);
        }
    }

    private static boolean contains(JsonNode array, String value) {
        if (!array.isArray()) {
            return false;
        }
        for (JsonNode item : array) {
            if (item.isString() && item.asString().equals(value)) {
                return true;
            }
        }
        return false;
    }
}
