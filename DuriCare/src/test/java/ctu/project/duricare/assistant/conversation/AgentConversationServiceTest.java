package ctu.project.duricare.assistant.conversation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.assistant.conversation.entity.AgentConversation;
import ctu.project.duricare.assistant.conversation.entity.AgentMessage;
import ctu.project.duricare.assistant.conversation.repository.AgentConversationRepository;
import ctu.project.duricare.assistant.conversation.repository.AgentMessageRepository;
import ctu.project.duricare.assistant.conversation.service.AgentConversationService;
import ctu.project.duricare.assistant.conversation.service.AgentMemory;
import ctu.project.duricare.assistant.conversation.service.AgentRateLimiter;
import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder;
import ctu.project.duricare.assistant.dto.AgentAskRequest;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.AuthTestSupport;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.platform.config.ApiHistoryLimits;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNotNull;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyList;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.isNotNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AgentConversationServiceTest {
    final AgentConversationRepository conversations = mock(AgentConversationRepository.class);
    final AgentMessageRepository messages = mock(AgentMessageRepository.class);
    final UserRepository users = mock(UserRepository.class);
    final CurrentUserContext identity = AuthTestSupport.adminContext();
    final ZoneRepository zones = mock(ZoneRepository.class);
    final AgentChatService chat = mock(AgentChatService.class);
    final AgentConversationService service = new AgentConversationService(conversations, messages, users, identity,
            zones, chat, new AgentMemory(6, 12000), new AgentRateLimiter(10), new ObjectMapper(),
            new ApiHistoryLimits(30, 20000, 100, 500));

    @BeforeEach
    void setup() {
        var user = new User();
        user.setId(1L);
        user.setEmail("admin@test.invalid");
        user.setRole(Role.ADMIN);
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(zones.findAllByOrderByCodeAsc()).thenReturn(List.of());
        when(messages.findByConversation_IdOrderByIdDesc(any(), any())).thenReturn(List.of());
        when(conversations.saveAndFlush(any())).thenAnswer(invocation -> {
            AgentConversation c = invocation.getArgument(0);
            c.setId(UUID.randomUUID());
            return c;
        });
    }

    @Test
    void newChatSavesCompletedPairWithTraceAndReturnsCompatibleFields() {
        when(chat.ask(anyString(), anyList(), anyString(), any())).thenAnswer(invocation -> {
            ToolInvocationRecorder recorder = invocation.getArgument(3);
            recorder.record("getSensorData", "{\"zoneCode\":\"zoneA\"}", "{\"soilMoisture\":100}");
            return new AgentChatService.Result<>("answer", "gemini/test");
        });
        var response = service.ask(new AgentAskRequest("question"));
        assertThat(response.answer()).isEqualTo("answer");
        assertThat(response.conversationId()).isNotNull();
        var capture = ArgumentCaptor.forClass(AgentMessage.class);
        verify(messages, times(2)).save(capture.capture());
        assertThat(capture.getAllValues()).extracting(AgentMessage::getRole).containsExactly(AgentMessage.Role.USER,
                AgentMessage.Role.ASSISTANT);
        var saved = capture.getAllValues().get(1);
        assertThat(saved.getToolsUsed()).isEqualTo(new ObjectMapper().writeValueAsString(response.toolsUsed()));
        assertThat(saved.getLatencyMs()).isGreaterThanOrEqualTo(0);
    }

    @Test
    void foreignConversationCannotBeReadDeletedOrContinuedEvenByAdmin() {
        UUID foreign = UUID.randomUUID();
        when(conversations.findByIdAndUser_Id(foreign, 1L)).thenReturn(Optional.empty());
        when(conversations.findOwnedForUpdate(foreign, 1L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.messages(foreign)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.delete(foreign)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.ask(new AgentAskRequest("q", foreign, null)))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(chat, messages);
    }

    @Test
    void unauthorizedHintIsRejectedBeforeCreationOrLlmAndListingIsRepositoryScoped() {
        doThrow(new ForbiddenException()).when(identity).assertZoneAccess("other");
        assertThatThrownBy(() -> service.ask(new AgentAskRequest("q", null, "other")))
                .isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(conversations, chat, messages);
        when(conversations.findByUser_IdOrderByUpdatedAtDescIdDesc(eq(1L), any())).thenReturn(List.of());
        assertThat(service.list()).isEmpty();
        verify(conversations).findByUser_IdOrderByUpdatedAtDescIdDesc(eq(1L), any());
    }

    @Test
    void existingHistoryAndNewZoneHintArePassedWithoutReusingOldZoneAsAnAuthorizationBypass() {
        UUID id = UUID.randomUUID();
        var c = new AgentConversation();
        c.setId(id);
        c.setZoneCode("zoneA");
        when(conversations.findOwnedForUpdate(id, 1L)).thenReturn(Optional.of(c));
        var answer = new AgentMessage();
        answer.setRole(AgentMessage.Role.ASSISTANT);
        answer.setContent("first answer");
        var question = new AgentMessage();
        question.setRole(AgentMessage.Role.USER);
        question.setContent("first question");
        when(messages.findByConversation_IdOrderByIdDesc(eq(id), any())).thenReturn(List.of(answer, question));
        when(chat.ask(anyString(), anyList(), anyString(), any()))
                .thenReturn(new AgentChatService.Result<>("second answer", "deepseek/test"));
        service.ask(new AgentAskRequest("còn khu B?", id, "zoneB"));
        verify(identity).assertZoneAccess("zoneB");
        verify(chat).ask(eq("còn khu B?"), argThat(h -> h.size() == 2 && h.get(0).getText().equals("first question")),
                contains("currently viewing zone \"zoneB\""), any());
    }
}
