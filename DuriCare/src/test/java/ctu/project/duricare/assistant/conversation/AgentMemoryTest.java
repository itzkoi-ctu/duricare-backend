package ctu.project.duricare.assistant.conversation;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.Message;

import ctu.project.duricare.assistant.conversation.entity.AgentMessage;
import ctu.project.duricare.assistant.conversation.service.AgentMemory;

import static org.assertj.core.api.Assertions.assertThat;

class AgentMemoryTest {
    private AgentMessage message(AgentMessage.Role role, String text) {
        var value = new AgentMessage();
        value.setRole(role);
        value.setContent(text);
        return value;
    }

    @Test
    void latestCompleteTurnsAreChronologicalAndBoundedByCount() {
        var history = new AgentMemory(1, 100)
                .history(List.of(message(AgentMessage.Role.ASSISTANT, "a2"), message(AgentMessage.Role.USER, "u2"),
                        message(AgentMessage.Role.ASSISTANT, "a1"), message(AgentMessage.Role.USER, "u1")));
        assertThat(history).extracting(Message::getText).containsExactly("u2", "a2");
    }

    @Test
    void budgetExcludesWholeOldPairInsteadOfOrphaningOrTruncatingAdvice() {
        var rows = List.of(message(AgentMessage.Role.ASSISTANT, "a2"), message(AgentMessage.Role.USER, "u2"),
                message(AgentMessage.Role.ASSISTANT, "long old answer"), message(AgentMessage.Role.USER, "old"));
        assertThat(new AgentMemory(6, 5).history(rows)).extracting(Message::getText).containsExactly("u2", "a2");
        assertThat(new AgentMemory(6, 1).history(rows)).isEmpty();
    }
}
