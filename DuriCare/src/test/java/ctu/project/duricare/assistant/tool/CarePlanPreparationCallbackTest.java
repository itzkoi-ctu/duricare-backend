package ctu.project.duricare.assistant.tool;

import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.security.core.context.SecurityContextHolder;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.assistant.config.AuthorizedToolCallback;
import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder;
import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder.Outcome;
import ctu.project.duricare.assistant.service.CareActionProjection;
import ctu.project.duricare.care.planning.ai.config.CareAiSettings;
import ctu.project.duricare.care.planning.config.CarePlanSettings;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.identity.security.ZoneScopeLookup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class CarePlanPreparationCallbackTest {
    private final ZoneScopeLookup zones = mock(ZoneScopeLookup.class);
    private final CurrentUserContext users = new CurrentUserContext(zones);
    private final CareActionProjection projection = new CareActionProjection(users,
            new CarePlanSettings(true, false), new CareAiSettings(true));
    private final ToolCallback callback = new AuthorizedToolCallback(
            ToolCallbacks.from(new CarePlanPreparationTool(projection))[0], users);
    private final ToolInvocationRecorder recorder = new ToolInvocationRecorder("TEST-callback");
    private final ObjectMapper json = new ObjectMapper();

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private ToolContext trusted() {
        return new ToolContext(Map.of(CurrentUserContext.TOOL_CONTEXT_KEY,
                new CurrentUserContext.Identity("owner@test.invalid", Role.OWNER, 1L, false),
                CareActionProjection.ENTRY_POINT_KEY, CareActionProjection.EntryPoint.CHAT_ASK,
                ToolInvocationRecorder.CONTEXT_KEY, recorder));
    }

    @Test
    void actualSpringAiCallbackPreparesFormAndRestoresThreadIdentity() {
        String output = callback.call("{\"windowDays\":7}", trusted());
        assertThat(json.readTree(output).path("careActions").get(0).path("windowDays").asInt()).isEqualTo(7);
        assertThat(recorder.snapshot()).hasSize(1);
        assertThat(recorder.snapshot().get(0).outcome()).isEqualTo(Outcome.OK);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verifyNoInteractions(zones);
    }

    @Test
    void callbackWithoutContextCannotPrepareEvenOnAnAuthenticatedThread() {
        try (var ignored = users.withIdentity(
                new CurrentUserContext.Identity("owner@test.invalid", Role.OWNER, 1L, false))) {
            assertThat(json.readTree(callback.call("{}")).path("careActions").isEmpty()).isTrue();
            assertThat(json.readTree(callback.call("{\"windowDays\":\"7\"}"))
                    .path("careActions").isEmpty()).isTrue();
        }
    }

    @Test
    void schemaHasNoActorScopeUrlsCommandsOrToolContextArgument() {
        String schema = callback.getToolDefinition().inputSchema();
        assertThat(schema).contains("windowDays").doesNotContain("actorId", "farmId", "zoneId", "ToolContext",
                "operationId", "gramsPerTree", "url");
        assertThat(callback.getToolDefinition().name()).isEqualTo("prepareCarePlan");
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"windowDays\":\"7\"}", "{\"windowDays\":1.5}", "{\"windowDays\":true}",
            "{\"windowDays\":0}", "{\"windowDays\":31}", "{\"windowDays\":7,\"actorId\":3}",
            "{\"windowDays\":7,\"windowDays\":8}", "{} {}"})
    void rawBoundaryRejectsBeforeFrameworkCoercion(String input) {
        assertThat(json.readTree(callback.call(input, trusted())).path("careActions").isEmpty()).isTrue();
        assertThat(recorder.snapshot()).hasSize(1);
        assertThat(recorder.snapshot().get(0).outcome()).isEqualTo(Outcome.EMPTY);
        verifyNoInteractions(zones);
    }

    @Test
    void missingOrForgedEntryPointAndUnattendedIdentityCannotPrepare() {
        var identity = new CurrentUserContext.Identity("owner@test.invalid", Role.OWNER, 1L, false);
        String missing = callback.call("{}", new ToolContext(Map.of(CurrentUserContext.TOOL_CONTEXT_KEY, identity)));
        assertThat(json.readTree(missing).path("careActions").isEmpty()).isTrue();
        String forged = callback.call("{}", new ToolContext(Map.of(CurrentUserContext.TOOL_CONTEXT_KEY, identity,
                CareActionProjection.ENTRY_POINT_KEY, "CHAT_ASK")));
        assertThat(json.readTree(forged).path("careActions").isEmpty()).isTrue();
        assertThat(callback.call("{}", new ToolContext(Map.of()))).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
        var system = new CurrentUserContext.Identity("scheduler", Role.OWNER, 1L, true);
        String unattended = callback.call("{}", new ToolContext(Map.of(CurrentUserContext.TOOL_CONTEXT_KEY, system,
                CareActionProjection.ENTRY_POINT_KEY, CareActionProjection.EntryPoint.CHAT_ASK)));
        assertThat(json.readTree(unattended).path("careActions").isEmpty()).isTrue();
    }
}
