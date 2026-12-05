package ctu.project.duricare.assistant.conversation.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import ctu.project.duricare.assistant.conversation.entity.AgentMessage;

/**
 * Only complete user/assistant pairs fit in the budget; historical tools are never replayed.
 */
@Component
public class AgentMemory {
    private final int maxTurns;
    private final int maxCharacters;

    public AgentMemory(@Value("${agent.memory.max-turns:6}") int maxTurns,
            @Value("${agent.memory.max-characters:12000}") int maxCharacters) {
        if (maxTurns < 1 || maxTurns > 100 || maxCharacters < 1 || maxCharacters > 100000) {
            throw new IllegalArgumentException("Invalid agent memory limits");
        }
        this.maxTurns = maxTurns;
        this.maxCharacters = maxCharacters;
    }

    public int messageLimit() {
        return maxTurns * 2;
    }

    public List<Message> history(List<AgentMessage> newestFirst) {
        List<Message> result = new ArrayList<>();
        int used = 0;
        for (int i = 0; i + 1 < Math.min(newestFirst.size(), messageLimit()); i += 2) {
            var assistant = newestFirst.get(i);
            var user = newestFirst.get(i + 1);
            if (assistant.getRole() != AgentMessage.Role.ASSISTANT || user.getRole() != AgentMessage.Role.USER) {
                break;
            }
            int size = assistant.getContent().length() + user.getContent().length();
            if (size > maxCharacters - used) {
                break;
            }
            result.add(0, new AssistantMessage(assistant.getContent()));
            result.add(0, new UserMessage(user.getContent()));
            used += size;
        }
        return List.copyOf(result);
    }
}
