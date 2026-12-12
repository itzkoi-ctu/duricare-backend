package ctu.project.duricare.config;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.assistant.controller.AgentTestController;
import ctu.project.duricare.assistant.conversation.entity.AgentConversation;
import ctu.project.duricare.assistant.conversation.entity.AgentMessage;
import ctu.project.duricare.assistant.conversation.repository.AgentConversationRepository;
import ctu.project.duricare.assistant.conversation.repository.AgentMessageRepository;
import ctu.project.duricare.assistant.conversation.service.AgentConversationService;
import ctu.project.duricare.assistant.conversation.service.AgentMemory;
import ctu.project.duricare.assistant.conversation.service.AgentRateLimiter;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.AuthorizationExceptionHandler;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.identity.security.SecurityConfig;
import ctu.project.duricare.platform.config.ApiHistoryLimits;
import ctu.project.duricare.platform.controller.HistoryParameterAdvice;
import ctu.project.duricare.telemetry.controller.SensorReadingController;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.repository.SensorRepository;
import ctu.project.duricare.telemetry.service.SensorReadingQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Real MVC, JWT filter, role checks and ownership service; repository/provider mocks only.
 */
@SpringJUnitConfig(ApiHistoryApiTest.Config.class)
@WebAppConfiguration
@TestPropertySource(properties = {"jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "cors.allowed-origins=http://localhost:5173", "auth.csrf-cookie-secure=false"})
class ApiHistoryApiTest {
    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, JwtService.class, CurrentUserContext.class, AuthorizationExceptionHandler.class,
            HistoryParameterAdvice.class, SensorReadingController.class, SensorReadingQueryService.class,
            AgentTestController.class, AgentConversationService.class, FarmZoneScopeLookupAdapter.class})
    static class Config {
        @Bean
        ctu.project.duricare.telemetry.mqtt.repository.MqttSoilRepository mqttSoilMetadata() {
            // Keep the history HTTP slice offline; new persistence annotation is tested with real PG separately.
            return mock(ctu.project.duricare.telemetry.mqtt.repository.MqttSoilRepository.class);
        }

        @Bean
        UserRepository users() {
            return mock(UserRepository.class);
        }

        @Bean
        ZoneRepository zones() {
            return mock(ZoneRepository.class);
        }

        @Bean
        SensorRepository sensors() {
            return mock(SensorRepository.class);
        }

        @Bean
        SensorReadingRepository readings() {
            return mock(SensorReadingRepository.class);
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
        ObjectMapper json() {
            return new ObjectMapper();
        }

        @Bean
        ApiHistoryLimits limits() {
            return new ApiHistoryLimits(30, 2, 2, 2);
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
    SensorReadingRepository readings;
    @Autowired
    AgentConversationRepository conversations;
    @Autowired
    AgentMessageRepository messages;
    @Autowired
    AgentChatService chat;
    MockMvc mvc;
    static final String SENSOR = "/api/zones/TEST-own/sensors/TEMPERATURE/readings";
    static final UUID ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    static final String MESSAGES = "/api/agent/conversations/" + ID + "/messages";

    @BeforeEach
    void setup() {
        reset(users, zones, readings, conversations, messages, chat);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        when(zones.findFarmIdByCode("TEST-own")).thenReturn(Optional.of(1L));
        when(zones.findFarmIdByCode("TEST-foreign")).thenReturn(Optional.of(2L));
        when(zones.findByCode("TEST-own")).thenReturn(Optional.of(Zone.builder().code("TEST-own").build()));
        when(zones.findByCode("TEST-foreign")).thenReturn(Optional.of(Zone.builder().code("TEST-foreign").build()));
    }

    @Test
    void anonymous401AndExpert403RemainUnchangedForEveryHistoryRoute() throws Exception {
        for (String url : List.of(SENSOR, "/api/agent/conversations", MESSAGES)) {
            mvc.perform(get(url)).andExpect(status().isUnauthorized())
                    .andExpect(content().json("{\"error\":\"unauthorized\"}"));
            mvc.perform(get(url).header("Authorization", bearer(Role.EXPERT))).andExpect(status().isForbidden())
                    .andExpect(content().json("{\"error\":\"forbidden\"}"));
        }
        verifyNoInteractions(readings, conversations, messages, chat);
    }

    @Test
    void adminCanReadBothFarmsAndOwnerOnlyOwnFarm() throws Exception {
        for (Role role : List.of(Role.ADMIN, Role.OWNER)) {
            mvc.perform(get(SENSOR).header("Authorization", bearer(role))).andExpect(status().isOk())
                    .andExpect(content().json("[]"));
        }
        String other = SENSOR.replace("TEST-own", "TEST-foreign");
        mvc.perform(get(other).header("Authorization", bearer(Role.ADMIN))).andExpect(status().isOk());
        clearInvocations(readings);
        mvc.perform(get(other).header("Authorization", bearer(Role.OWNER)).param("from", "2026-10-02T00:00:00Z")
                .param("to", "2026-10-01T00:00:00Z")).andExpect(status().isForbidden())
                .andExpect(content().json("{\"error\":\"forbidden\"}"));
        verifyNoInteractions(readings);
    }

    @Test
    void missingZone404PrecedesRangeValidation() throws Exception {
        mvc.perform(get(SENSOR.replace("TEST-own", "missing")).header("Authorization", bearer(Role.ADMIN))
                .param("from", "2026-10-02T00:00:00Z").param("to", "2026-10-01T00:00:00Z"))
                .andExpect(status().isNotFound()).andExpect(content().json("{\"error\":\"not_found\"}"));
        verifyNoInteractions(readings);
    }

    @Test
    void reversedAndOverlongRangesReturnOnlySafeMessage400() throws Exception {
        mvc.perform(get(SENSOR).header("Authorization", bearer(Role.OWNER)).param("from", "2026-10-02T00:00:00Z")
                .param("to", "2026-10-01T00:00:00Z")).andExpect(status().isBadRequest())
                .andExpect(content().json("{\"message\":\"from must be before or equal to to.\"}"));
        mvc.perform(get(SENSOR).header("Authorization", bearer(Role.ADMIN)).param("from", "2026-10-01T00:00:00Z")
                .param("to", "2026-10-31T00:00:00.000000001Z")).andExpect(status().isBadRequest())
                .andExpect(content().json("{\"message\":\"Sensor history range must not exceed 30 days.\"}"));
        verifyNoInteractions(readings);
    }

    @Test
    void malformedHistoryParametersHaveFixedMessagesWithoutEchoingInput() throws Exception {
        String tainted = "TEST-secret-select-SQL";
        for (String parameter : List.of("from", "to")) {
            String body = mvc.perform(get(SENSOR).header("Authorization", bearer(Role.OWNER)).param(parameter, tainted))
                    .andExpect(status().isBadRequest())
                    .andExpect(content().json("{\"message\":\"from and to must be valid ISO-8601 timestamps.\"}"))
                    .andReturn().getResponse().getContentAsString();
            assertThat(body).doesNotContain(tainted, "exception", "stackTrace");
        }
        mvc.perform(get(SENSOR.replace("TEMPERATURE", tainted)).header("Authorization", bearer(Role.ADMIN)))
                .andExpect(status().isBadRequest()).andExpect(content().json("{\"message\":\"Invalid sensor type.\"}"));
        mvc.perform(
                get("/api/agent/conversations/" + tainted + "/messages").header("Authorization", bearer(Role.OWNER)))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("{\"message\":\"Conversation id must be a UUID.\"}"));
        verifyNoInteractions(readings, conversations, messages, chat);
    }

    @Test
    void sensorCapReturnsFullExistingJsonArrayAndOverflow400() throws Exception {
        var sensor = new Sensor();
        sensor.setId(7L);
        var reading = new SensorReading();
        reading.setId(10L);
        reading.setSensor(sensor);
        reading.setValue(27.0);
        reading.setRecordAt(Instant.parse("2026-10-01T00:00:00Z"));
        reading.setSource("IOTLAB");
        when(readings.findApiHistory(anyString(), eq(SensorType.TEMPERATURE), any()))
                .thenReturn(List.of(reading, reading));
        mvc.perform(get(SENSOR).header("Authorization", bearer(Role.OWNER))).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[0].length()").value(11))
                .andExpect(jsonPath("$[0].id").value(10)).andExpect(jsonPath("$[0].sensorId").value(7))
                .andExpect(jsonPath("$[0].value").value(27.0)).andExpect(jsonPath("$[0].source").value("IOTLAB"))
                .andExpect(jsonPath("$[0].recordAt").value("2026-10-01T00:00:00Z"))
                .andExpect(jsonPath("$[0].dataBasis").value("UNSPECIFIED"))
                .andExpect(jsonPath("$[0].sourceStreamId").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$[0].sourceAssignmentId").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$[0].observedUnit").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$[0].timeBasis").value(org.hamcrest.Matchers.nullValue()))
                .andExpect(jsonPath("$[0].identityAssurance").value(org.hamcrest.Matchers.nullValue()));
        when(readings.findApiHistory(anyString(), eq(SensorType.TEMPERATURE), any()))
                .thenReturn(Arrays.asList(null, null, null));
        mvc.perform(get(SENSOR).header("Authorization", bearer(Role.OWNER))).andExpect(status().isBadRequest())
                .andExpect(content()
                        .json("{\"message\":\"Sensor history exceeds 2 readings; request a smaller time range.\"}"));
    }

    @Test
    void ownConversationArraysRetainFieldsAndMessageChronologyForAdminAndOwner() throws Exception {
        var conversation = conversation();
        var question = message(10, AgentMessage.Role.USER);
        var answer = message(11, AgentMessage.Role.ASSISTANT);
        when(conversations.findByUser_IdOrderByUpdatedAtDescIdDesc(eq(1L), any())).thenReturn(List.of(conversation));
        when(conversations.findByIdAndUser_Id(ID, 1L)).thenReturn(Optional.of(conversation));
        when(messages.findByConversation_IdOrderByIdAsc(eq(ID), any())).thenReturn(List.of(question, answer));
        for (Role role : List.of(Role.ADMIN, Role.OWNER)) {
            mvc.perform(get("/api/agent/conversations").header("Authorization", bearer(role)))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].length()").value(5)).andExpect(jsonPath("$[0].id").value(ID.toString()))
                    .andExpect(jsonPath("$[0].title").value("TEST-title"));
            mvc.perform(get(MESSAGES).header("Authorization", bearer(role))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(2)).andExpect(jsonPath("$[0].length()").value(9))
                    .andExpect(jsonPath("$[0].careActions").isArray())
                    .andExpect(jsonPath("$[0].careActions").isEmpty())
                    .andExpect(jsonPath("$[1].careActions").isArray())
                    .andExpect(jsonPath("$[1].careActions").isEmpty())
                    .andExpect(jsonPath("$[0].citations.status").value("NONE"))
                    .andExpect(jsonPath("$[0].citations.groups").isEmpty()).andExpect(jsonPath("$[0].id").value(10))
                    .andExpect(jsonPath("$[1].id").value(11)).andExpect(jsonPath("$[0].role").value("USER"))
                    .andExpect(jsonPath("$[1].role").value("ASSISTANT"))
                    .andExpect(jsonPath("$[0].toolsUsed").isArray());
        }
        verifyNoInteractions(chat);
    }

    @Test
    void foreignAndMissingConversation404AreIdenticalAndPrecedeMessageQuery() throws Exception {
        for (Role role : List.of(Role.ADMIN, Role.OWNER)) {
            for (UUID id : List.of(ID, UUID.randomUUID())) {
                mvc.perform(get("/api/agent/conversations/" + id + "/messages").header("Authorization", bearer(role)))
                        .andExpect(status().isNotFound()).andExpect(content().json("{\"error\":\"not_found\"}"));
            }
        }
        verifyNoInteractions(messages, chat);
    }

    @Test
    void bothConversationOverflowsReturnMessage400WithoutPartialArrays() throws Exception {
        when(conversations.findByUser_IdOrderByUpdatedAtDescIdDesc(eq(1L), any()))
                .thenReturn(Arrays.asList(null, null, null));
        mvc.perform(get("/api/agent/conversations").header("Authorization", bearer(Role.OWNER)))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("{\"message\":\"Conversation history exceeds 2 conversations.\"}"));
        when(conversations.findByIdAndUser_Id(ID, 1L)).thenReturn(Optional.of(conversation()));
        when(messages.findByConversation_IdOrderByIdAsc(eq(ID), any())).thenReturn(Arrays.asList(null, null, null));
        mvc.perform(get(MESSAGES).header("Authorization", bearer(Role.ADMIN))).andExpect(status().isBadRequest())
                .andExpect(content().json("{\"message\":\"Conversation history exceeds 2 messages.\"}"));
        verifyNoInteractions(chat);
    }

    @Test
    void deletionOfOwnedConversationDoesNotLoadCappedHistoryAndReturns204() throws Exception {
        when(conversations.findOwnedForUpdate(ID, 1L)).thenReturn(Optional.of(conversation()));
        mvc.perform(delete("/api/agent/conversations/" + ID).header("Authorization", bearer(Role.OWNER)))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
        verify(messages).deleteByConversation_Id(ID);
        verify(messages).flush();
        verify(messages, never()).findByConversation_IdOrderByIdAsc(any(), any());
        verify(conversations).delete(any(AgentConversation.class));
        verifyNoInteractions(chat);
    }

    @Test
    void historyAdviceDoesNotChangeLatestOrDeleteConversionErrors() throws Exception {
        mvc.perform(get(SENSOR.replace("TEMPERATURE/readings", "invalid/latest")).header("Authorization",
                bearer(Role.ADMIN))).andExpect(status().isBadRequest()).andExpect(content().string(""));
        mvc.perform(delete("/api/agent/conversations/invalid").header("Authorization", bearer(Role.ADMIN)))
                .andExpect(status().isBadRequest()).andExpect(content().string(""));
        verifyNoInteractions(readings, conversations, messages, chat);
    }

    String bearer(Role role) {
        var user = new User();
        user.setId(1L);
        user.setEmail("TEST-" + role.name().toLowerCase(Locale.ROOT) + "@example.invalid");
        user.setRole(role);
        if (role == Role.OWNER) {
            user.setFarm(Farm.builder().id(1L).build());
        }
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        return "Bearer " + jwt.generateAccessToken(user);
    }

    AgentConversation conversation() {
        var c = new AgentConversation();
        c.setId(ID);
        c.setTitle("TEST-title");
        c.setCreatedAt(Instant.parse("2026-10-01T00:00:00Z"));
        c.setUpdatedAt(c.getCreatedAt());
        return c;
    }

    AgentMessage message(long id, AgentMessage.Role role) {
        var m = new AgentMessage();
        m.setId(id);
        m.setRole(role);
        m.setContent("TEST-content");
        m.setCreatedAt(Instant.parse("2026-10-01T00:00:00Z").plusSeconds(id));
        return m;
    }
}
