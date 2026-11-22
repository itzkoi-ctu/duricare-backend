package ctu.project.DuriCare.agent.config;

import ctu.project.DuriCare.agent.service.ChatRoundBudget;
import org.springframework.ai.chat.client.*;
import org.springframework.ai.chat.client.advisor.api.*;
import org.springframework.ai.model.tool.ToolCallingChatOptions;

/** Inside the tool loop; scheduler and existing stricter governed limits retain their behavior. */
public final class ChatRoundBudgetAdvisor implements CallAdvisor {
    @Override public String getName() { return "DuriCareChatRoundBudget"; }
    @Override public int getOrder() { return Integer.MAX_VALUE - 80; }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        if ("ask".equals(request.context().get("duricare.path"))) {
            Object trusted = request.prompt().getOptions() instanceof ToolCallingChatOptions options && options.getToolContext() != null
                    ? options.getToolContext().get(ChatRoundBudget.CONTEXT_KEY) : null;
            if (!(trusted instanceof ChatRoundBudget budget))
                throw new IllegalStateException("CHAT_BUDGET_CONTEXT_MISSING");
            budget.beforeModel();
        }
        return chain.nextCall(request);
    }
}
