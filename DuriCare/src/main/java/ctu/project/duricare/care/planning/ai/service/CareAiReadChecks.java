package ctu.project.duricare.care.planning.ai.service;

import java.time.Instant;

import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.service.CareValue;

/** Database/cache reads only. Mutation callers still lock/admit evidence through their existing path. */
final class CareAiReadChecks {
    private final CareAiContextCollector collector;
    private final CareAiKnowledgePort knowledge;
    private final CareAiWeatherPort weather;

    CareAiReadChecks(CareAiContextCollector collector, CareAiKnowledgePort knowledge, CareAiWeatherPort weather) {
        this.collector = collector;
        this.knowledge = knowledge;
        this.weather = weather;
    }

    void requireFresh(long zone, JsonNode context) {
        requireFresh(zone, context, false);
    }

    private void requireFresh(long zone, JsonNode context, boolean read) {
        var fresh = read ? collector.captureRead(zone, context.get("request"))
                : collector.capture(zone, context.get("request"));
        if (!context.get("weatherHash").asString().equals(CareAiContextCollector.weatherHash(
                weather.snapshot(CareValue.version(context.get("request"), "farmId", false),
                        Instant.parse(context.get("weatherAsOf").asString()))))) {
            throw new CareAiFailure(409, "CCPA_STALE_CONTEXT");
        }
        collector.requireFresh(zone, context, fresh);
    }

    void validateRead(long zone, JsonNode context) {
        if (!knowledge.eligible(context.get("sources"))) {
            throw new CareAiFailure(422, "CCPA_EVIDENCE_UNAVAILABLE");
        }
        requireFresh(zone, context, true);
    }
}
