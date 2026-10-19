package ctu.project.DuriCare.agent.config;

import ctu.project.DuriCare.auth.CurrentUserContext;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;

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
        try {
            users.requireOperationalUser();
        } catch (ctu.project.DuriCare.auth.ForbiddenException |
                 org.springframework.security.core.AuthenticationException denied) {
            return CurrentUserContext.TOOL_REFUSAL;
        }
        return delegate.call(input);
    }

    @Override
    public String call(String input, ToolContext context) {
        Object recorder = context == null ? null : context.getContext().get(
                ctu.project.DuriCare.agent.conversation.ToolInvocationRecorder.CONTEXT_KEY);
        String output;
        try {
            output = invoke(input, context);
        } catch (RuntimeException failure) {
            if (recorder instanceof ctu.project.DuriCare.agent.conversation.ToolInvocationRecorder recording)
                recording.record(getToolDefinition().name(), input,
                        ctu.project.DuriCare.agent.conversation.ToolInvocationRecorder.Outcome.EMPTY);
            throw failure;
        }
        if (recorder instanceof ctu.project.DuriCare.agent.conversation.ToolInvocationRecorder recording)
            recording.record(getToolDefinition().name(), input, output);
        return output;
    }

    private String invoke(String input, ToolContext context) {
        Object identity = context == null ? null : context.getContext().get(CurrentUserContext.TOOL_CONTEXT_KEY);
        if (identity instanceof CurrentUserContext.Identity trusted) {
            try (var scope = users.withIdentity(trusted)) {
                try {
                    users.requireOperationalUser();
                } catch (ctu.project.DuriCare.auth.ForbiddenException |
                         org.springframework.security.core.AuthenticationException denied) {
                    return CurrentUserContext.TOOL_REFUSAL;
                }
                return delegate.call(input, context);
            }
        }
        // No trusted context: scoped tools fail closed and return their safe refusal.
        try {
            users.requireOperationalUser();
        } catch (ctu.project.DuriCare.auth.ForbiddenException |
                 org.springframework.security.core.AuthenticationException denied) {
            return CurrentUserContext.TOOL_REFUSAL;
        }
        return delegate.call(input, context);
    }
}
