package ctu.project.duricare.assistant.service;

import java.util.List;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Component;

import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder.Invocation;
import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder.Outcome;
import ctu.project.duricare.assistant.dto.CareAction;
import ctu.project.duricare.assistant.dto.CarePreparationInput;
import ctu.project.duricare.assistant.dto.CarePreparationResult;
import ctu.project.duricare.care.planning.ai.config.CareAiSettings;
import ctu.project.duricare.care.planning.config.CarePlanSettings;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;

/** Projects generic entry cards only; care domain APIs retain all scope and mutation authority. */
@Component
public final class CareActionProjection {
    public static final String ENTRY_POINT_KEY = "duricare.carePreparationEntryPoint";
    public enum EntryPoint {
        CHAT_ASK
    }

    private final CurrentUserContext users;
    private final CarePlanSettings care;
    private final CareAiSettings ai;

    public CareActionProjection(CurrentUserContext users, CarePlanSettings care, CareAiSettings ai) {
        this.users = users;
        this.care = care;
        this.ai = ai;
    }

    public CarePreparationResult prepare(Integer days, ToolContext context) {
        if (context == null || context.getContext().get(ENTRY_POINT_KEY) != EntryPoint.CHAT_ASK || !available()) {
            return new CarePreparationResult(List.of(), CurrentUserContext.TOOL_REFUSAL);
        }
        try {
            return new CarePreparationResult(List.of(CareAction.openPlanner(days)), null);
        } catch (IllegalArgumentException invalid) {
            return new CarePreparationResult(List.of(), "CARE_PREPARATION_UNAVAILABLE");
        }
    }

    public List<CareAction> project(List<Invocation> invocations) {
        if (!available() || invocations == null) {
            return List.of();
        }
        for (var invocation : invocations) {
            if (invocation == null || !CarePreparationInput.TOOL_NAME.equals(invocation.name())
                    || invocation.outcome() != Outcome.OK) {
                continue;
            }
            var input = CarePreparationInput.fromArguments(invocation.arguments());
            if (input.isPresent()) {
                return List.of(CareAction.openPlanner(input.get().windowDays()));
            }
        }
        return List.of();
    }

    private boolean available() {
        try {
            var identity = users.requireOperationalUser();
            return !identity.systemInvocation() && care.enabled() && ai.enabled();
        } catch (ForbiddenException | AuthenticationException denied) {
            return false;
        }
    }
}
