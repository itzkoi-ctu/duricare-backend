package ctu.project.DuriCare.knowledge.importing.ai;
import java.util.*;
import java.util.function.Supplier;
public interface IAiSuggestionService {
    Map<String,Object> capabilities(UUID importId);
    AiBlocks.SourceMap sourceMap(UUID importId);
    AiSuggestionService.Created create(UUID importId,Supplier<AiProtocol.Create> request);
    Map<String,Object> get(UUID importId,UUID operationId);
    Map<String,Object> cancel(UUID importId,UUID operationId,Supplier<AiProtocol.Cancel> request);
}
