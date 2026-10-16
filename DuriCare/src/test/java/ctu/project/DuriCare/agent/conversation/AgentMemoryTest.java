package ctu.project.DuriCare.agent.conversation;

import org.junit.jupiter.api.Test;

import java.util.*;

import static org.assertj.core.api.Assertions.*;

class AgentMemoryTest {
    private AgentMessage message(AgentMessage.Role role, String text) {
        var value = new AgentMessage();
        value.setRole(role);
        value.setContent(text);
        return value;
    }

    @Test
    void latestCompleteTurnsAreChronologicalAndBoundedByCount() {
        var history = new AgentMemory(1, 100).history(List.of(message(AgentMessage.Role.ASSISTANT, "a2"),
                message(AgentMessage.Role.USER, "u2"), message(AgentMessage.Role.ASSISTANT, "a1"), message(AgentMessage.Role.USER, "u1")));
        assertThat(history).extracting(org.springframework.ai.chat.messages.Message::getText).containsExactly("u2", "a2");
    }

    @Test
    void budgetExcludesWholeOldPairInsteadOfOrphaningOrTruncatingAdvice() {
        var rows = List.of(message(AgentMessage.Role.ASSISTANT, "a2"), message(AgentMessage.Role.USER, "u2"),
                message(AgentMessage.Role.ASSISTANT, "long old answer"), message(AgentMessage.Role.USER, "old"));
        assertThat(new AgentMemory(6, 5).history(rows)).extracting(org.springframework.ai.chat.messages.Message::getText).containsExactly("u2", "a2");
        assertThat(new AgentMemory(6, 1).history(rows)).isEmpty();
    }
}
