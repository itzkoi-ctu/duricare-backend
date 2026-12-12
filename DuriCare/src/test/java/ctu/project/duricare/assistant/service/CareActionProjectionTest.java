package ctu.project.duricare.assistant.service;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.security.core.context.SecurityContextHolder;

import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder;
import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder.Invocation;
import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder.Outcome;
import ctu.project.duricare.assistant.dto.CareAction;
import ctu.project.duricare.care.planning.ai.config.CareAiSettings;
import ctu.project.duricare.care.planning.config.CarePlanSettings;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.identity.security.ZoneScopeLookup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class CareActionProjectionTest {
    private final CurrentUserContext users = new CurrentUserContext(mock(ZoneScopeLookup.class));
    private final CareActionProjection projection = projection(true, true);

    @BeforeEach
    void owner() {
        users.withIdentity(new CurrentUserContext.Identity("owner@test.invalid", Role.OWNER, 1L, false));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    private CareActionProjection projection(boolean care, boolean ai) {
        return new CareActionProjection(users, new CarePlanSettings(care, false), new CareAiSettings(ai));
    }

    private ToolContext context(Object marker) {
        return new ToolContext(Map.of(CareActionProjection.ENTRY_POINT_KEY, marker));
    }

    @Test
    void trustedChatPreparesOnlyGenericDescriptorWithoutScopeOrDoses() {
        var prepared = projection.prepare(7, context(CareActionProjection.EntryPoint.CHAT_ASK));
        assertThat(prepared.error()).isNull();
        assertThat(prepared.careActions()).containsExactly(CareAction.openPlanner(7));
        assertThat(projection.prepare(null, context(CareActionProjection.EntryPoint.CHAT_ASK)).careActions())
                .containsExactly(CareAction.openPlanner(null));
        assertThat(projection.prepare(0, context(CareActionProjection.EntryPoint.CHAT_ASK)).careActions()).isEmpty();
    }

    @Test
    void missingOrStringMarkerCannotForgeJavaEntryPoint() {
        assertThat(projection.prepare(7, null).careActions()).isEmpty();
        assertThat(projection.prepare(7, new ToolContext(Map.of())).careActions()).isEmpty();
        assertThat(projection.prepare(7, context("CHAT_ASK")).careActions()).isEmpty();
    }

    @Test
    void schedulerSystemIdentityRefusesEvenIfSomeoneReusesTheChatMarker() {
        try (var ignored = users.systemFarm(1L)) {
            assertThat(projection.prepare(7, context(CareActionProjection.EntryPoint.CHAT_ASK)).careActions()).isEmpty();
            assertThat(projection.project(List.of(ok(7)))).isEmpty();
        }
    }

    @Test
    void expertAnonymousAndMalformedOwnerIdentityAreRefused() {
        users.withIdentity(new CurrentUserContext.Identity("expert@test.invalid", Role.EXPERT, null, false));
        assertThat(projection.project(List.of(ok(7)))).isEmpty();
        assertThat(projection.prepare(7, context(CareActionProjection.EntryPoint.CHAT_ASK)).careActions()).isEmpty();
        SecurityContextHolder.clearContext();
        assertThat(projection.project(List.of(ok(7)))).isEmpty();
        users.withIdentity(new CurrentUserContext.Identity("bad@test.invalid", Role.OWNER, null, false));
        assertThat(projection.project(List.of(ok(7)))).isEmpty();
    }

    @Test
    void adminAndOwnerProjectTheSameFormWithoutAnyFarmLookup() {
        assertThat(projection.project(List.of(ok(7)))).containsExactly(CareAction.openPlanner(7));
        users.withIdentity(new CurrentUserContext.Identity("admin@test.invalid", Role.ADMIN, null, false));
        assertThat(projection.project(List.of(ok(7)))).containsExactly(CareAction.openPlanner(7));
    }

    @Test
    void disabledCareOrAiDoesNotProduceCurrentOrHistoricalActions() {
        for (var unavailable : List.of(projection(false, true), projection(true, false), projection(false, false))) {
            assertThat(unavailable.project(List.of(ok(7)))).isEmpty();
            assertThat(unavailable.prepare(7, context(CareActionProjection.EntryPoint.CHAT_ASK)).careActions()).isEmpty();
        }
    }

    @Test
    void projectionUsesFirstValidInvocationAndNeverParsesModelAnswerText() {
        var invalid = new Invocation("prepareCarePlan", Map.of("windowDays", "7"), Outcome.OK);
        var denied = new Invocation("prepareCarePlan", Map.of("windowDays", 1), Outcome.DENIED);
        assertThat(projection.project(List.of(invalid, denied, ok(7), ok(8))))
                .containsExactly(CareAction.openPlanner(7));
        assertThat(projection.project(List.of(new Invocation("ACTIVATE_PLAN", Map.of(), Outcome.OK)))).isEmpty();
        assertThat(projection.project(null)).isEmpty();
        assertThat(projection.project(List.of())).isEmpty();
        assertThat(projection.project(List.of(new Invocation("prepareCarePlan", Map.of(), Outcome.EMPTY)))).isEmpty();
    }

    @Test
    void recorderRetainsOnlyBoundedMetadataAndRejectsMismatchedOrForgedOutput() {
        var recorder = new ToolInvocationRecorder("TEST-care");
        String output = "{\"careActions\":[{\"schemaVersion\":\"CHAT-CARE-1\","
                + "\"kind\":\"OPEN_CARE_PLANNER\",\"windowDays\":7}],\"error\":null}";
        recorder.record("prepareCarePlan", "{\"windowDays\":7}", output);
        assertThat(recorder.snapshot().get(0).arguments()).containsExactlyEntriesOf(Map.of("windowDays", 7));
        assertThat(projection.project(recorder.snapshot())).containsExactly(CareAction.openPlanner(7));
        recorder.record("prepareCarePlan", "{\"windowDays\":8}", output);
        assertThat(recorder.snapshot().get(1).outcome()).isEqualTo(Outcome.EMPTY);
        recorder.record("prepareCarePlan", "{\"windowDays\":7,\"query\":\"PRIVATE_NOT_RECORDED\"}", output);
        assertThat(recorder.snapshot().get(2).arguments()).isEmpty();
        assertThat(recorder.snapshot().get(2).outcome()).isEqualTo(Outcome.EMPTY);
        recorder.record("prepareCarePlan", "{}", "{\"careActions\":[],\"error\":null}");
        assertThat(recorder.snapshot().get(3).outcome()).isEqualTo(Outcome.EMPTY);
    }

    private Invocation ok(int days) {
        return new Invocation("prepareCarePlan", Map.of("windowDays", days), Outcome.OK);
    }
}
