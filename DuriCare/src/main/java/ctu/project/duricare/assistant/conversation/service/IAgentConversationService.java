package ctu.project.duricare.assistant.conversation.service;

import java.util.List;
import java.util.UUID;

import ctu.project.duricare.assistant.conversation.dto.ConversationSummary;
import ctu.project.duricare.assistant.conversation.dto.MessageResponse;
import ctu.project.duricare.assistant.dto.AgentAskRequest;
import ctu.project.duricare.assistant.dto.AgentAskResponse;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedPassage;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;

public interface IAgentConversationService {
    AgentAskResponse ask(AgentAskRequest request);

    List<ConversationSummary> list();

    List<MessageResponse> messages(UUID id);

    void delete(UUID id);

    default GovernedPassage passage(UUID conversationId, Long messageId, UUID citationId, UUID chunkId) {
        throw new ResourceNotFoundException("Citation not found");
    }
}
