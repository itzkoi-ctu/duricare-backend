package ctu.project.duricare.alerting;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import ctu.project.duricare.alerting.controller.AlertController;
import ctu.project.duricare.alerting.dto.AlertResponse;
import ctu.project.duricare.alerting.entity.Alert;
import ctu.project.duricare.alerting.entity.AlertSource;
import ctu.project.duricare.alerting.repository.AlertRepository;
import ctu.project.duricare.alerting.service.AlertEvidenceProjection;
import ctu.project.duricare.alerting.service.AlertQueryService;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.AuthTestSupport;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.identity.security.ZoneScopeLookup;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.source.service.SourceEvidenceJson;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

class AlertEvidenceProjectionTest {
    private static final String ZONE = "TEST-EVIDENCE";

    static String valid() {
        var sensor = new Sensor();
        sensor.setId(3L);
        sensor.setZone(Zone.builder().id(2L).code(ZONE).build());
        sensor.setType(SensorType.SOIL_MOISTURE);
        var reading = new SensorReading();
        reading.setId(4L);
        reading.setSensor(sensor);
        reading.setValue(49.94);
        reading.setRecordAt(Instant.parse("2026-12-07T03:00:00Z"));
        reading.setSourceStreamId(5L);
        reading.setSourceAssignmentId(6L);
        reading.setDataBasis("SYNTHETIC_TEST");
        reading.setTimeBasis("SERVER_RECEIVED_TIME");
        reading.setIdentityAssurance("ROUTING_ONLY");
        return SourceEvidenceJson.reading(reading);
    }

    @Test
    void actualStoredWrapperProjectsHistoricalTriggerOnly() {
        var evidence = AlertEvidenceProjection.from(valid(), ZONE);
        assertThat(evidence).isNotNull();
        assertThat(evidence.schemaVersion()).isOne();
        assertThat(evidence.evidenceScope()).isEqualTo("TRIGGER_ONLY");
        assertThat(evidence.readingId()).isEqualTo(4L);
        assertThat(evidence.assignmentId()).isEqualTo(6L);
        assertThat(evidence.dataBasis()).isEqualTo("SYNTHETIC_TEST");
        assertThat(evidence.value()).isEqualTo(49.94);
        assertThat(evidence.identityAssurance()).isEqualTo("ROUTING_ONLY");
    }

    static Stream<String> invalid() {
        String v = valid();
        return Stream.of("", "{", "null", "[]", v + "{}", v.replace("\"schemaVersion\":1", "\"schemaVersion\":2"),
                v.replace("TRIGGER_ONLY", "CURRENT_ALL"), v.replace("SHARED_V1", "PRIVATE_V2"),
                v.replace(ZONE, "TEST-OTHER-FARM"), v.replace("SYNTHETIC_TEST", "FUTURE_PRIVATE"),
                v.replace("\"readingId\":4", "\"readingId\":0"),
                v.replace("\"readingId\":4", "\"readingId\":9223372036854775808"),
                v.replace("\"sensorId\":3", "\"sensorId\":\"3\""),
                v.replace("\"schemaVersion\":1", "\"schemaVersion\":1,\"schemaVersion\":1"),
                v.replace("2026-12-07T03:00:00Z", "invalid-instant"),
                v.replace("\"trigger\":{", "\"trigger\":{\"password\":\"TEST-SECRET\","),
                v.replace("\"streamId\":5", "\"streamId\":null"), " ".repeat(16385));
    }

    @ParameterizedTest
    @MethodSource("invalid")
    void malformedUnsupportedAndPrivatePayloadsFailToUnknown(String raw) {
        assertThat(AlertEvidenceProjection.from(raw, ZONE)).isNull();
    }

    @Test
    void missingEvidenceDoesNotInferSyntheticFromZoneName() {
        assertThat(AlertEvidenceProjection.from(null, "TEST-WOKWI-SOIL")).isNull();
        var old = new AlertResponse(1L, "SOIL_TOO_DRY", "WARNING", AlertSource.HARD, "Test", Instant.EPOCH, false,
                "TEST-WOKWI-SOIL");
        assertThat(old.dataBasis()).isNull();
        assertThat(old.acquisitionEvidence()).isNull();
    }

    @Test
    void actualIotLabEnumsRemainSupported() {
        var evidence = AlertEvidenceProjection.from(valid().replace("SERVER_RECEIVED_TIME", "PROVIDER_RESULT_TIME")
                .replace("ROUTING_ONLY", "PROVIDER_AUTH"), ZONE);
        assertThat(evidence).isNotNull();
    }

    @Test
    void additiveHttpAlertContainsAllowedEvidenceAndUnknownLegacy() throws Exception {
        var alerts = mock(AlertRepository.class);
        var zones = mock(ZoneRepository.class);
        var zone = Zone.builder().id(2L).code(ZONE).build();
        var historical = new Alert(1L, zone, "SOIL_TOO_DRY", "WARNING", AlertSource.HARD, "Test",
                Instant.parse("2026-12-07T03:00:00Z"), false);
        historical.setAcquisitionEvidence(valid());
        var legacy = new Alert(2L, zone, "SOIL_TOO_DRY", "WARNING", AlertSource.HARD, "Test", Instant.EPOCH, false);
        when(alerts.findByResolvedFalseOrderByCreatedAtDesc()).thenReturn(List.of(historical, legacy));
        var mvc = MockMvcBuilders
                .standaloneSetup(
                        new AlertController(new AlertQueryService(alerts, zones, AuthTestSupport.adminContext())))
                .build();
        mvc.perform(get("/api/alerts")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].dataBasis").value("SYNTHETIC_TEST"))
                .andExpect(jsonPath("$[0].acquisitionEvidence.evidenceScope").value("TRIGGER_ONLY"))
                .andExpect(jsonPath("$[0].acquisitionEvidence.readingId").value(4))
                .andExpect(jsonPath("$[0].acquisitionEvidence.streamId").value(5))
                .andExpect(jsonPath("$[0].acquisitionEvidence.password").doesNotExist())
                .andExpect(jsonPath("$[1].dataBasis").isEmpty());
    }

    @Test
    void ownerFilterAndCrossFarmExpertAnonymousDenialsStayBeforeProjection() {
        var alerts = mock(AlertRepository.class);
        var zones = mock(ZoneRepository.class);
        var scope = mock(ZoneScopeLookup.class);
        when(scope.findFarmIdByCode("TEST-OTHER")).thenReturn(Optional.of(9L));
        var users = new CurrentUserContext(scope);
        var service = new AlertQueryService(alerts, zones, users);
        try (var ignored = users
                .withIdentity(new CurrentUserContext.Identity("owner@test.invalid", Role.OWNER, 4L, false))) {
            service.getUnresolved();
            verify(alerts).findByZone_Farm_IdAndResolvedFalseOrderByCreatedAtDesc(4L);
            assertThatThrownBy(() -> service.getUnresolvedForZone("TEST-OTHER"))
                    .isInstanceOf(ctu.project.duricare.identity.exception.ForbiddenException.class);
            verifyNoInteractions(zones);
        }
        try (var ignored = users
                .withIdentity(new CurrentUserContext.Identity("expert@test.invalid", Role.EXPERT, null, false))) {
            assertThatThrownBy(service::getUnresolved)
                    .isInstanceOf(ctu.project.duricare.identity.exception.ForbiddenException.class);
        }
        assertThatThrownBy(service::getUnresolved).isInstanceOf(
                org.springframework.security.authentication.AuthenticationCredentialsNotFoundException.class);
        verify(alerts, never()).findByResolvedFalseOrderByCreatedAtDesc();
    }
}
