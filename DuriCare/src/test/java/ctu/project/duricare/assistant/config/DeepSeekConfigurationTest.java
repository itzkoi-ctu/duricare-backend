package ctu.project.duricare.assistant.config;

import java.util.List;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentMatchers;
import org.mockito.Mockito;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.deepseek.api.DeepSeekApi;
import org.springframework.ai.deepseek.api.DeepSeekApi.ChatCompletionRequest.ReasoningEffort;
import org.springframework.ai.deepseek.api.DeepSeekApi.ChatCompletionRequest.Thinking;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.ai.model.deepseek.autoconfigure.DeepSeekChatProperties;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.assistant.service.ChatScopeTestSupport;
import ctu.project.duricare.assistant.service.DeepSeekChatErrorHandler.ChatQuotaExceeded;
import ctu.project.duricare.assistant.tool.AlertTool;
import ctu.project.duricare.assistant.tool.CareHistoryTool;
import ctu.project.duricare.assistant.tool.KnowledgeSearchTool;
import ctu.project.duricare.assistant.tool.MoistureTrendTool;
import ctu.project.duricare.assistant.tool.SensorDataTool;
import ctu.project.duricare.assistant.tool.SoilProfileTool;
import ctu.project.duricare.assistant.tool.WeatherTool;
import ctu.project.duricare.assistant.tool.ZoneProfileTool;
import ctu.project.duricare.identity.AuthTestSupport;
import ctu.project.duricare.identity.security.CurrentUserContext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class DeepSeekConfigurationTest {
    private DeepSeekChatProperties properties() throws Exception {
        var environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml"))
                .forEach(source -> environment.getPropertySources().addLast(source));
        assertThat(environment.getProperty("agent.force-gemini-429")).isEqualTo("false");
        assertThat(environment.getProperty("agent.chat.primary-provider")).isEqualTo("deepseek");
        return Binder.get(environment).bind(DeepSeekChatProperties.CONFIG_PREFIX, DeepSeekChatProperties.class).get();
    }

    public static class ReadTool {
        int calls;

        @Tool(description = "Read a sensor")
        public String readSensor() {
            calls++;
            return "soil=42";
        }
    }

    @Test
    void yamlDisablesThinkingOnWireIncludingToolContinuation() throws Exception {
        var properties = properties();
        assertThat(properties.toOptions().getThinking()).isEqualTo(Thinking.DISABLED);
        assertThat(properties.toOptions().getReasoningEffort()).isNull();
        var rest = RestClient.builder();
        var server = MockRestServiceServer.bindTo(rest).build();
        server.expect(requestTo("https://api.deepseek.com/chat/completions"))
                .andExpect(jsonPath("$.model").value("deepseek-flash"))
                .andExpect(jsonPath("$.thinking.type").value("disabled"))
                .andExpect(jsonPath("$.reasoning_effort").doesNotExist())
                .andExpect(jsonPath("$.tools[0].function.name").value("readSensor")).andRespond(withSuccess("""
                        {"id":"1","model":"deepseek-flash","choices":[{"index":0,"finish_reason":"tool_calls",
                        "message":{"role":"assistant","content":"","tool_calls":[{"id":"call1","type":"function",
                        "function":{"name":"readSensor","arguments":"{}"}}]}}]}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.deepseek.com/chat/completions"))
                .andExpect(jsonPath("$.thinking.type").value("disabled"))
                .andExpect(jsonPath("$.reasoning_effort").doesNotExist())
                .andExpect(content().string(Matchers.containsString("soil=42"))).andRespond(withSuccess("""
                        {"id":"2","model":"deepseek-flash","choices":[{"index":0,"finish_reason":"stop",
                        "message":{"role":"assistant","content":"Soil is 42"}}]}
                        """, MediaType.APPLICATION_JSON));
        var model = AgentConfig.deepSeekModel(properties,
                DeepSeekApi.builder().apiKey("test-key").restClientBuilder(rest).build());
        var tool = new ReadTool();
        assertThat(ChatClient.builder(model).defaultTools(tool).build().prompt().user("read").call().content())
                .isEqualTo("Soil is 42");
        assertThat(tool.calls).isEqualTo(1);
        server.verify();
    }

    @Test
    void bothClientsAreAvailableWithGeminiSelected() {
        new ApplicationContextRunner().withUserConfiguration(AgentConfig.class, DuriCareToolRegistry.class)
                .withBean(CurrentUserContext.class, AuthTestSupport::adminContext)
                .withBean(GoogleGenAiChatModel.class, () -> mock(GoogleGenAiChatModel.class))
                .withBean(SensorDataTool.class, () -> mock(SensorDataTool.class))
                .withBean(WeatherTool.class, () -> mock(WeatherTool.class))
                .withBean(KnowledgeSearchTool.class, () -> mock(KnowledgeSearchTool.class))
                .withBean(CareHistoryTool.class, () -> mock(CareHistoryTool.class))
                .withBean(AlertTool.class, () -> mock(AlertTool.class))
                .withBean(MoistureTrendTool.class, () -> mock(MoistureTrendTool.class))
                .withBean(SoilProfileTool.class, () -> mock(SoilProfileTool.class))
                .withBean(ZoneProfileTool.class, () -> mock(ZoneProfileTool.class))
                .withPropertyValues("spring.ai.model.chat=google-genai", "spring.ai.deepseek.api-key=test-key",
                        "spring.ai.deepseek.chat.options.model=deepseek-flash",
                        "spring.ai.deepseek.chat.options.thinking.type=disabled")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBeansOfType(ChatClient.class)).containsOnlyKeys("chatClient",
                            "deepSeekChatClient");
                });
    }

    @Test
    void deepseekTransportFailureIsNotRetried() throws Exception {
        var rest = RestClient.builder();
        var server = MockRestServiceServer.bindTo(rest).build();
        server.expect(requestTo("https://api.deepseek.com/chat/completions")).andRespond(withServerError());
        var model = AgentConfig.deepSeekModel(properties(),
                DeepSeekApi.builder().apiKey("test-key").restClientBuilder(rest).build());
        assertThatThrownBy(() -> model.call("hello")).isInstanceOf(RuntimeException.class);
        server.verify();
    }

    @Test
    void unsafeOptionsFailClosed() throws Exception {
        var properties = properties();
        var api = DeepSeekApi.builder().apiKey("test-key").build();
        properties.setThinking(Thinking.ENABLED);
        assertThatIllegalStateException().isThrownBy(() -> AgentConfig.deepSeekModel(properties, api));
        properties.setThinking(Thinking.DISABLED);
        properties.setReasoningEffort(ReasoningEffort.HIGH);
        assertThatIllegalStateException().isThrownBy(() -> AgentConfig.deepSeekModel(properties, api));
    }

    @Test
    void actualChatHttp429UsesTypedQuotaSignalAndFallsBackOnce() throws Exception {
        var rest = RestClient.builder();
        var server = MockRestServiceServer.bindTo(rest).build();
        server.expect(requestTo("https://api.deepseek.com/chat/completions"))
                .andExpect(jsonPath("$.thinking.type").value("disabled"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS).body("TEST quota"));
        var model = AgentConfig.deepSeekModel(properties(), AgentConfig.deepSeekApi("TEST-only-key", rest));
        var gemini = mock(ChatModel.class);
        Mockito.when(gemini.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        Mockito.when(gemini.call(ArgumentMatchers.any(Prompt.class)))
                .thenReturn(new ChatResponse(List.of(new Generation(new AssistantMessage("TEST fallback reply")))));
        var client = ChatClient.builder(model).build();
        var chat = ChatScopeTestSupport.allow(new AgentChatService(ChatClient.builder(gemini).build(), client,
                "TEST-gemini", "TEST-deepseek", AuthTestSupport.adminContext()));
        assertThat(chat.ask("TEST").modelUsed()).isEqualTo("gemini/TEST-gemini");
        Mockito.verify(gemini).call(ArgumentMatchers.any(Prompt.class));
        server.verify();
    }

    @ParameterizedTest
    @ValueSource(ints = {401, 403, 500, 503})
    void actualNon429HttpResponseNeverFallsBackEvenWhenBodyMentions429(int status) throws Exception {
        var rest = RestClient.builder();
        var server = MockRestServiceServer.bindTo(rest).build();
        server.expect(requestTo("https://api.deepseek.com/chat/completions")).andRespond(
                withStatus(HttpStatusCode.valueOf(status)).body("TEST body mentions429 but status is authoritative"));
        var model = AgentConfig.deepSeekModel(properties(), AgentConfig.deepSeekApi("TEST-only-key", rest));
        var gemini = mock(ChatModel.class);
        Mockito.when(gemini.getOptions()).thenReturn(GoogleGenAiChatOptions.builder().build());
        var chat = ChatScopeTestSupport.allow(new AgentChatService(ChatClient.builder(gemini).build(),
                ChatClient.builder(model).build(), "TEST-gemini", "TEST-deepseek", AuthTestSupport.adminContext()));
        assertThatThrownBy(() -> chat.ask("TEST")).isNotInstanceOf(ChatQuotaExceeded.class);
        Mockito.verify(gemini, Mockito.never()).call(ArgumentMatchers.any(Prompt.class));
        server.verify();
    }
}
