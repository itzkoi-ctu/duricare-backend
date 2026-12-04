package ctu.project.DuriCare.agent.config;

import ctu.project.DuriCare.agent.service.ChatQuestionScope;
import org.springframework.ai.chat.client.*;
import org.springframework.ai.chat.client.advisor.api.*;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.deepseek.DeepSeekChatOptions;
import org.springframework.ai.deepseek.api.DeepSeekApi.ChatCompletionRequest.Thinking;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import java.util.List;

/** Remove default tools at the model boundary; reject tool calls before the outer tool loop. */
public final class ChatScopeIsolationAdvisor implements CallAdvisor {
    @Override public String getName() { return "DuriCareChatScopeIsolation"; }
    @Override public int getOrder() { return Integer.MAX_VALUE - 95; }

    @Override public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        if (!"ask".equals(request.context().get("duricare.path"))
                || !(request.prompt().getOptions() instanceof ToolCallingChatOptions options)
                || options.getToolContext() == null
                || options.getToolContext().get(ChatQuestionScope.CONTEXT_KEY) != ChatQuestionScope.Classification.INSTANCE)
            return chain.nextCall(request);
        ChatOptions isolated;
        if (options instanceof DeepSeekChatOptions d) {
            if (!Thinking.DISABLED.equals(d.getThinking()) || d.getReasoningEffort() != null)
                throw new ChatQuestionScope.InvalidResponse();
            isolated = d.mutate().toolCallbacks(List.of()).tools(List.of())
                    .toolChoice("none").maxTokens(64).build();
        } else if (options instanceof GoogleGenAiChatOptions g) {
            isolated = g.mutate().toolCallbacks(List.of())
                    .toolChoice(new GoogleGenAiChatOptions.ToolChoice(GoogleGenAiChatOptions.ToolChoice.Mode.NONE, List.of()))
                    .googleSearchRetrieval(false)
                    .candidateCount(1).maxOutputTokens(64).build();
        } else {
            throw new ChatQuestionScope.InvalidResponse();
        }
        var response = chain.nextCall(request.mutate().prompt(new Prompt(request.prompt().getInstructions(), isolated)).build());
        // Even a provider ignoring tool_choice=none cannot invoke a registered callback.
        ChatQuestionScope.parse(response.chatResponse());
        return response;
    }
}
