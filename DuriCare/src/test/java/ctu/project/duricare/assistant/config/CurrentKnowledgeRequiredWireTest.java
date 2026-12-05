package ctu.project.duricare.assistant.config;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.micrometer.observation.ObservationRegistry;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.deepseek.api.DeepSeekApi.ChatCompletionRequest.Thinking;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.model.deepseek.autoconfigure.DeepSeekChatProperties;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.assistant.advisor.ChatRoundBudgetAdvisor;
import ctu.project.duricare.assistant.advisor.CurrentKnowledgeRequiredAdvisor;
import ctu.project.duricare.assistant.advisor.CurrentKnowledgeRequiredAdvisorTest;
import ctu.project.duricare.assistant.conversation.service.ToolInvocationRecorder;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.assistant.service.ChatScopeTestSupport;
import ctu.project.duricare.identity.AuthTestSupport;
import ctu.project.duricare.knowledge.retrieval.dto.CitationEvidence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.from;
import static org.assertj.core.api.Assertions.not;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** SDK JSON serialization intercepted in-memory: no HTTP/provider connection. */
class CurrentKnowledgeRequiredWireTest {
    static final String URL = "https://api.deepseek.com/chat/completions";
    static final String BAD = "TEST_DRAFT_NOT_FORWARDED\nCăn cứ: TEST old source (tầng B)";
    static final String GOOD = "TEST current answer\nCăn cứ: TEST current source (tầng A)";
    String response(String content, String tool) {
        var message = new LinkedHashMap<String, Object>();
        message.put("role", "assistant");
        message.put("content", content);
        if (tool != null) {
            message.put("tool_calls", List.of(Map.of("id", "TEST-call", "type", "function", "function",
                    Map.of("name", tool, "arguments", "{}"))));
        }
        return JsonMapper.builder().build()
                .writeValueAsString(Map.of("id", "TEST-response", "model", "deepseek-flash", "choices", List.of(Map
                        .of("index", 0, "finish_reason", tool == null ? "stop" : "tool_calls", "message", message))));
    }
    AgentChatService service(RestClient.Builder rest, CurrentKnowledgeRequiredAdvisorTest.Fixture fixture) {
        var properties = new DeepSeekChatProperties();
        properties.setModel("deepseek-flash");
        properties.setThinking(Thinking.DISABLED);
        var model = AgentConfig.deepSeekModel(properties, AgentConfig.deepSeekApi("TEST-only-unused-key", rest));
        var users = AuthTestSupport.adminContext();
        var callbacks = Arrays.stream(ToolCallbacks.from(fixture)).map(t -> new AuthorizedToolCallback(t, users))
                .toArray(ToolCallback[]::new);
        var client = ChatClient.builder(model, ObservationRegistry.NOOP, null, null, ToolCallingAdvisor.builder())
                .defaultToolCallbacks(callbacks)
                .defaultAdvisors(new CurrentKnowledgeRequiredAdvisor(), new ChatRoundBudgetAdvisor()).build();
        var gemini = mock(ChatModel.class);
        when(gemini.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        return ChatScopeTestSupport.allow(new AgentChatService(ChatClient.builder(gemini).build(), client,
                "TEST-gemini", "TEST-deepseek", users, null, null, "deepseek"));
    }

    @Test
    void sdkSendsRequiredAndNarrowCallbacksThenRestoresAutoAfterActualToolExecution() {
        var rest = RestClient.builder();
        var server = MockRestServiceServer.bindTo(rest).build();
        var fixture = new CurrentKnowledgeRequiredAdvisorTest.Fixture();
        server.expect(requestTo(URL)).andExpect(jsonPath("$.thinking.type").value("disabled"))
                .andExpect(jsonPath("$.tool_choice").doesNotExist())
                .andRespond(withSuccess(response(BAD, null), MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL)).andExpect(jsonPath("$.thinking.type").value("disabled"))
                .andExpect(jsonPath("$.tool_choice").value("required"))
                .andExpect(jsonPath("$.tools[*].function.name")
                        .value(Matchers.containsInAnyOrder("searchKnowledge", "getZoneProfile")))
                .andExpect(content().string(Matchers.not(Matchers.containsString("TEST_DRAFT_NOT_FORWARDED"))))
                .andRespond(withSuccess(response("", "searchKnowledge"), MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL)).andExpect(jsonPath("$.thinking.type").value("disabled"))
                .andExpect(jsonPath("$.tool_choice").doesNotExist())
                .andExpect(jsonPath("$.tools[*].function.name")
                        .value(Matchers.containsInAnyOrder("searchKnowledge", "getZoneProfile", "readTest")))
                .andExpect(content().string(Matchers.containsString("TEST current source")))
                .andRespond(withSuccess(response(GOOD, null), MediaType.APPLICATION_JSON));
        var recorder = new ToolInvocationRecorder("TEST-wire-required");
        var result = service(rest, fixture).ask("TEST annual or per dose?", List.of(), "TEST authorized context",
                recorder);
        assertThat(result.value()).isEqualTo(GOOD);
        assertThat(fixture.searchCount()).isEqualTo(1);
        assertThat(recorder.snapshot()).extracting(ToolInvocationRecorder.Invocation::name)
                .containsExactly("searchKnowledge");
        server.verify();
    }

    @Test
    void providerReturningTextDespiteRequiredIsRefusedWithoutThirdHttpAttempt() {
        var rest = RestClient.builder();
        var server = MockRestServiceServer.bindTo(rest).build();
        server.expect(requestTo(URL)).andRespond(withSuccess(response(BAD, null), MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL)).andExpect(jsonPath("$.tool_choice").value("required")).andRespond(
                withSuccess(response("TEST unsupported answer without citation", null), MediaType.APPLICATION_JSON));
        var result = service(rest, new CurrentKnowledgeRequiredAdvisorTest.Fixture()).ask("TEST fertilizer");
        assertThat(result.value()).isEqualTo(CitationEvidence.UNVERIFIED_CITATION);
        server.verify();
    }

    @Test
    void recovery503DoesNotStartAnotherHttpAttemptOrModelFallback() {
        var rest = RestClient.builder();
        var server = MockRestServiceServer.bindTo(rest).build();
        server.expect(requestTo(URL)).andRespond(withSuccess(response(BAD, null), MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL)).andExpect(jsonPath("$.tool_choice").value("required"))
                .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));
        assertThatThrownBy(
                () -> service(rest, new CurrentKnowledgeRequiredAdvisorTest.Fixture()).ask("TEST fertilizer"))
                .isInstanceOf(RuntimeException.class);
        server.verify();
    }
}
