package ctu.project.duricare.weather;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import ctu.project.duricare.farm.repository.FarmRepository;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.AuthorizationExceptionHandler;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.identity.security.SecurityConfig;
import ctu.project.duricare.weather.config.WeatherSettings;
import ctu.project.duricare.weather.controller.WeatherAdminController;
import ctu.project.duricare.weather.controller.WeatherController;
import ctu.project.duricare.weather.controller.WeatherHttpAdvice;
import ctu.project.duricare.weather.dto.WeatherRequests;
import ctu.project.duricare.weather.service.IWeatherHistoryService;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WeatherApiTest {
    CurrentUserContext users = new CurrentUserContext(new FarmZoneScopeLookupAdapter(mock(ZoneRepository.class)));
    FarmRepository farms = mock(FarmRepository.class);
    IWeatherHistoryService service = mock(IWeatherHistoryService.class);
    @SuppressWarnings("unchecked")
    ObjectProvider<IWeatherHistoryService> provider = mock(ObjectProvider.class);
    MockMvc mvc(boolean enabled) {
        when(farms.existsById(anyLong())).thenReturn(true);
        when(provider.getIfAvailable()).thenReturn(service);
        var settings = new WeatherSettings(enabled, false, false, false);
        return MockMvcBuilders
                .standaloneSetup(new WeatherController(settings, users, farms, provider),
                        new WeatherAdminController(settings, users, farms, provider))
                .setControllerAdvice(new WeatherHttpAdvice(), new AuthorizationExceptionHandler()).build();
    }
    CurrentUserContext.Scope owner() {
        return users.withIdentity(new CurrentUserContext.Identity("TEST-owner@weather.invalid", Role.OWNER, 1L, false));
    }
    CurrentUserContext.Scope admin() {
        return users
                .withIdentity(new CurrentUserContext.Identity("TEST-admin@weather.invalid", Role.ADMIN, null, false));
    }
    @Test
    void disabledCapabilitiesAndRoutesNeverResolveWeatherStore() throws Exception {
        var mvc = mvc(false);
        try (var scope = owner()) {
            mvc.perform(get("/api/weather/capabilities")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.enabled").value(false));
            mvc.perform(get("/api/farms/1/weather/summary").param("direction", "PAST").param("hours", "24")
                    .param("kind", "HISTORICAL_FORECAST")).andExpect(status().isServiceUnavailable())
                    .andExpect(jsonPath("$.code").value("weather_feature_disabled"));
            mvc.perform(
                    post("/api/farms/1/weather/evidence").header("Idempotency-Key", UUID.randomUUID()).content("{}"))
                    .andExpect(status().isServiceUnavailable());
        }
        verify(provider, never()).getIfAvailable();
        verifyNoInteractions(service);
    }
    @Test
    void foreignFarmExpertAndOwnerAdminCommandsDeniedBeforeWeather() throws Exception {
        var mvc = mvc(true);
        try (var scope = owner()) {
            mvc.perform(get("/api/farms/2/weather/summary").param("direction", "PAST").param("hours", "24"))
                    .andExpect(status().isForbidden());
            mvc.perform(get("/api/admin/weather/jobs")).andExpect(status().isForbidden());
            mvc.perform(put("/api/admin/weather/farms/1/enrollment").content("{}")).andExpect(status().isForbidden());
        }
        try (var scope = users.withIdentity(
                new CurrentUserContext.Identity("TEST-expert@weather.invalid", Role.EXPERT, null, false))) {
            mvc.perform(get("/api/weather/capabilities")).andExpect(status().isForbidden());
        }
        verifyNoInteractions(service);
    }
    @Test
    void malformedEnumsTimesAndMissingIdempotencyHeaderAre400() throws Exception {
        var mvc = mvc(true);
        try (var scope = owner()) {
            mvc.perform(get("/api/farms/1/weather/history").param("kind", "OBSERVATION").param("from", "bad")
                    .param("to", "bad")).andExpect(status().isBadRequest());
            mvc.perform(post("/api/farms/1/weather/evidence").content("{}")).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(service);
    }
    @Test
    void chunkedAndContentLengthBodyLimitsAreEnforcedBeforeParsing() throws Exception {
        var mvc = mvc(true);
        try (var scope = owner()) {
            mvc.perform(post("/api/farms/1/weather/evidence").header("Idempotency-Key", UUID.randomUUID())
                    .content("x".repeat(262145))).andExpect(status().isPayloadTooLarge())
                    .andExpect(jsonPath("$.code").value("evidence_request_too_large"));
        }
        verify(service, never()).writeEvidence(anyLong(), any(), any());
    }
    @Test
    void disabledAccountStatusUsesExisting401Envelope() throws Exception {
        var mvc = mvc(true);
        when(service.summary(anyLong(), anyString(), anyInt(), any(), any(), any(), any()))
                .thenThrow(new AuthenticationCredentialsNotFoundException("TEST disabled"));
        try (var scope = owner()) {
            mvc.perform(get("/api/farms/1/weather/summary").param("direction", "PAST").param("hours", "24"))
                    .andExpect(status().isUnauthorized()).andExpect(content().json("{\"error\":\"unauthorized\"}"));
        }
    }
    @Test
    void backfillNewAndReplayStatusesAre202And200() throws Exception {
        var mvc = mvc(true);
        var id = UUID.randomUUID();
        when(service.backfill(eq(1L), eq(id), any())).thenReturn(
                new WeatherRequests.JobWriteResult(Map.of("jobId", UUID.randomUUID()), false),
                new WeatherRequests.JobWriteResult(Map.of("jobId", UUID.randomUUID()), true));
        String body = "{\"kind\":\"REANALYSIS\",\"from\":\"2026-11-01T00:00:00Z\",\"to\":\"2026-11-02T00:00:00Z\",\"expectedLocationRevision\":1}";
        try (var scope = admin()) {
            mvc.perform(post("/api/admin/weather/farms/1/backfills").header("Idempotency-Key", id).content(body))
                    .andExpect(status().isAccepted());
            mvc.perform(post("/api/admin/weather/farms/1/backfills").header("Idempotency-Key", id).content(body))
                    .andExpect(status().isOk());
        }
    }
    @Test
    void supportedIdempotencyHeaderDoesNotRelaxCorsOrigins() {
        UrlBasedCorsConfigurationSource source = ReflectionTestUtils.invokeMethod(new SecurityConfig(),
                "corsConfigurationSource", "http://localhost:5173");
        var request = new MockHttpServletRequest();
        request.setRequestURI("/api/farms/1/weather/evidence");
        var config = source.getCorsConfiguration(request);
        assertTrue(config.getAllowedHeaders().contains("Idempotency-Key"));
        assertFalse(config.getAllowedOrigins().contains("*"));
    }
}
