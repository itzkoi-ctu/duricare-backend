package ctu.project.duricare.telemetry.source;

import java.time.Instant;
import java.util.Arrays;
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
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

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
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.iotlab.service.IotLabSourceBindingService;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;
import ctu.project.duricare.telemetry.source.controller.SourceAdminController;
import ctu.project.duricare.telemetry.source.controller.SourceHttpAdvice;
import ctu.project.duricare.telemetry.source.controller.ZoneSourceController;
import ctu.project.duricare.telemetry.source.repository.SourceAssignmentRepository;
import ctu.project.duricare.telemetry.source.repository.SourceStreamRepository;
import ctu.project.duricare.telemetry.source.service.ISourceRegistryService;
import ctu.project.duricare.telemetry.source.service.ISourceRoutingService;
import ctu.project.duricare.telemetry.source.service.SourceReadingQueryService;

import static org.assertj.core.api.Assertions.entry;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.isNull;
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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitConfig(SourceDiagnosticsApiTest.Config.class)
@WebAppConfiguration
@TestPropertySource(properties = {"jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "cors.allowed-origins=http://localhost:5173", "auth.csrf-cookie-secure=false"})
class SourceDiagnosticsApiTest {
    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, JwtService.class, CurrentUserContext.class, AuthorizationExceptionHandler.class,
            SourceHttpAdvice.class, SourceAdminController.class, ZoneSourceController.class,
            SourceReadingQueryService.class, FarmZoneScopeLookupAdapter.class})
    static class Config {
        @Bean
        ctu.project.duricare.telemetry.mqtt.repository.MqttSoilRepository mqttSoilMetadata() {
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
        SensorReadingRepository readings() {
            return mock(SensorReadingRepository.class);
        }

        @Bean
        SourceStreamRepository streams() {
            return mock(SourceStreamRepository.class);
        }

        @Bean
        SourceAssignmentRepository assignments() {
            return mock(SourceAssignmentRepository.class);
        }

        @Bean
        ISourceRegistryService registry() {
            return mock(ISourceRegistryService.class);
        }

        @Bean
        ISourceRoutingService routing() {
            return mock(ISourceRoutingService.class);
        }

        @Bean
        IotLabSourceBindingService binding() {
            return mock(IotLabSourceBindingService.class);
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
    SourceStreamRepository streams;
    @Autowired
    ISourceRegistryService registry;
    @Autowired
    ISourceRoutingService routing;
    @Autowired
    IotLabSourceBindingService binding;
    MockMvc mvc;
    String base = "/api/v2/zones/TEST-own";

    @BeforeEach
    void setup() {
        reset(users, zones, readings, streams, registry, routing, binding);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        when(zones.findFarmIdByCode("TEST-own")).thenReturn(Optional.of(1L));
        when(zones.findFarmIdByCode("TEST-other")).thenReturn(Optional.of(2L));
        when(zones.findByCode("TEST-own")).thenReturn(Optional.of(Zone.builder().id(1L).code("TEST-own").build()));
    }

    String bearer(Role role) {
        var u = new User();
        u.setId(1L);
        u.setEmail("TEST-" + role + "@example.invalid");
        u.setRole(role);
        u.setEnabled(true);
        if (role == Role.OWNER) {
            u.setFarm(Farm.builder().id(1L).build());
        }
        when(users.findByEmail(u.getEmail())).thenReturn(Optional.of(u));
        return "Bearer " + jwt.generateAccessToken(u);
    }

    @Test
    void anonymousAndExpertDeniedEveryDiagnosticRoute() throws Exception {
        for (String tail : List.of("/sources", "/sensors/TEMPERATURE/readings", "/sensors/TEMPERATURE/latest")) {
            mvc.perform(get(base + tail)).andExpect(status().isUnauthorized());
            mvc.perform(get(base + tail).header("Authorization", bearer(Role.EXPERT)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(readings, streams);
    }

    @Test
    void ownerCannotReadOtherFarmEvenWithStreamFilter() throws Exception {
        mvc.perform(get(base.replace("TEST-own", "TEST-other") + "/sensors/TEMPERATURE/readings")
                .param("streamId", "999").header("Authorization", bearer(Role.OWNER)))
                .andExpect(status().isForbidden());
        verifyNoInteractions(readings, streams);
    }

    @Test
    void historyKeepsBoundedArraysAndExplicitUnknownProvenance() throws Exception {
        var sensor = new Sensor();
        sensor.setId(1L);
        var r = new SensorReading();
        r.setId(7L);
        r.setSensor(sensor);
        r.setValue(27d);
        r.setRecordAt(Instant.parse("2026-01-01T00:00:00Z"));
        when(readings.findSourceHistory(eq("TEST-own"), eq(SensorType.TEMPERATURE), isNull(), isNull(), isNull(),
                any())).thenReturn(List.of(r));
        mvc.perform(get(base + "/sensors/TEMPERATURE/readings").header("Authorization", bearer(Role.OWNER)))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(7))
                .andExpect(jsonPath("$[0].selectionSemantics").value("SHARED_V1"))
                .andExpect(jsonPath("$[0].provenance.nodeId").isEmpty());
        verifyNoInteractions(streams);
    }

    @Test
    void overflowAndReversedRangeAreSafe400() throws Exception {
        mvc.perform(get(base + "/sensors/TEMPERATURE/readings").param("from", "2026-01-02T00:00:00Z")
                .param("to", "2026-01-01T00:00:00Z").header("Authorization", bearer(Role.OWNER)))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("{\"error\":\"SOURCE_HISTORY_RANGE_INVALID\"}"));
        when(readings.findSourceHistory(anyString(), any(), isNull(), isNull(), isNull(), any()))
                .thenReturn(Arrays.asList(null, null, null));
        mvc.perform(get(base + "/sensors/TEMPERATURE/readings").header("Authorization", bearer(Role.OWNER)))
                .andExpect(status().isBadRequest())
                .andExpect(content().json("{\"error\":\"SOURCE_HISTORY_OVERFLOW\"}"));
    }

    @Test
    void onlyAdminCanCreateAnyRegistryIdentity() throws Exception {
        var bodies = Map.of("source-providers",
                "{\"code\":\"TEST\",\"adapterKind\":\"MQTT\",\"configRef\":\"legacy-mqtt\"}", "source-nodes",
                "{\"providerId\":1,\"kind\":\"DEVICE\",\"externalId\":\"TEST\"}", "source-streams",
                "{\"providerId\":1,\"topic\":\"durian/TEST-own/sensors\",\"externalId\":\"TEMPERATURE\",\"sensorType\":\"TEMPERATURE\"}");
        for (var entry : bodies.entrySet()) {
            for (Role role : List.of(Role.OWNER, Role.EXPERT)) {
                mvc.perform(post("/api/v2/admin/" + entry.getKey()).contentType("application/json")
                        .content(entry.getValue()).header("Authorization", bearer(role)))
                        .andExpect(status().isForbidden());
            }
        }
        verifyNoInteractions(registry);
    }

    @Test
    void invalidQueryValuesDoNotEchoInputOrBecome500() throws Exception {
        for (String key : List.of("from", "streamId")) {
            mvc.perform(get(base + "/sensors/TEMPERATURE/readings").param(key, "TEST-sensitive-invalid")
                    .header("Authorization", bearer(Role.OWNER))).andExpect(status().isBadRequest())
                    .andExpect(content().json("{\"error\":\"SOURCE_REQUEST_INVALID\"}"));
        }
        verifyNoInteractions(readings, streams);
    }

    @Test
    void ownerAndExpertCannotChangeAssignmentOrBinding() throws Exception {
        for (Role role : List.of(Role.OWNER, Role.EXPERT)) {
            mvc.perform(delete("/api/v2/admin/source-streams/1/assignments/current").param("version", "1")
                    .header("Authorization", bearer(role))).andExpect(status().isForbidden());
            mvc.perform(put("/api/v2/admin/iotlab-mappings/1/source-binding").contentType("application/json")
                    .content("{\"streamId\":1,\"expectedMappingVersion\":0}").header("Authorization", bearer(role)))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(routing, binding);
    }
}
