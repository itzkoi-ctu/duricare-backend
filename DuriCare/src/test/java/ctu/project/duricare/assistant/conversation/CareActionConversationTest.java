package ctu.project.duricare.assistant.conversation;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.context.SecurityContextHolder;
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
import ctu.project.duricare.assistant.dto.CareAction;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.assistant.service.CareActionProjection;
import ctu.project.duricare.care.planning.ai.config.CareAiSettings;
import ctu.project.duricare.care.planning.config.CarePlanSettings;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.identity.security.ZoneScopeLookup;
import ctu.project.duricare.platform.config.ApiHistoryLimits;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CareActionConversationTest {
    private final AgentConversationRepository conversations = mock(AgentConversationRepository.class);
    private final AgentMessageRepository messages = mock(AgentMessageRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final CurrentUserContext identity = new CurrentUserContext(mock(ZoneScopeLookup.class));
    private final ZoneRepository zones = mock(ZoneRepository.class);
    private final AgentChatService chat = mock(AgentChatService.class);
    private final CarePlanSettings care = mock(CarePlanSettings.class);
    private final CareAiSettings ai = mock(CareAiSettings.class);
    private final ObjectMapper json = new ObjectMapper();
    private final UUID id = UUID.randomUUID();
    private final User user = new User();
    private AgentConversationService service;

    @BeforeEach
    void setup() {
        identity.withIdentity(new CurrentUserContext.Identity("admin@test.invalid", Role.ADMIN, null, false));
        user.setId(1L);
        user.setEmail("admin@test.invalid");
        user.setRole(Role.ADMIN);
        user.setEnabled(true);
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        var conversation = new AgentConversation();
        conversation.setId(id);
        when(conversations.findByIdAndUser_Id(id, 1L)).thenReturn(Optional.of(conversation));
        when(conversations.saveAndFlush(any())).thenAnswer(i -> {
            AgentConversation c = i.getArgument(0);
            c.setId(id);
            return c;
        });
        when(zones.findAllByOrderByCodeAsc()).thenReturn(List.of());
        when(messages.findByConversation_IdOrderByIdDesc(any(), any())).thenReturn(List.of());
        when(care.enabled()).thenReturn(true);
        when(ai.enabled()).thenReturn(true);
        var beans = new DefaultListableBeanFactory();
        beans.registerSingleton("careEntry", new CareActionProjection(identity, care, ai));
        service = new AgentConversationService(conversations, messages, users, identity, zones, chat,
                new AgentMemory(6, 12000), new AgentRateLimiter(10), json,
                new ApiHistoryLimits(30, 20000, 100, 500), null, null,
                beans.getBeanProvider(CareActionProjection.class));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private AgentMessage history(String tools) {
        var m = new AgentMessage();
        m.setRole(AgentMessage.Role.ASSISTANT);
        m.setContent("TEST neutral historical answer");
        m.setToolsUsed(tools);
        when(messages.findByConversation_IdOrderByIdAsc(eq(id), any())).thenReturn(List.of(m));
        return m;
    }

    private String validTools() {
        var r = new ToolInvocationRecorder("TEST-history");
        r.record("prepareCarePlan", "{\"windowDays\":7}",
                "{\"careActions\":[{\"schemaVersion\":\"CHAT-CARE-1\","
                        + "\"kind\":\"OPEN_CARE_PLANNER\",\"windowDays\":7}],\"error\":null}");
        return json.writeValueAsString(r.snapshot());
    }

    @Test
    void immediateResponseAndOwnedHistorySharePersistedProjectionAndUserMessageHasNoAction() {
        when(chat.ask(anyString(), anyList(), anyString(), any())).thenAnswer(i -> {
            ToolInvocationRecorder r = i.getArgument(3);
            r.record("prepareCarePlan", "{\"windowDays\":7}",
                    "{\"careActions\":[{\"schemaVersion\":\"CHAT-CARE-1\","
                            + "\"kind\":\"OPEN_CARE_PLANNER\",\"windowDays\":7}],\"error\":null}");
            return new AgentChatService.Result<>("TEST open form", "TEST-model");
        });
        var reply = service.ask(new AgentAskRequest("TEST open form"));
        assertThat(reply.careActions()).containsExactly(CareAction.openPlanner(7));
        var saved = ArgumentCaptor.forClass(AgentMessage.class);
        verify(messages, times(2)).save(saved.capture());
        when(messages.findByConversation_IdOrderByIdAsc(eq(id), any())).thenReturn(saved.getAllValues());
        var restored = service.messages(id);
        assertThat(restored.get(0).careActions()).isEmpty();
        assertThat(restored.get(1).careActions()).isEqualTo(reply.careActions());
        assertThat(saved.getAllValues().get(1).getToolsUsed()).isEqualTo(validTools());
    }

    @Test
    void userTextCannotForgeActionEvenIfItContainsDescriptorOrStoredToolShape() {
        var m = history(validTools());
        m.setRole(AgentMessage.Role.USER);
        m.setContent(validTools());
        assertThat(service.messages(id).get(0).careActions()).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "{}", "not-json PRIVATE_METADATA", "[null]",
            "[{\"name\":\"prepareCarePlan\",\"arguments\":{},\"outcome\":\"FUTURE\"}]"})
    void malformedHistoricalMetadataDoesNotExposePayloadOrBreakMessageRead(String document) {
        history(document);
        var restored = service.messages(id).get(0);
        assertThat(restored.careActions()).isEmpty();
        assertThat(restored.toolsUsed()).isEmpty();
        assertThat(json.writeValueAsString(restored)).doesNotContain("PRIVATE_METADATA");
    }

    @Test
    void oldHistoryAndNormalAskHaveEmptyActions() {
        history("[]");
        assertThat(service.messages(id).get(0).careActions()).isEmpty();
        when(chat.ask(anyString(), anyList(), anyString(), any()))
                .thenReturn(new AgentChatService.Result<>("TEST ordinary answer", "TEST-model"));
        assertThat(service.ask(new AgentAskRequest("TEST ordinary question")).careActions()).isEmpty();
    }

    @Test
    void capabilityChangeSuppressesPreviouslyStoredEntry() {
        history(validTools());
        assertThat(service.messages(id).get(0).careActions()).hasSize(1);
        when(ai.enabled()).thenReturn(false);
        assertThat(service.messages(id).get(0).careActions()).isEmpty();
        when(ai.enabled()).thenReturn(true);
        when(care.enabled()).thenReturn(false);
        assertThat(service.messages(id).get(0).careActions()).isEmpty();
    }

    @Test
    void disabledDeletedAnonymousOrExpertActorCannotReadHistoricalAction() {
        history(validTools());
        user.setEnabled(false);
        assertThatThrownBy(() -> service.messages(id))
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.messages(id))
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
        identity.withIdentity(new CurrentUserContext.Identity(user.getEmail(), Role.EXPERT, null, false));
        assertThatThrownBy(() -> service.messages(id)).isInstanceOf(ForbiddenException.class);
        SecurityContextHolder.clearContext();
        assertThatThrownBy(() -> service.messages(id))
                .isInstanceOf(AuthenticationCredentialsNotFoundException.class);
        verifyNoInteractions(messages);
    }

    @Test
    void foreignConversationCannotExposeActionEvenToAdmin() {
        assertThatThrownBy(() -> service.messages(UUID.randomUUID())).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(messages, chat);
    }
}
