package ctu.project.DuriCare.agent.conversation;

import java.time.Instant;
import java.util.List;

public record MessageResponse(Long id, AgentMessage.Role role, String content, String modelUsed,
                              List<ToolInvocationRecorder.Invocation> toolsUsed, Long latencyMs, Instant createdAt) {
}
