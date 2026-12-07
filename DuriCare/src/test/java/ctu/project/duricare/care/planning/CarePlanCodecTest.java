package ctu.project.duricare.care.planning;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import ctu.project.duricare.care.planning.service.CareCommandCodec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CarePlanCodecTest {
    @Test
    void matchesApprovedCrossLanguageCanonicalHashAndLargeVersion() throws Exception {
        var fixture = CareCommandCodec.JSON
                .readTree(Files.readString(Path.of("docs/crop-care-plan-001/c0/fixtures.json")));
        var vector = fixture.get("canonicalVectors").get(0);
        var command = CareCommandCodec.parse(vector.get("command").toString().getBytes(StandardCharsets.UTF_8));
        assertThat(command.canonical()).isEqualTo(vector.get("canonicalUtf8").asString());
        assertThat(command.requestHash()).isEqualTo(vector.get("sha256").asString());
        assertThat(command.payload().get("expectedTaskVersion").asString()).isEqualTo("9007199254740993");
    }

    @Test
    void duplicateKeyUnknownKeyNumericAndMalformedUtf8Rejected() {
        String valid = "{\"protocol\":\"CCP-1\",\"operationId\":\"11111111-1111-4111-8111-111111111111\","
                + "\"farmId\":\"4\",\"zoneId\":\"12\",\"kind\":\"SET_REMINDER_PREFERENCE\","
                + "\"payload\":{\"expectedVersion\":\"0\",\"careReminders\":false}}";
        for (String invalid : new String[]{valid.replace("\"farmId\":\"4\"", "\"farmId\":4"),
                valid.replace("\"farmId\":\"4\"", "\"farmId\":\"4\",\"farmId\":\"4\""),
                valid.replace("\"expectedVersion\":\"0\"", "\"extra\":null,\"expectedVersion\":\"0\"")}) {
            assertThatThrownBy(() -> CareCommandCodec.parse(invalid.getBytes(StandardCharsets.UTF_8)))
                    .hasMessage("CCP_INVALID_REQUEST");
        }
        assertThatThrownBy(() -> CareCommandCodec.parse(new byte[]{(byte) 0xff})).hasMessage("CCP_INVALID_REQUEST");
        assertThatThrownBy(() -> CareCommandCodec.parse(new byte[262145])).hasMessage("CCP_INVALID_REQUEST");
    }
}
