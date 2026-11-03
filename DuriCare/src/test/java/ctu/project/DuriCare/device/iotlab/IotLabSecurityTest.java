package ctu.project.DuriCare.device.iotlab;

import java.util.List;

import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.auth.Role;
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

import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringJUnitConfig(IotLabSecurityTest.Config.class)
@WebAppConfiguration
@TestPropertySource(properties = {"jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "cors.allowed-origins=http://localhost:5173", "auth.csrf-cookie-secure=false"})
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
        java.time.Clock iotLabClock() {
            return java.time.Clock.fixed(IotLabTestSupport.NOW, java.time.ZoneOffset.UTC);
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
        var run = new IotLabPoller.Run(null, null, "COMPLETED", new IotLabStats().snapshot(), java.util.Map.of(), IotLabRunTrigger.MANUAL, 0L);
        when(poller.synchronize(any())).thenReturn(run);
        when(poller.lastRun()).thenReturn(run);
        when(mappings.list()).thenReturn(List.of());
    }

    String bearer(Role role) {
        var user = new User();
        user.setEnabled(true);
        user.setEmail("TEST-" + role + "@example.invalid");
        user.setRole(role);
        user.setFarm(role == Role.OWNER ? ctu.project.DuriCare.device.entity.Farm.builder().id(1L).build() : null);
        when(context.getBean(UserRepository.class).findByEmail(user.getEmail())).thenReturn(java.util.Optional.of(user));
        return "Bearer " + jwt.generateAccessToken(user);
    }

    List<org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder> requests() {
        return List.of(
                get("/api/admin/iotlab/mappings"), put("/api/admin/iotlab/mappings").contentType("application/json").content("{\"streamId\":104,\"stationId\":22,\"zoneId\":1,\"sensorType\":\"TEMPERATURE\",\"expectedSensorId\":1,\"enabled\":true}"),
                delete("/api/admin/iotlab/mappings?id=1"), post("/api/admin/iotlab/mappings/validate"), post("/api/admin/iotlab/sync?days=3"), get("/api/admin/iotlab/status"),
                post("/api/admin/iotlab/mappings/1/reset-progress").contentType("application/json").content("{\"from\":\"2026-10-11T12:00:00Z\"}"));
    }

    @Test
    void adminAuthorizedForEveryEndpoint() throws Exception {
        for (var request : requests())
            mvc.perform(request.header("Authorization", bearer(Role.ADMIN))).andExpect(status().is2xxSuccessful());
    }

    @Test
    void ownerForbiddenForEveryEndpointBeforeServiceCalls() throws Exception {
        for (var request : requests())
            mvc.perform(request.header("Authorization", bearer(Role.OWNER))).andExpect(status().isForbidden());
        verifyNoInteractions(mappings, poller);
    }

    @Test
    void anonymousUnauthorizedForEveryEndpoint() throws Exception {
        for (var request : requests()) mvc.perform(request).andExpect(status().isUnauthorized());
        verifyNoInteractions(mappings, poller);
    }

    @Test
    void statusDoesNotExposeConfigurationCredentialsOrTokens() throws Exception {
        String body = mvc.perform(get("/api/admin/iotlab/status").header("Authorization", bearer(Role.ADMIN))).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(body).doesNotContain("TEST-secret", "password", "username", "token", "Authorization", "authUrl");
    }

    @Test
    void invalidMappingAndManualDaysRejected() throws Exception {
        mvc.perform(put("/api/admin/iotlab/mappings").header("Authorization", bearer(Role.ADMIN)).contentType("application/json").content("{\"streamId\":-1}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/admin/iotlab/sync?days=31").header("Authorization", bearer(Role.ADMIN))).andExpect(status().isBadRequest());
        mvc.perform(delete("/api/admin/iotlab/mappings?id=-1").header("Authorization", bearer(Role.ADMIN))).andExpect(status().isBadRequest());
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
