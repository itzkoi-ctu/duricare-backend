package ctu.project.duricare.assistant.config;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;
import org.springframework.security.core.AuthenticationException;

import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder;
import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder.Outcome;
import ctu.project.duricare.assistant.dto.CarePreparationInput;
import ctu.project.duricare.assistant.dto.CarePreparationResult;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;

/**
 * Propagate trusted application context when Spring AI runs callbacks on worker threads.
 * Identity is supplied through ToolContext, never through LLM-generated tool arguments.
 */
public class AuthorizedToolCallback implements ToolCallback {
    private final ToolCallback delegate;
    private final CurrentUserContext users;

    public AuthorizedToolCallback(ToolCallback delegate, CurrentUserContext users) {
        this.delegate = delegate;
        this.users = users;
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return delegate.getToolDefinition();
    }

    @Override
    public ToolMetadata getToolMetadata() {
        return delegate.getToolMetadata();
    }

    @Override
    public String call(String input) {
        if (CarePreparationInput.TOOL_NAME.equals(getToolDefinition().name())) {
            return call(input, null);
        }
        try {
            users.requireOperationalUser();
        } catch (ForbiddenException | AuthenticationException denied) {
            return CurrentUserContext.TOOL_REFUSAL;
        }
        return delegate.call(input);
    }

    @Override
    public String call(String input, ToolContext context) {
        Object recorder = context == null ? null : context.getContext().get(ToolInvocationRecorder.CONTEXT_KEY);
        String output;
        if (CarePreparationInput.TOOL_NAME.equals(getToolDefinition().name())
                && (context == null || CarePreparationInput.decode(input).isEmpty())) {
            if (recorder instanceof ToolInvocationRecorder recording) {
                recording.record(getToolDefinition().name(), input, Outcome.EMPTY);
            }
            return CarePreparationResult.UNAVAILABLE_JSON;
        }
        try {
            output = invoke(input, context);
        } catch (RuntimeException failure) {
            if (recorder instanceof ToolInvocationRecorder recording) {
                recording.record(getToolDefinition().name(), input, Outcome.EMPTY);
            }
            throw failure;
        }
        if (recorder instanceof ToolInvocationRecorder recording) {
            recording.record(getToolDefinition().name(), input, output);
        }
        return output;
    }

    private String invoke(String input, ToolContext context) {
        Object identity = context == null ? null : context.getContext().get(CurrentUserContext.TOOL_CONTEXT_KEY);
        if (identity instanceof CurrentUserContext.Identity trusted) {
            try (var scope = users.withIdentity(trusted)) {
                try {
                    users.requireOperationalUser();
                } catch (ForbiddenException | AuthenticationException denied) {
                    return CurrentUserContext.TOOL_REFUSAL;
                }
                return delegate.call(input, context);
            }
        }
        // No trusted context: scoped tools fail closed and return their safe refusal.
        try {
            users.requireOperationalUser();
        } catch (ForbiddenException | AuthenticationException denied) {
            return CurrentUserContext.TOOL_REFUSAL;
        }
        return delegate.call(input, context);
    }
}
