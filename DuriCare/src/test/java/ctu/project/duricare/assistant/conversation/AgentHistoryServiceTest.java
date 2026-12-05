package ctu.project.duricare.assistant.conversation;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.assistant.conversation.dto.ConversationSummary;
import ctu.project.duricare.assistant.conversation.dto.MessageResponse;
import ctu.project.duricare.assistant.conversation.entity.AgentConversation;
import ctu.project.duricare.assistant.conversation.entity.AgentMessage;
import ctu.project.duricare.assistant.conversation.repository.AgentConversationRepository;
import ctu.project.duricare.assistant.conversation.repository.AgentMessageRepository;
import ctu.project.duricare.assistant.conversation.service.AgentConversationService;
import ctu.project.duricare.assistant.conversation.service.AgentMemory;
import ctu.project.duricare.assistant.conversation.service.AgentRateLimiter;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.AuthTestSupport;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.platform.config.ApiHistoryLimits;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AgentHistoryServiceTest {
    final AgentConversationRepository conversations = mock(AgentConversationRepository.class);
    final AgentMessageRepository messages = mock(AgentMessageRepository.class);
    final UserRepository users = mock(UserRepository.class);
    final AgentChatService chat = mock(AgentChatService.class);
    final AgentConversationService service = new AgentConversationService(conversations, messages, users,
            AuthTestSupport.adminContext(), mock(ZoneRepository.class), chat, new AgentMemory(6, 12000),
            new AgentRateLimiter(10), new ObjectMapper(), new ApiHistoryLimits(30, 2, 2, 2));
    final UUID id = UUID.randomUUID();

    @BeforeEach
    void setup() {
        var user = new User();
        user.setId(1L);
        user.setEmail("admin@test.invalid");
        user.setRole(Role.ADMIN);
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
    }

    @Test
    void ownedListAtCapIsCompleteAndOrderIsPreservedWithDatabaseLimit() {
        var first = conversation();
        var second = conversation();
        when(conversations.findByUser_IdOrderByUpdatedAtDescIdDesc(eq(1L), any())).thenReturn(List.of(first, second));
        assertThat(service.list()).extracting(ConversationSummary::id).containsExactly(first.getId(), second.getId());
        verify(conversations).findByUser_IdOrderByUpdatedAtDescIdDesc(eq(1L),
                argThat(p -> p.getOffset() == 0 && p.getPageSize() == 3));
        verifyNoInteractions(messages, chat);
    }

    @Test
    void listOverflowFailsBeforeMappingInsteadOfReturningAPartialArray() {
        when(conversations.findByUser_IdOrderByUpdatedAtDescIdDesc(eq(1L), any()))
                .thenReturn(Arrays.asList(null, null, null));
        assertLimit(() -> service.list(), "Conversation history exceeds 2 conversations.");
        verifyNoInteractions(messages, chat);
    }

    @Test
    void ownedMessagesAtCapKeepIdChronologyAndExistingDtoFields() {
        when(conversations.findByIdAndUser_Id(id, 1L)).thenReturn(Optional.of(conversation()));
        var question = message(10, AgentMessage.Role.USER);
        var answer = message(11, AgentMessage.Role.ASSISTANT);
        when(messages.findByConversation_IdOrderByIdAsc(eq(id), any())).thenReturn(List.of(question, answer));
        var result = service.messages(id);
        assertThat(result).extracting(MessageResponse::id).containsExactly(10L, 11L);
        assertThat(result.get(0).content()).isEqualTo("TEST-content");
        assertThat(result.get(0).createdAt()).isEqualTo(question.getCreatedAt());
        assertThat(result.get(0).toolsUsed()).isEmpty();
        verify(messages).findByConversation_IdOrderByIdAsc(eq(id),
                argThat(p -> p.getOffset() == 0 && p.getPageSize() == 3));
        verifyNoInteractions(chat);
    }

    @Test
    void messageOverflowFailsBeforeParsingStoredContent() {
        when(conversations.findByIdAndUser_Id(id, 1L)).thenReturn(Optional.of(conversation()));
        when(messages.findByConversation_IdOrderByIdAsc(eq(id), any())).thenReturn(Arrays.asList(null, null, null));
        assertLimit(() -> service.messages(id), "Conversation history exceeds 2 messages.");
        verifyNoInteractions(chat);
    }

    @Test
    void missingOrForeignConversationIs404BeforeReadingAnyMessagesEvenForAdmin() {
        assertThatThrownBy(() -> service.messages(id)).isInstanceOf(ResourceNotFoundException.class);
        verify(conversations).findByIdAndUser_Id(id, 1L);
        verifyNoInteractions(messages, chat);
    }

    @Test
    void emptyOwnedHistoriesRemainEmptyArrays() {
        when(conversations.findByIdAndUser_Id(id, 1L)).thenReturn(Optional.of(conversation()));
        assertThat(service.list()).isEmpty();
        assertThat(service.messages(id)).isEmpty();
        verifyNoInteractions(chat);
    }

    private AgentConversation conversation() {
        var c = new AgentConversation();
        c.setId(UUID.randomUUID());
        c.setTitle("TEST-title");
        c.setCreatedAt(Instant.parse("2026-10-01T00:00:00Z"));
        c.setUpdatedAt(c.getCreatedAt());
        return c;
    }

    private AgentMessage message(long id, AgentMessage.Role role) {
        var m = new AgentMessage();
        m.setId(id);
        m.setRole(role);
        m.setContent("TEST-content");
        m.setCreatedAt(Instant.parse("2026-10-01T00:00:00Z").plusSeconds(id));
        return m;
    }

    private void assertLimit(ThrowingCallable action, String message) {
        assertThatThrownBy(action).isInstanceOfSatisfying(ResponseStatusException.class, e -> {
            assertThat(e.getStatusCode().value()).isEqualTo(400);
            assertThat(e.getReason()).isEqualTo(message);
        });
    }
}
