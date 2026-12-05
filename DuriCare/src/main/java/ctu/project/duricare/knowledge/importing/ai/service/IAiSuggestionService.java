package ctu.project.duricare.knowledge.importing.ai.service;

import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import ctu.project.duricare.knowledge.importing.ai.dto.AiBlocks;
import ctu.project.duricare.knowledge.importing.ai.dto.AiProtocol;

public interface IAiSuggestionService {
    Map<String, Object> capabilities(UUID importId);
    AiBlocks.SourceMap sourceMap(UUID importId);
    AiSuggestionService.Created create(UUID importId, Supplier<AiProtocol.Create> request);
    Map<String, Object> get(UUID importId, UUID operationId);
    Map<String, Object> cancel(UUID importId, UUID operationId, Supplier<AiProtocol.Cancel> request);
}
