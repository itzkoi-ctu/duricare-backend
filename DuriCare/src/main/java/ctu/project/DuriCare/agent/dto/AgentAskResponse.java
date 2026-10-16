package ctu.project.DuriCare.agent.dto;

public record AgentAskResponse(String answer, String modelUsed, java.util.UUID conversationId,
                               java.util.List<ctu.project.DuriCare.agent.conversation.ToolInvocationRecorder.Invocation> toolsUsed) {
}
