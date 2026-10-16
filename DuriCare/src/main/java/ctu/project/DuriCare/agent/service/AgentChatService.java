package ctu.project.DuriCare.agent.service;

import ctu.project.DuriCare.agent.dto.AgenticAssessment;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ResponseEntity;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.function.Function;

import ctu.project.DuriCare.agent.knowledge.CitationEvidence;
import ctu.project.DuriCare.agent.knowledge.KnowledgeHit;

@Service
@Slf4j
public class AgentChatService {
    private final ChatClient gemini;
    private final ChatClient deepseek;
    private final String geminiModel;
    private final String deepseekModel;
    private final ctu.project.DuriCare.auth.CurrentUserContext currentUser;

    public AgentChatService(@Qualifier("chatClient") ChatClient gemini,
                            @Qualifier("deepSeekChatClient") ChatClient deepseek,
                            @Value("${spring.ai.google.genai.chat.model}") String geminiModel,
                            @Value("${spring.ai.deepseek.chat.options.model}") String deepseekModel,
                            ctu.project.DuriCare.auth.CurrentUserContext currentUser) {
        this.gemini = gemini;
        this.deepseek = deepseek;
        this.geminiModel = geminiModel;
        this.deepseekModel = deepseekModel;
        this.currentUser = currentUser;
    }

    public record Result<T>(T value, String modelUsed) {
    }

    public Result<String> ask(String question) {
        return ask(question, java.util.List.of(), null, null);
    }

    public Result<String> ask(String question, java.util.List<org.springframework.ai.chat.messages.Message> history,
                              String context, ctu.project.DuriCare.agent.conversation.ToolInvocationRecorder recorder) {
        var identity = currentUser.getCurrentUser();
        var evidence = new CitationEvidence();
        var toolContext = new java.util.HashMap<String, Object>();
        toolContext.put(ctu.project.DuriCare.auth.CurrentUserContext.TOOL_CONTEXT_KEY, identity);
        toolContext.put(CitationEvidence.CONTEXT_KEY, evidence);
        if (recorder != null)
            toolContext.put(ctu.project.DuriCare.agent.conversation.ToolInvocationRecorder.CONTEXT_KEY, recorder);
        // Build one immutable history snapshot outside execute, replayed identically on Gemini 429.
        var instructions = new java.util.ArrayList<org.springframework.ai.chat.messages.Message>();
        instructions.addAll(history);
        instructions.add(new org.springframework.ai.chat.messages.UserMessage(question));
        var snapshot = java.util.List.copyOf(instructions);
        var result = execute(client -> {
            log.info("Agent call path=ask chatClientIdentity={}", System.identityHashCode(client));
            var request = client.prompt().advisors(a -> a.param("duricare.path", "ask"))
                    .toolContext(toolContext).messages(snapshot);
            if (context != null) request.system(system -> system.text(
                            ctu.project.DuriCare.agent.config.AgentSystemPrompt.TEXT + "\n{conversationContext}")
                    .param("conversationContext", context));
            ChatResponse response = request.call().chatResponse();
            return new ResponseEntity<>(response, response.getResult().getOutput().getText());
        });
        evidence.check(result.value(), result.modelUsed());
        if (evidence.hasNoKnowledge()) {
            log.warn("Agent grounding guard path=ask modelUsed={} reason=no_knowledge_hits", result.modelUsed());
            return new Result<>(CitationEvidence.NO_KNOWLEDGE, result.modelUsed());
        }
        return result;
    }

    public Result<AgenticAssessment> assess(String prompt) {
        return assess(prompt, null);
    }

    public Result<AgenticAssessment> assess(String prompt, java.util.List<KnowledgeHit> preloaded) {
        var identity = currentUser.getCurrentUser();
        var evidence = new CitationEvidence();
        if (preloaded != null) evidence.record(preloaded);
        var result = execute(client -> {
            log.info("Agent call path=scheduler chatClientIdentity={}", System.identityHashCode(client));
            return client.prompt().advisors(a -> a.param("duricare.path", "scheduler"))
                    .toolContext(java.util.Map.of(ctu.project.DuriCare.auth.CurrentUserContext.TOOL_CONTEXT_KEY, identity,
                            CitationEvidence.CONTEXT_KEY, evidence))
                    .user(prompt).call().responseEntity(AgenticAssessment.class);
        });
        if (result.value() != null) evidence.check(result.value().explanation(), result.modelUsed());
        if (evidence.hasNoKnowledge()) {
            log.warn("Agent grounding guard path=scheduler modelUsed={} reason=no_knowledge_hits", result.modelUsed());
            return new Result<>(new AgenticAssessment(false, null, CitationEvidence.NO_KNOWLEDGE), result.modelUsed());
        }
        return result;
    }

    private <T> Result<T> execute(Function<ChatClient, ResponseEntity<ChatResponse, T>> request) {
        try {
            return answered(request.apply(gemini), "gemini", geminiModel);
        } catch (GeminiQuotaGuard.ChatQuotaExceeded quota) {
            log.warn("Agent Gemini chat HTTP 429; retrying same request once via DeepSeek");
        }
        // Outside the catch: a failed fallback is propagated, never retried here.
        return answered(request.apply(deepseek), "deepseek", deepseekModel);
    }

    private <T> Result<T> answered(ResponseEntity<ChatResponse, T> response, String provider, String configuredModel) {
        String model = response.response().getMetadata().getModel();
        String modelUsed = provider + "/" + (model == null || model.isBlank() ? configuredModel : model);
        log.info("Agent response completed modelUsed={}", modelUsed);
        return new Result<>(response.entity(), modelUsed);
    }
}
