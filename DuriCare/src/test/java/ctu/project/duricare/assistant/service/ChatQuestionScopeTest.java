package ctu.project.duricare.assistant.service;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChatQuestionScopeTest {
    @ParameterizedTest
    @EnumSource(ChatQuestionScope.class)
    void acceptsExactlyDefinedLabelsWithSurroundingWhitespace(ChatQuestionScope value) {
        var response = new ChatResponse(List.of(new Generation(new AssistantMessage(" \n" + value.name() + "\n"))));
        assertThat(ChatQuestionScope.parse(response)).isEqualTo(value);
        assertThat(value.reply() == null).isEqualTo(value == ChatQuestionScope.IN_SCOPE);
    }
    @Test
    void rejectsMissingMultipleOrLongCompletions() {
        assertThatThrownBy(() -> ChatQuestionScope.parse(null)).isInstanceOf(ChatQuestionScope.InvalidResponse.class);
        assertThatThrownBy(() -> ChatQuestionScope.parse(new ChatResponse(List.of())))
                .isInstanceOf(ChatQuestionScope.InvalidResponse.class);
        var generation = new Generation(new AssistantMessage("IN_SCOPE"));
        assertThatThrownBy(() -> ChatQuestionScope.parse(new ChatResponse(List.of(generation, generation))))
                .isInstanceOf(ChatQuestionScope.InvalidResponse.class);
        assertThatThrownBy(() -> ChatQuestionScope
                .parse(new ChatResponse(List.of(new Generation(new AssistantMessage(" ".repeat(65) + "IN_SCOPE"))))))
                .isInstanceOf(ChatQuestionScope.InvalidResponse.class);
    }
}
