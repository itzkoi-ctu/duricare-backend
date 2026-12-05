package ctu.project.duricare.assistant.dto;

import java.util.List;
import java.util.UUID;

import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder.Invocation;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitations;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitations.Envelope;

public record AgentAskResponse(String answer, String modelUsed, UUID conversationId, List<Invocation> toolsUsed,
        Long messageId, Envelope citations) {
    public AgentAskResponse(String answer, String modelUsed, UUID conversationId, List<Invocation> toolsUsed) {
        this(answer, modelUsed, conversationId, toolsUsed, null, KnowledgeCitations.none());
    }
}
