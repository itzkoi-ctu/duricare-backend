package ctu.project.duricare.care.planning.service;

import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.dto.CareActor;
import ctu.project.duricare.care.planning.dto.CareCommand;

/** Optional planning extension. The ordinary manual scheduler does not depend on the AI implementation. */
public interface CareAiPlanSupport {
    JsonNode adopt(CareActor actor, CareCommand command);
    void validateActivation(long zone, JsonNode snapshot);
    JsonNode capabilities();
}
