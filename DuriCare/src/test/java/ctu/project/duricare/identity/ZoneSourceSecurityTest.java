package ctu.project.duricare.identity;

import java.util.List;
import java.util.Map;
import java.util.Optional;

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
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.AuthorizationExceptionHandler;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.identity.security.SecurityConfig;
import ctu.project.duricare.telemetry.source.controller.ZoneSourceAdminController;
import ctu.project.duricare.telemetry.source.controller.ZoneSourceHttpAdvice;
import ctu.project.duricare.telemetry.source.controller.ZoneSourceStatusController;
import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;
import ctu.project.duricare.telemetry.source.service.IZoneSourceReader;
import ctu.project.duricare.telemetry.source.service.IZoneSourceService;

import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

@SpringJUnitConfig(ZoneSourceSecurityTest.Config.class)
@WebAppConfiguration
@TestPropertySource(properties = {"jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "cors.allowed-origins=http://localhost:5199", "auth.csrf-cookie-secure=false"})
class ZoneSourceSecurityTest {
    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, JwtService.class, ZoneSourceAdminController.class, ZoneSourceStatusController.class,
            ZoneSourceHttpAdvice.class, AuthorizationExceptionHandler.class})
    static class Config {
        @Bean
        UserRepository users() {
            return mock(UserRepository.class);
        }
        @Bean
        IZoneSourceService commands() {
            return mock(IZoneSourceService.class);
        }
        @Bean
        IZoneSourceReader reader() {
            return mock(IZoneSourceReader.class);
        }
    }
    @Autowired
    WebApplicationContext context;
    @Autowired
    JwtService jwt;
    @Autowired
    UserRepository users;
    @Autowired
    IZoneSourceService service;
    @Autowired
    IZoneSourceReader reader;
    MockMvc mvc;
    User admin, owner, expert;
    static final String ID = "00000000-0000-4000-8000-000000000001";
    static final String[] PATHS = {"/api/v2/admin/source-nodes?providerId=1", "/api/v2/admin/source-operations/" + ID,
            "/api/v2/zones/TEST-A/source-status", "/api/v2/zones/TEST-A/source-assignments?sensorId=1"};
    @BeforeEach
    void setup() {
        reset(users, service, reader);
        admin = FarmVisualSecurityTest.user("admin@test.invalid", Role.ADMIN);
        owner = FarmVisualSecurityTest.user("owner@test.invalid", Role.OWNER);
        expert = FarmVisualSecurityTest.user("expert@test.invalid", Role.EXPERT);
        for (var u : List.of(admin, owner, expert)) {
            when(users.findByEmail(u.getEmail())).thenReturn(Optional.of(u));
        }
        mvc = webAppContextSetup(context).apply(springSecurity()).build();
    }
    @Test
    void anonymousEveryRoute401BeforeBody() throws Exception {
        for (var p : PATHS) {
            mvc.perform(get(p)).andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/v2/admin/source-operations").content("{")).andExpect(status().isUnauthorized());
        verifyNoInteractions(service, reader);
    }
    @Test
    void expertEveryRoute403() throws Exception {
        for (var p : PATHS) {
            mvc.perform(get(p).header("Authorization", "Bearer " + jwt.generateAccessToken(expert)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(service, reader);
    }
    @Test
    void ownerGlobalAndMutation403() throws Exception {
        String token = jwt.generateAccessToken(owner);
        for (int i = 0; i < 2; i++) {
            mvc.perform(get(PATHS[i]).header("Authorization", "Bearer " + token)).andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/v2/admin/source-operations").header("Authorization", "Bearer " + token).content("{"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service, reader);
    }
    @Test
    void disabledAdminAndStaleOwnerEpoch401() throws Exception {
        String token = jwt.generateAccessToken(admin);
        admin.setEnabled(false);
        for (var p : PATHS) {
            mvc.perform(get(p).header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
        }
        token = jwt.generateAccessToken(owner);
        owner.setOwnerAuthVersion(2);
        mvc.perform(get(PATHS[2]).header("Authorization", "Bearer " + token)).andExpect(status().isUnauthorized());
        verifyNoInteractions(service, reader);
    }
    @Test
    void strictBodyFailsBeforeService() throws Exception {
        String token = jwt.generateAccessToken(admin);
        for (String body : List.of("{", "{}", "[]", " ".repeat(16385))) {
            mvc.perform(post("/api/v2/admin/source-operations").header("Authorization", "Bearer " + token)
                    .contentType("application/json").content(body)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("ZS_REQUEST_INVALID"));
        }
        verifyNoInteractions(service);
    }
    @Test
    void freshReplayReceiptAndNoStore() throws Exception {
        when(service.command(any())).thenReturn(new IZoneSourceService.Applied(Map.of("replayed", false), false),
                new IZoneSourceService.Applied(Map.of("replayed", true), true));
        String body = "{\"contractVersion\":\"ZS-1\",\"operationId\":\"" + ID
                + "\",\"kind\":\"REGISTER_NODE\",\"providerId\":\"1\",\"nodeKind\":\"STATION\",\"externalId\":\"101\",\"reason\":\"TEST\"}";
        String token = jwt.generateAccessToken(admin);
        mvc.perform(post("/api/v2/admin/source-operations").header("Authorization", "Bearer " + token)
                .contentType("application/json").content(body)).andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"));
        mvc.perform(post("/api/v2/admin/source-operations").header("Authorization", "Bearer " + token)
                .contentType("application/json").content(body)).andExpect(status().isOk())
                .andExpect(jsonPath("$.replayed").value(true));
    }
    @Test
    void receiptQueryRejectedAndMissingIs404() throws Exception {
        String token = jwt.generateAccessToken(admin);
        mvc.perform(get(PATHS[1] + "?other=1").header("Authorization", "Bearer " + token))
                .andExpect(status().isBadRequest());
        when(service.operation(any())).thenThrow(new ZoneSourceFailure(404, "ZS_OPERATION_NOT_FOUND"));
        mvc.perform(get(PATHS[1]).header("Authorization", "Bearer " + token)).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("ZS_OPERATION_NOT_FOUND"));
    }
}
