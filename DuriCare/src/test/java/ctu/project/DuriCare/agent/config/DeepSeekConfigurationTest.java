package ctu.project.DuriCare.agent.config;

import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.deepseek.api.DeepSeekApi;
import org.springframework.ai.deepseek.api.DeepSeekApi.ChatCompletionRequest.Thinking;
import org.springframework.ai.deepseek.api.DeepSeekApi.ChatCompletionRequest.ReasoningEffort;
import org.springframework.ai.model.deepseek.autoconfigure.DeepSeekChatProperties;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import ctu.project.DuriCare.agent.tool.*;

import static org.mockito.Mockito.mock;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class DeepSeekConfigurationTest {
    private DeepSeekChatProperties properties() throws Exception {
        var environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yml"))
                .forEach(source -> environment.getPropertySources().addLast(source));
        assertThat(environment.getProperty("agent.force-gemini-429")).isEqualTo("false");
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
                .andExpect(jsonPath("$.tools[0].function.name").value("readSensor"))
                .andRespond(withSuccess("""
                        {"id":"1","model":"deepseek-flash","choices":[{"index":0,"finish_reason":"tool_calls",
                        "message":{"role":"assistant","content":"","tool_calls":[{"id":"call1","type":"function",
                        "function":{"name":"readSensor","arguments":"{}"}}]}}]}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("https://api.deepseek.com/chat/completions"))
                .andExpect(jsonPath("$.thinking.type").value("disabled"))
                .andExpect(jsonPath("$.reasoning_effort").doesNotExist())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("soil=42")))
                .andRespond(withSuccess("""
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
                .withBean(ctu.project.DuriCare.auth.CurrentUserContext.class, ctu.project.DuriCare.auth.AuthTestSupport::adminContext)
                .withBean(GoogleGenAiChatModel.class, () -> mock(GoogleGenAiChatModel.class))
                .withBean(SensorDataTool.class, () -> mock(SensorDataTool.class))
                .withBean(WeatherTool.class, () -> mock(WeatherTool.class))
                .withBean(KnowledgeSearchTool.class, () -> mock(KnowledgeSearchTool.class))
                .withBean(CareHistoryTool.class, () -> mock(CareHistoryTool.class))
                .withBean(AlertTool.class, () -> mock(AlertTool.class))
                .withBean(MoistureTrendTool.class, () -> mock(MoistureTrendTool.class))
                .withBean(SoilProfileTool.class, () -> mock(SoilProfileTool.class))
                .withBean(ctu.project.DuriCare.agent.tool.ZoneProfileTool.class, () -> mock(ctu.project.DuriCare.agent.tool.ZoneProfileTool.class))
                .withPropertyValues("spring.ai.model.chat=google-genai", "spring.ai.deepseek.api-key=test-key",
                        "spring.ai.deepseek.chat.options.model=deepseek-flash",
                        "spring.ai.deepseek.chat.options.thinking.type=disabled")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBeansOfType(ChatClient.class)).containsOnlyKeys("chatClient", "deepSeekChatClient");
                });
    }

    @Test
    void deepseekTransportFailureIsNotRetried() throws Exception {
        var rest = RestClient.builder();
        var server = MockRestServiceServer.bindTo(rest).build();
        server.expect(requestTo("https://api.deepseek.com/chat/completions"))
                .andRespond(withServerError());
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
}
