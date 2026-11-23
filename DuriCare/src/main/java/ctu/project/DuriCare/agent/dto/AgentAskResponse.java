package ctu.project.DuriCare.agent.dto;

public record AgentAskResponse(String answer, String modelUsed, java.util.UUID conversationId,
                               java.util.List<ctu.project.DuriCare.agent.conversation.ToolInvocationRecorder.Invocation> toolsUsed,
                               Long messageId, ctu.project.DuriCare.agent.knowledge.KnowledgeCitations.Envelope citations) {
    public AgentAskResponse(String answer, String modelUsed, java.util.UUID conversationId,
                            java.util.List<ctu.project.DuriCare.agent.conversation.ToolInvocationRecorder.Invocation> toolsUsed) {
        this(answer, modelUsed, conversationId, toolsUsed, null, ctu.project.DuriCare.agent.knowledge.KnowledgeCitations.none());
    }
}
