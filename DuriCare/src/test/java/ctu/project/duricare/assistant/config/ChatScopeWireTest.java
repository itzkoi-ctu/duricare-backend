package ctu.project.duricare.assistant.config;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.micrometer.observation.ObservationRegistry;
import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.ToolCallingAdvisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.deepseek.api.DeepSeekApi.ChatCompletionRequest.Thinking;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.model.deepseek.autoconfigure.DeepSeekChatProperties;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.assistant.advisor.ChatRoundBudgetAdvisor;
import ctu.project.duricare.assistant.advisor.CurrentKnowledgeRequiredAdvisor;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.assistant.service.ChatQuestionScope;
import ctu.project.duricare.identity.AuthTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.not;
import static org.mockito.Mockito.calls;
import static org.mockito.Mockito.description;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Actual DeepSeek SDK serialization intercepted in memory; never a provider call. */
class ChatScopeWireTest {
    static final String URL = "https://api.deepseek.com/chat/completions";
    public static class Fixture {
        int calls;
        @Tool(description = "TEST garden data")
        public String readTest() {
            calls++;
            return "TEST value";
        }
    }
    String response(String text, boolean tool) {
        var message = new LinkedHashMap<String, Object>();
        message.put("role", "assistant");
        message.put("content", text);
        if (tool) {
            message.put("tool_calls", List.of(Map.of("id", "TEST-call", "type", "function", "function",
                    Map.of("name", "readTest", "arguments", "{}"))));
        }
        return JsonMapper.builder().build().writeValueAsString(Map.of("id", "TEST-wire", "model", "deepseek-flash",
                "choices",
                List.of(Map.of("index", 0, "finish_reason", tool ? "tool_calls" : "stop", "message", message))));
    }
    AgentChatService service(RestClient.Builder rest, Fixture tools) {
        var properties = new DeepSeekChatProperties();
        properties.setModel("deepseek-flash");
        properties.setThinking(Thinking.DISABLED);
        var model = AgentConfig.deepSeekModel(properties, AgentConfig.deepSeekApi("TEST-only-unused-key", rest));
        var client = ChatClient.builder(model, ObservationRegistry.NOOP, null, null, ToolCallingAdvisor.builder())
                .defaultTools(tools).defaultSystem(AgentSystemPrompt.TEXT)
                .defaultAdvisors(new CurrentKnowledgeRequiredAdvisor(), new ChatRoundBudgetAdvisor()).build();
        var gemini = mock(ChatModel.class);
        when(gemini.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        return new AgentChatService(ChatClient.builder(gemini).build(), client, "TEST-gemini", "TEST-deepseek",
                AuthTestSupport.adminContext());
    }
    @Test
    void classificationHasNoToolDeclarationsAndGenerationRestoresRegistry() {
        var rest = RestClient.builder();
        var server = MockRestServiceServer.bindTo(rest).build();
        var fixture = new Fixture();
        server.expect(requestTo(URL)).andExpect(jsonPath("$.tool_choice").value("none"))
                .andExpect(jsonPath("$.thinking.type").value("disabled")).andExpect(jsonPath("$.tools").isEmpty())
                .andExpect(jsonPath("$.max_tokens").value(64))
                .andExpect(content().string(Matchers.containsString("DURICARE_SCOPE_CLASSIFICATION_V1")))
                .andExpect(content().string(Matchers.not(Matchers.containsString("TEST private inventory"))))
                .andRespond(withSuccess(response("IN_SCOPE", false), MediaType.APPLICATION_JSON));
        server.expect(requestTo(URL)).andExpect(jsonPath("$.tool_choice").doesNotExist())
                .andExpect(jsonPath("$.tools[0].function.name").value("readTest"))
                .andExpect(content().string(Matchers.containsString("CHAT PRODUCT SCOPE")))
                .andExpect(content().string(Matchers.not(Matchers.containsString("DURICARE_SCOPE_CLASSIFICATION_V1"))))
                .andRespond(withSuccess(response("TEST garden answer", false), MediaType.APPLICATION_JSON));
        var result = service(rest, fixture).ask("TEST garden question", List.of(), "TEST private inventory", null);
        assertThat(result.value()).isEqualTo("TEST garden answer");
        assertThat(fixture.calls).isZero();
        server.verify();
    }
    @Test
    void outOfScopeDoesNotMakeAnswerRequest() {
        var rest = RestClient.builder();
        var server = MockRestServiceServer.bindTo(rest).build();
        server.expect(requestTo(URL)).andExpect(jsonPath("$.tool_choice").value("none"))
                .andRespond(withSuccess(response("OUT_OF_SCOPE_VI", false), MediaType.APPLICATION_JSON));
        assertThat(service(rest, new Fixture()).ask("Sơn Tùng M-TP là ai?").value())
                .isEqualTo(ChatQuestionScope.OUT_OF_SCOPE_VI.reply());
        server.verify();
    }
    @Test
    void providerToolCallDespiteNoneIsRefusedBeforeCallback() {
        var rest = RestClient.builder();
        var server = MockRestServiceServer.bindTo(rest).build();
        var fixture = new Fixture();
        server.expect(requestTo(URL)).andRespond(withSuccess(response("", true), MediaType.APPLICATION_JSON));
        assertThat(service(rest, fixture).ask("TEST bypass").value()).isEqualTo(ChatQuestionScope.UNAVAILABLE);
        assertThat(fixture.calls).isZero();
        server.verify();
    }
    @Test
    void malformedClassificationCannotLeakProviderTextOrStartRetry() {
        var rest = RestClient.builder();
        var server = MockRestServiceServer.bindTo(rest).build();
        server.expect(requestTo(URL)).andRespond(
                withSuccess(response("TEST biography must not be displayed", false), MediaType.APPLICATION_JSON));
        assertThat(service(rest, new Fixture()).ask("TEST off-topic").value()).isEqualTo(ChatQuestionScope.UNAVAILABLE);
        server.verify();
    }
    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 408, 500, 503})
    void httpFailureDoesNotRetryOrSwitchProvider(int status) {
        var rest = RestClient.builder();
        var server = MockRestServiceServer.bindTo(rest).build();
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatusCode.valueOf(status)));
        assertThatThrownBy(() -> service(rest, new Fixture()).ask("TEST scope")).isInstanceOf(RuntimeException.class);
        server.verify();
    }
}
