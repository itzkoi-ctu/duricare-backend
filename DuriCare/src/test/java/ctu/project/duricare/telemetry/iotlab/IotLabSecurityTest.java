package ctu.project.duricare.telemetry.iotlab;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.AuthorizationExceptionHandler;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.identity.security.SecurityConfig;
import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.controller.IotLabAdminController;
import ctu.project.duricare.telemetry.iotlab.dto.IotLabRunTrigger;
import ctu.project.duricare.telemetry.iotlab.dto.IotLabStats;
import ctu.project.duricare.telemetry.iotlab.service.IIotLabMappingService;
import ctu.project.duricare.telemetry.iotlab.service.IIotLabRunLogService;
import ctu.project.duricare.telemetry.iotlab.worker.IotLabPoller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitConfig(IotLabSecurityTest.Config.class)
@WebAppConfiguration
@TestPropertySource(properties = {"jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "cors.allowed-origins=http://localhost:5173", "auth.csrf-cookie-secure=false"})
class IotLabSecurityTest {
    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, JwtService.class, IotLabAdminController.class, AuthorizationExceptionHandler.class})
    static class Config {
        @Bean
        UserRepository users() {
            return mock(UserRepository.class);
        }

        @Bean
        IIotLabRunLogService runLog() {
            return mock(IIotLabRunLogService.class);
        }

        @Bean
        Clock iotLabClock() {
            return Clock.fixed(IotLabTestSupport.NOW, ZoneOffset.UTC);
        }

        @Bean
        IIotLabMappingService mappings() {
            return mock(IIotLabMappingService.class);
        }

        @Bean
        IotLabPoller poller() {
            return mock(IotLabPoller.class);
        }

        @Bean
        IotLabProperties properties() {
            var p = new IotLabProperties();
            p.setPassword("TEST-secret-password");
            p.setUsername("TEST-secret-user");
            return p;
        }
    }

    @Autowired
    WebApplicationContext context;
    @Autowired
    JwtService jwt;
    @Autowired
    IIotLabMappingService mappings;
    @Autowired
    IotLabPoller poller;
    MockMvc mvc;

    @BeforeEach
    void setup() {
        reset(mappings, poller);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        var run = new IotLabPoller.Run(null, null, "COMPLETED", new IotLabStats().snapshot(), Map.of(),
                IotLabRunTrigger.MANUAL, 0L);
        when(poller.synchronize(any())).thenReturn(run);
        when(poller.lastRun()).thenReturn(run);
        when(mappings.list()).thenReturn(List.of());
    }

    String bearer(Role role) {
        var user = new User();
        user.setEnabled(true);
        user.setEmail("TEST-" + role + "@example.invalid");
        user.setRole(role);
        user.setFarm(role == Role.OWNER ? Farm.builder().id(1L).build() : null);
        when(context.getBean(UserRepository.class).findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        return "Bearer " + jwt.generateAccessToken(user);
    }

    List<MockHttpServletRequestBuilder> requests() {
        return List.of(get("/api/admin/iotlab/mappings"),
                put("/api/admin/iotlab/mappings").contentType("application/json").content(
                        "{\"streamId\":104,\"stationId\":22,\"zoneId\":1,\"sensorType\":\"TEMPERATURE\",\"expectedSensorId\":1,\"enabled\":true}"),
                delete("/api/admin/iotlab/mappings?id=1"), post("/api/admin/iotlab/mappings/validate"),
                post("/api/admin/iotlab/sync?days=3"), get("/api/admin/iotlab/status"),
                post("/api/admin/iotlab/mappings/1/reset-progress").contentType("application/json")
                        .content("{\"from\":\"2026-10-11T12:00:00Z\"}"));
    }

    @Test
    void adminAuthorizedForEveryEndpoint() throws Exception {
        for (var request : requests()) {
            mvc.perform(request.header("Authorization", bearer(Role.ADMIN))).andExpect(status().is2xxSuccessful());
        }
    }

    @Test
    void ownerForbiddenForEveryEndpointBeforeServiceCalls() throws Exception {
        for (var request : requests()) {
            mvc.perform(request.header("Authorization", bearer(Role.OWNER))).andExpect(status().isForbidden());
        }
        verifyNoInteractions(mappings, poller);
    }

    @Test
    void anonymousUnauthorizedForEveryEndpoint() throws Exception {
        for (var request : requests()) {
            mvc.perform(request).andExpect(status().isUnauthorized());
        }
        verifyNoInteractions(mappings, poller);
    }

    @Test
    void statusDoesNotExposeConfigurationCredentialsOrTokens() throws Exception {
        String body = mvc.perform(get("/api/admin/iotlab/status").header("Authorization", bearer(Role.ADMIN)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("TEST-secret", "password", "username", "token", "Authorization", "authUrl");
    }

    @Test
    void invalidMappingAndManualDaysRejected() throws Exception {
        mvc.perform(put("/api/admin/iotlab/mappings").header("Authorization", bearer(Role.ADMIN))
                .contentType("application/json").content("{\"streamId\":-1}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/admin/iotlab/sync?days=31").header("Authorization", bearer(Role.ADMIN)))
                .andExpect(status().isBadRequest());
        mvc.perform(delete("/api/admin/iotlab/mappings?id=-1").header("Authorization", bearer(Role.ADMIN)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(mappings, poller);
    }

    @Test
    void resetProgressRejectsAnonymous401AndOwner403AndMalformedInput400() throws Exception {
        String url = "/api/admin/iotlab/mappings/1/reset-progress";
        mvc.perform(post(url)).andExpect(status().isUnauthorized());
        mvc.perform(post(url).header("Authorization", bearer(Role.OWNER))).andExpect(status().isForbidden());
        mvc.perform(post(url).header("Authorization", bearer(Role.ADMIN)).contentType("application/json")
                .content("{\"from\":\"not-an-instant\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/admin/iotlab/mappings/-1/reset-progress").header("Authorization", bearer(Role.ADMIN)))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(mappings, poller);
    }
}
