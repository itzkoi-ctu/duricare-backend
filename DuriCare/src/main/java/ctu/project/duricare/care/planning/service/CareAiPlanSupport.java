package ctu.project.duricare.care.planning.service;

import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.dto.CareActor;
import ctu.project.duricare.care.planning.dto.CareCommand;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;

/** Optional planning extension. The ordinary manual scheduler does not depend on the AI implementation. */
public interface CareAiPlanSupport {
    JsonNode adopt(CareActor actor, CareCommand command);
    void validateActivation(long zone, JsonNode snapshot);

    default void validateRead(long zone, JsonNode snapshot) {
        throw new CarePlanFailure(503, "CPB_READ_UNAVAILABLE");
    }
    JsonNode capabilities();
}
