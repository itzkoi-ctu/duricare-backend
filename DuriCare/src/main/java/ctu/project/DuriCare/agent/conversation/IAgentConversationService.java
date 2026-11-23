package ctu.project.DuriCare.agent.conversation;

import ctu.project.DuriCare.agent.dto.*;

import java.util.*;

public interface IAgentConversationService {
    AgentAskResponse ask(AgentAskRequest request);

    List<ConversationSummary> list();

    List<MessageResponse> messages(UUID id);

    void delete(UUID id);

    default ctu.project.DuriCare.knowledge.governance.GovernedKnowledgeRepository.Passage passage(UUID conversationId, Long messageId, UUID citationId, UUID chunkId) {
        throw new ctu.project.DuriCare.device.exception.ResourceNotFoundException("Citation not found");
    }
}
