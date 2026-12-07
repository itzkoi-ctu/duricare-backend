package ctu.project.duricare.care.planning.ai.service;

import java.util.function.Supplier;

import tools.jackson.databind.JsonNode;

public interface CareAiKnowledgePort {
    JsonNode retrieve(String stage, JsonNode requiredReferences);

    <T> T admit(JsonNode references, Supplier<T> persistence);
}
