package ctu.project.DuriCare.agent.conversation;

import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.auth.Role;
import ctu.project.DuriCare.agent.controller.AgentTestController;
import ctu.project.DuriCare.agent.service.AgentChatService;
import ctu.project.DuriCare.device.repository.ZoneRepository;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;

import java.util.*;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringJUnitConfig(ConversationApiTest.Config.class)
@WebAppConfiguration
@TestPropertySource(properties = {"jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "cors.allowed-origins=http://localhost:5173", "auth.csrf-cookie-secure=false"})
class ConversationApiTest {
    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, JwtService.class, CurrentUserContext.class, AuthorizationExceptionHandler.class,
            AgentTestController.class, AgentConversationService.class})
    static class Config {
        @Bean
        ZoneRepository zones() {
            return mock(ZoneRepository.class);
        }

        @Bean
        UserRepository users() {
            return mock(UserRepository.class);
        }

        @Bean
        AgentConversationRepository conversations() {
            return mock(AgentConversationRepository.class);
        }

        @Bean
        AgentMessageRepository messages() {
            return mock(AgentMessageRepository.class);
        }

        @Bean
        AgentChatService chat() {
            return mock(AgentChatService.class);
        }

        @Bean
        AgentMemory memory() {
            return new AgentMemory(6, 12000);
        }

        @Bean
        AgentRateLimiter limiter() {
            return new AgentRateLimiter(10);
        }

        @Bean
        ctu.project.DuriCare.config.ApiHistoryLimits historyLimits() {
            return new ctu.project.DuriCare.config.ApiHistoryLimits(30, 20000, 100, 500);
        }

        @Bean
        ObjectMapper json() {
            return new ObjectMapper();
        }
    }

    @Autowired
    WebApplicationContext context;
    @Autowired
    JwtService jwt;
    @Autowired
    UserRepository users;
    @Autowired
    ZoneRepository zones;
    @Autowired
    AgentConversationRepository conversations;
    @Autowired
    AgentChatService chat;
    MockMvc mvc;
    String owner;

    @BeforeEach
    void setup() {
        reset(users, zones, conversations, chat);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        var farm = new ctu.project.DuriCare.device.entity.Farm();
        farm.setId(1L);
        var user = new User();
        user.setId(1L);
        user.setEmail("TEST-owner@example.invalid");
        user.setRole(Role.OWNER);
        user.setFarm(farm);
        owner = "Bearer " + jwt.generateAccessToken(user);
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(zones.findFarmIdByCode("otherFarm")).thenReturn(Optional.of(2L));
    }

    @Test
    void allConversationEndpointsAreAuthenticated() throws Exception {
        UUID id = UUID.randomUUID();
        mvc.perform(get("/api/agent/conversations")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/agent/conversations/" + id + "/messages")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/agent/conversations/" + id)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/agent/ask").contentType("application/json").content("{\"question\":\"q\"}")).andExpect(status().isUnauthorized());
    }

    @Test
    void otherUsersConversationReadDeleteAndContinueReturn404() throws Exception {
        UUID id = UUID.randomUUID();
        mvc.perform(get("/api/agent/conversations/" + id + "/messages").header("Authorization", owner)).andExpect(status().isNotFound());
        mvc.perform(delete("/api/agent/conversations/" + id).header("Authorization", owner)).andExpect(status().isNotFound());
        mvc.perform(post("/api/agent/ask").header("Authorization", owner).contentType("application/json")
                .content("{\"question\":\"q\",\"conversationId\":\"" + id + "\"}")).andExpect(status().isNotFound());
        verifyNoInteractions(chat);
    }

    @Test
    void ownerOtherFarmHintReturns403AndQuestionValidationReturns400() throws Exception {
        mvc.perform(post("/api/agent/ask").header("Authorization", owner).contentType("application/json")
                .content("{\"question\":\"q\",\"zoneCode\":\"otherFarm\"}")).andExpect(status().isForbidden()).andExpect(jsonPath("$.error").value("forbidden"));
        mvc.perform(post("/api/agent/ask").header("Authorization", owner).contentType("application/json")
                .content("{\"question\":\" \"}")).andExpect(status().isBadRequest());
        verifyNoInteractions(chat);
    }
}
