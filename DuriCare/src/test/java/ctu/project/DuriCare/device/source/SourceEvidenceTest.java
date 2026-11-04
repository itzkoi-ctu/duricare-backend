package ctu.project.DuriCare.device.source;

import ctu.project.DuriCare.agent.conversation.ToolInvocationRecorder;
import ctu.project.DuriCare.agent.tool.*;
import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.device.dto.SensorReadingResponse;
import ctu.project.DuriCare.device.enums.SensorType;
import ctu.project.DuriCare.device.service.SensorReadingQueryService;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class SourceEvidenceTest {
    ObjectMapper json = new ObjectMapper();

    SourceReadingEvidence ref(String zone) {
        return new SourceReadingEvidence(7L, 1L, zone, 27d, Instant.parse("2026-01-01T00:00:00Z"), "IOTLAB", 9L, 11L, "PROVIDER_RESULT_TIME", "PROVIDER_AUTH");
    }

    @Test
    void toolUsesEvidenceForExactSelectedReadingAndZone() {
        var query = mock(SensorReadingQueryService.class);
        var users = mock(CurrentUserContext.class);
        var evidence = mock(SourceReadingQueryService.class);
        when(users.allowToolZone("getSensorData", "TEST-A")).thenReturn(true);
        when(query.getLatest("TEST-A", SensorType.TEMPERATURE)).thenReturn(new SensorReadingResponse(7L, 1L, 27d, ref("TEST-A").recordAt(), "IOTLAB"));
        when(evidence.evidence("TEST-A", 7L)).thenReturn(ref("TEST-A"));
        var result = new SensorDataTool(query, users, evidence).getSensorData("TEST-A");
        assertThat(result.temperatureEvidence()).isEqualTo(ref("TEST-A"));
        verify(evidence).evidence("TEST-A", 7L);
    }

    @Test
    void deniedToolCannotFetchProvenance() {
        var query = mock(SensorReadingQueryService.class);
        var users = mock(CurrentUserContext.class);
        var evidence = mock(SourceReadingQueryService.class);
        var result = new SensorDataTool(query, users, evidence).getSensorData("TEST-other");
        assertThat(result.error()).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
        verifyNoInteractions(query, evidence);
    }

    @Test
    void recorderRetainsCuratedEvidenceAndNeverRawUnknownFields() {
        var recorder = new ToolInvocationRecorder("TEST");
        var snapshot = new SensorSnapshot(27d, null, null, "TEST-A", null, ref("TEST-A").recordAt(), null, null, ref("TEST-A"), null, null);
        recorder.record("getSensorData", "{\"zoneCode\":\"TEST-A\",\"password\":\"TEST-secret\"}", json.writeValueAsString(snapshot));
        var stored = json.readTree(recorder.acquisitionEvidenceJson());
        assertThat(stored.path("readings").size()).isOne();
        assertThat(stored.path("readings").get(0).path("readingId").asLong()).isEqualTo(7);
        assertThat(recorder.acquisitionEvidenceJson()).doesNotContain("TEST-secret", "password");
    }

    @Test
    void crossZoneEvidenceIsMarkedIncompleteRatherThanStored() {
        var recorder = new ToolInvocationRecorder("TEST");
        var snapshot = new SensorSnapshot(27d, null, null, "TEST-A", null, null, null, null, ref("TEST-B"), null, null);
        recorder.record("getSensorData", "{\"zoneCode\":\"TEST-A\"}", json.writeValueAsString(snapshot));
        var stored = json.readTree(recorder.acquisitionEvidenceJson());
        assertThat(stored.path("readings").size()).isZero();
        assertThat(stored.path("captureIncomplete").asBoolean()).isTrue();
    }
}
