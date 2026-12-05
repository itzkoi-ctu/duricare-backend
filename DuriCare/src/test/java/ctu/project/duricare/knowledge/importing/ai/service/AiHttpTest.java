package ctu.project.duricare.knowledge.importing.ai.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import org.hamcrest.Matchers;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.context.junit.jupiter.web.SpringJUnitWebConfig;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import ctu.project.duricare.knowledge.importing.ai.controller.AiAdvice;
import ctu.project.duricare.knowledge.importing.ai.controller.AiController;
import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;

import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitWebConfig(AiHttpTest.Config.class)
class AiHttpTest {
    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @EnableMethodSecurity
    @Import({AiController.class, AiAdvice.class})
    static class Config {
        @Bean
        IAiSuggestionService service() {
            return mock(IAiSuggestionService.class);
        }
        @Bean
        SecurityFilterChain chain(HttpSecurity http) throws Exception {
            return http.authorizeHttpRequests(a -> a.anyRequest().authenticated())
                    .exceptionHandling(e -> e.authenticationEntryPoint((r, s, f) -> {
                        s.setStatus(401);
                        s.setContentType("application/json");
                        s.getWriter().write("{\"error\":\"unauthorized\"}");
                    })).build();
        }
    }
    @Autowired
    WebApplicationContext context;
    @Autowired
    IAiSuggestionService service;
    MockMvc mvc;
    final String path = "/api/knowledge/imports/" + UUID.randomUUID() + "/ai-suggestions";
    @BeforeEach
    void setup() {
        reset(service);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }
    @Test
    void anonymousOwnerDeniedAndAdminExpertAllowed() throws Exception {
        when(service.capabilities(any())).thenReturn(Map.of("contractVersion", "KIA-1"));
        mvc.perform(get(path + "/capabilities")).andExpect(status().isUnauthorized());
        mvc.perform(get(path + "/capabilities").with(user("owner").roles("OWNER"))).andExpect(status().isForbidden());
        for (String role : List.of("ADMIN", "EXPERT")) {
            mvc.perform(get(path + "/capabilities").with(user("test").roles(role))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.contractVersion").value("KIA-1"));
        }
        verify(service, times(2)).capabilities(any());
    }
    @Test
    void actorPrivateNotFoundAndDisabledHaveSafeLaneEnvelope() throws Exception {
        when(service.capabilities(any())).thenThrow(new AiFailure(404, "import_not_found"));
        mvc.perform(get(path + "/capabilities").with(user("admin").roles("ADMIN"))).andExpect(status().isNotFound())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.error").value("knowledge_import_ai_error"))
                .andExpect(jsonPath("$.code").value("import_not_found"));
        doThrow(new AiFailure(503, "ai_disabled")).when(service).capabilities(any());
        mvc.perform(get(path + "/capabilities").with(user("expert").roles("EXPERT")))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("ai_disabled"));
    }
    @Test
    void csrfRequiredAndUnreviewedAutomaticPostNotPerformed() throws Exception {
        mvc.perform(post(path).with(user("admin").roles("ADMIN")).contentType("application/json").content("{}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }
    @Test
    void createReadsBoundedStrictBodyOnlyInsideAuthorizedServiceCallback() throws Exception {
        when(service.create(any(), any())).thenAnswer(inv -> {
            ((Supplier<?>) inv.getArgument(1)).get();
            throw new AssertionError("invalid body must not pass");
        });
        mvc.perform(post(path).with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json")
                .content("x".repeat(16385))).andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.code").value("request_too_large"));
        mvc.perform(post(path).with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json")
                .content("{\"x\":\"\\u0000\"}")).andExpect(status().isBadRequest());
    }
    @Test
    void noInternalSourceProviderOrSqlErrorLeaked() throws Exception {
        when(service.capabilities(any())).thenThrow(new IllegalStateException("DO_NOT_ECHO_DOCUMENT_OR_SQL"));
        mvc.perform(get(path + "/capabilities").with(user("admin").roles("ADMIN")))
                .andExpect(status().isInternalServerError()).andExpect(jsonPath("$.code").value("internal_error"))
                .andExpect(content().string(Matchers.not(Matchers.containsString("DO_NOT_ECHO"))));
    }
    @Test
    void internalRejectionCategoriesNeverChangePublicErrorBody() throws Exception {
        for (var diagnostic : AiFailure.Diagnostic.values()) {
            doThrow(new AiFailure(400, "invalid_output", diagnostic)).when(service).capabilities(any());
            mvc.perform(get(path + "/capabilities").with(user("admin").roles("ADMIN")))
                    .andExpect(status().isBadRequest()).andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.error").value("knowledge_import_ai_error"))
                    .andExpect(jsonPath("$.code").value("invalid_output"))
                    .andExpect(jsonPath("$.message")
                            .value("Không thể thực hiện gợi ý AI. Vui lòng kiểm tra trạng thái yêu cầu."))
                    .andExpect(jsonPath("$.fieldErrors").isEmpty()).andExpect(jsonPath("$.*", Matchers.hasSize(4)))
                    .andExpect(content().string(Matchers.not(Matchers.containsString(diagnostic.name()))));
        }
    }
    @Test
    void acceptedAndReplayStatusReflectSameOperation() throws Exception {
        when(service.create(any(), any())).thenReturn(new AiSuggestionService.Created(false, Map.of("state", "QUEUED")),
                new AiSuggestionService.Created(true, Map.of("state", "QUEUED")));
        for (int status : new int[]{202, 200}) {
            mvc.perform(post(path).with(user("admin").roles("ADMIN")).with(csrf()).contentType("application/json")
                    .content("{}")).andExpect(status().is(status)).andExpect(jsonPath("$.state").value("QUEUED"));
        }
    }
}
