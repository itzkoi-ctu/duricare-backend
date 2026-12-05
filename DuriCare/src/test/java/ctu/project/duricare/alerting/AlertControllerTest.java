package ctu.project.duricare.alerting;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import ctu.project.duricare.alerting.controller.AlertController;
import ctu.project.duricare.alerting.entity.Alert;
import ctu.project.duricare.alerting.entity.AlertSource;
import ctu.project.duricare.alerting.repository.AlertRepository;
import ctu.project.duricare.alerting.service.AlertQueryService;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.AuthTestSupport;

import static org.mockito.Mockito.any;
import static org.mockito.Mockito.argThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AlertControllerTest {
    private final AlertRepository alerts = mock(AlertRepository.class);
    private final ZoneRepository zones = mock(ZoneRepository.class);
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders
                .standaloneSetup(
                        new AlertController(new AlertQueryService(alerts, zones, AuthTestSupport.adminContext())))
                .build();
    }

    @Test
    void zoneEndpointUsesOrderedQueryAndSerializesFlatResponse() throws Exception {
        Zone zone = Zone.builder().id(2L).code("ZONE-02").build();
        when(zones.findByCode("ZONE-02")).thenReturn(Optional.of(zone));
        when(alerts.findByZoneIdAndResolvedFalseOrderByCreatedAtDesc(2L)).thenReturn(List.of(alert(zone)));
        mvc.perform(get("/api/zones/ZONE-02/alerts").param("resolved", "false")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1)).andExpect(jsonPath("$[0].type").value("TEMPERATURE"))
                .andExpect(jsonPath("$[0].severity").value("INFO")).andExpect(jsonPath("$[0].source").value("HARD"))
                .andExpect(jsonPath("$[0].message").value("Too hot")).andExpect(jsonPath("$[0].createdAt").exists())
                .andExpect(jsonPath("$[0].resolved").value(false)).andExpect(jsonPath("$[0].zoneCode").value("ZONE-02"))
                .andExpect(jsonPath("$[0].zone").doesNotExist());
        verify(alerts).findByZoneIdAndResolvedFalseOrderByCreatedAtDesc(2L);
    }

    @Test
    void dashboardDefaultsToUnresolvedAcrossZones() throws Exception {
        when(alerts.findByResolvedFalseOrderByCreatedAtDesc()).thenReturn(
                List.of(alert(Zone.builder().code("ZONE-02").build()), alert(Zone.builder().code("ZONE-03").build())));
        mvc.perform(get("/api/alerts")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].zoneCode").value("ZONE-03"));
        verifyNoInteractions(zones);
    }

    @Test
    void emptyHistoryReturnsArrayAndMissingZoneReturns404() throws Exception {
        mvc.perform(get("/api/alerts").param("resolved", "false")).andExpect(status().isOk())
                .andExpect(content().json("[]"));
        mvc.perform(get("/api/zones/MISSING/alerts")).andExpect(status().isNotFound());
    }

    @Test
    void unsupportedAndMalformedFiltersReturn400WithoutQueries() throws Exception {
        mvc.perform(get("/api/alerts").param("resolved", "true")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/zones/ZONE-02/alerts").param("resolved", "true")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/alerts").param("resolved", "invalid")).andExpect(status().isBadRequest());
        verifyNoInteractions(alerts, zones);
    }

    @Test
    void resolveAlertSetsResolvedTrueAndReturnsAlertResponse() throws Exception {
        Zone zone = Zone.builder().id(2L).code("ZONE-02").build();
        Alert existingAlert = alert(zone);
        when(alerts.findById(1L)).thenReturn(Optional.of(existingAlert));
        when(alerts.save(any(Alert.class))).thenAnswer(invocation -> invocation.getArgument(0));

        mvc.perform(patch("/api/alerts/1/resolve")).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.resolved").value(true)).andExpect(jsonPath("$.zoneCode").value("ZONE-02"));

        verify(alerts).findById(1L);
        verify(alerts).save(argThat(Alert::isResolved));
    }

    @Test
    void resolveAlertUnknownIdReturns404() throws Exception {
        when(alerts.findById(999L)).thenReturn(Optional.empty());

        mvc.perform(patch("/api/alerts/999/resolve")).andExpect(status().isNotFound());

        verify(alerts).findById(999L);
        verify(alerts, never()).save(any());
    }

    private Alert alert(Zone zone) {
        return new Alert(1L, zone, "TEMPERATURE", "INFO", AlertSource.HARD, "Too hot",
                Instant.parse("2026-09-10T03:00:00Z"), false);
    }
}
