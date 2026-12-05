package ctu.project.duricare.identity;

import java.util.List;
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
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.mqtt.exception.MqttSoilFailure;
import ctu.project.duricare.telemetry.provision.controller.SensorProvisionAdvice;
import ctu.project.duricare.telemetry.provision.controller.SensorProvisionController;
import ctu.project.duricare.telemetry.provision.service.ISensorProvisionService;

import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

/** Real HTTP security/JWT/method boundary and strict body decoding; persistence is separately tested on PG. */
@SpringJUnitConfig(MqttSoilSecurityTest.Config.class)
@WebAppConfiguration
@TestPropertySource(properties = {"jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "cors.allowed-origins=http://localhost:5199", "auth.csrf-cookie-secure=false"})
class MqttSoilSecurityTest {
    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, JwtService.class, SensorProvisionController.class, SensorProvisionAdvice.class,
            AuthorizationExceptionHandler.class})
    static class Config {
        @Bean UserRepository users() { return mock(UserRepository.class); }
        @Bean ISensorProvisionService provision() { return mock(ISensorProvisionService.class); }
    }

    @Autowired WebApplicationContext context;
    @Autowired JwtService jwt;
    @Autowired UserRepository users;
    @Autowired ISensorProvisionService service;
    MockMvc mvc;
    User admin, owner, expert;
    static final String PATH = "/api/v2/admin/zones/TEST-A/sensors/SOIL_N";
    static final String BODY = "{\"unit\":\"mg/kg\",\"reason\":\"TEST fixture\"}";

    @BeforeEach
    void setup() {
        reset(users, service);
        admin = FarmVisualSecurityTest.user("admin@test.invalid", Role.ADMIN);
        owner = FarmVisualSecurityTest.user("owner@test.invalid", Role.OWNER);
        expert = FarmVisualSecurityTest.user("expert@test.invalid", Role.EXPERT);
        for (var user : List.of(admin, owner, expert)) {
            when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        }
        mvc = webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void anonymousOwnerExpertCannotWriteEvenInvalidBodies() throws Exception {
        mvc.perform(put(PATH).contentType("application/json").content("{")).andExpect(status().isUnauthorized());
        for (var user : List.of(owner, expert)) {
            mvc.perform(put(PATH).header("Authorization", "Bearer " + jwt.generateAccessToken(user))
                    .contentType("application/json").content("{")).andExpect(status().isForbidden());
        }
        verifyNoInteractions(service);
    }

    @Test
    void disabledAdminAndStaleOwnerSessionRemainUnauthorized() throws Exception {
        String token = jwt.generateAccessToken(admin);
        admin.setEnabled(false);
        mvc.perform(put(PATH).header("Authorization", "Bearer " + token).contentType("application/json").content(BODY))
                .andExpect(status().isUnauthorized());
        token = jwt.generateAccessToken(owner);
        owner.setOwnerAuthVersion(3);
        mvc.perform(put(PATH).header("Authorization", "Bearer " + token).contentType("application/json").content(BODY))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(service);
    }

    @Test
    void adminReceivesCreatedResourceAndNaturalKeyReplay() throws Exception {
        when(service.provision(eq("TEST-A"), eq(SensorType.SOIL_N), any())).thenReturn(
                new ISensorProvisionService.Result(42, "TEST-A", SensorType.SOIL_N, "mg/kg", true),
                new ISensorProvisionService.Result(42, "TEST-A", SensorType.SOIL_N, "mg/kg", false));
        String token = jwt.generateAccessToken(admin);
        mvc.perform(put(PATH).header("Authorization", "Bearer " + token).contentType("application/json").content(BODY))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.id").value(42))
                .andExpect(header().string("Location", "/api/zones/TEST-A/sensors"));
        mvc.perform(put(PATH).header("Authorization", "Bearer " + token).contentType("application/json").content(BODY))
                .andExpect(status().isOk()).andExpect(jsonPath("$.created").value(false));
    }

    @Test
    void invalidBodyFailsBeforeServiceAndUsesExactFieldEnvelope() throws Exception {
        String token = jwt.generateAccessToken(admin);
        for (String body : List.of("{", "[]", "{}", "null", "{\"unit\":\"mg/kg\",\"reason\":\"x\\u0000y\"}",
                "{\"unit\":\"mg/kg\",\"reason\":\"x\",\"extra\":1}")) {
            mvc.perform(put(PATH).header("Authorization", "Bearer " + token).contentType("application/json").content(body))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value("mqtt_soil_error"))
                    .andExpect(jsonPath("$.code").value("MS_VALIDATION"));
        }
        verifyNoInteractions(service);
    }

    @Test
    void conflictAndUnavailableAreNotGeneric500() throws Exception {
        String token = jwt.generateAccessToken(admin);
        when(service.provision(anyString(), any(), any())).thenThrow(new MqttSoilFailure(409, "MS_UNIT_MISMATCH"),
                new MqttSoilFailure(503, "MS_STORE_UNAVAILABLE"));
        mvc.perform(put(PATH).header("Authorization", "Bearer " + token).contentType("application/json").content(BODY))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("MS_UNIT_MISMATCH"));
        mvc.perform(put(PATH).header("Authorization", "Bearer " + token).contentType("application/json").content(BODY))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("MS_STORE_UNAVAILABLE"));
    }
}
