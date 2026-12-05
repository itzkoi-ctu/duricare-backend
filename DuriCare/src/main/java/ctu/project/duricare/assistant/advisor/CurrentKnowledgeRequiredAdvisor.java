package ctu.project.duricare.assistant.advisor;

import java.util.List;
import java.util.Set;

import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.deepseek.DeepSeekChatOptions;
import org.springframework.ai.deepseek.api.DeepSeekApi.ChatCompletionRequest.Thinking;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;

import ctu.project.duricare.knowledge.retrieval.dto.CitationEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;

/** Enforce lookup only inside the existing request-local, bounded ask recovery. */
public final class CurrentKnowledgeRequiredAdvisor implements CallAdvisor {
    private static final Set<String> ALLOWED = Set.of("searchKnowledge", "getZoneProfile");

    @Override
    public String getName() {
        return "DuriCareCurrentKnowledgeRequired";
    }
    @Override
    public int getOrder() {
        return Integer.MAX_VALUE - 85;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        if (!"ask".equals(request.context().get("duricare.path"))
                || !(request.prompt().getOptions() instanceof ToolCallingChatOptions options)
                || options.getToolContext() == null
                || !(options.getToolContext().get(CitationEvidence.CONTEXT_KEY) instanceof CitationEvidence evidence)
                || !evidence.currentRetrievalRequired()) {
            return chain.nextCall(request);
        }

        var callbacks = options.getToolCallbacks() == null
                ? List.<ToolCallback>of()
                : options.getToolCallbacks().stream().filter(t -> ALLOWED.contains(t.getToolDefinition().name()))
                        .toList();
        if (callbacks.stream().noneMatch(t -> "searchKnowledge".equals(t.getToolDefinition().name()))) {
            throw new GovernedEvidence.Rejected();
        }

        ChatOptions required;
        if (options instanceof DeepSeekChatOptions deepseek) {
            // DeepSeek required choice is supported only with thinking disabled.
            // Do not silently override a misconfigured thinking mode or expose raw tools.
            if (!Thinking.DISABLED.equals(deepseek.getThinking())
                    || (deepseek.getTools() != null && !deepseek.getTools().isEmpty())) {
                throw new GovernedEvidence.Rejected();
            }
            required = deepseek.mutate().toolCallbacks(callbacks).toolChoice("required").build();
        } else if (options instanceof GoogleGenAiChatOptions gemini) {
            var names = callbacks.stream().map(t -> t.getToolDefinition().name()).toList();
            required = gemini.mutate().toolCallbacks(callbacks)
                    .toolChoice(
                            new GoogleGenAiChatOptions.ToolChoice(GoogleGenAiChatOptions.ToolChoice.Mode.ANY, names))
                    .build();
        } else {
            throw new GovernedEvidence.Rejected();
        }

        // Copy this dispatch only. The tool loop retains its original callback registry;
        // after searchKnowledge records evidence the next dispatch is ordinary again.
        var narrowed = request.mutate().prompt(new Prompt(request.prompt().getInstructions(), required)).build();
        var response = chain.nextCall(narrowed);
        if (response.chatResponse() == null || response.chatResponse().getResult() == null
                || response.chatResponse().getResult().getOutput() == null) {
            throw new GovernedEvidence.Rejected();
        }
        var calls = response.chatResponse().getResult().getOutput().getToolCalls();
        if (calls == null || calls.isEmpty() || calls.stream().anyMatch(t -> !ALLOWED.contains(t.name()))) {
            throw new GovernedEvidence.Rejected();
        }
        return response;
    }
}
