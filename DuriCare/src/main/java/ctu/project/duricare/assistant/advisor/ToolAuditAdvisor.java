package ctu.project.duricare.assistant.advisor;

import java.util.List;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.model.tool.ToolCallingChatOptions;

/**
 * Inspects the actual prompt options immediately before each model invocation.
 */
@Slf4j
public class ToolAuditAdvisor implements CallAdvisor {
    @Override
    public String getName() {
        return "DuriCareToolAudit";
    }

    @Override
    public int getOrder() {
        return Integer.MAX_VALUE - 100;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        var options = request.prompt().getOptions();
        var names = options instanceof ToolCallingChatOptions tools && tools.getToolCallbacks() != null
                ? tools.getToolCallbacks().stream().map(t -> t.getToolDefinition().name()).sorted().toList()
                : List.of();
        log.info("Agent tool audit path={} registeredTools={}", request.context().get("duricare.path"), names);
        var response = chain.nextCall(request);
        if (response.chatResponse() != null && response.chatResponse().getResult() != null) {
            log.info("Agent tool audit path={} requestedTools={}", request.context().get("duricare.path"), response
                    .chatResponse().getResult().getOutput().getToolCalls().stream().map(t -> t.name()).toList());
        }
        return response;
    }
}
