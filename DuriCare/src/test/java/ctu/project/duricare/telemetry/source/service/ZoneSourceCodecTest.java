package ctu.project.duricare.telemetry.source.service;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.from;

class ZoneSourceCodecTest {
    static final String ID = "00000000-0000-4000-8000-000000000001";
    static String node(String extra) {
        return "{\"contractVersion\":\"ZS-1\",\"operationId\":\"" + ID
                + "\",\"kind\":\"REGISTER_NODE\",\"providerId\":\"1\",\"nodeKind\":\"STATION\",\"externalId\":\"101\",\"reason\":\"TEST\""
                + extra + "}";
    }
    static ZoneSourceCodec.Command parse(String s) {
        return ZoneSourceCodec.parse(s.getBytes(StandardCharsets.UTF_8));
    }
    @Test
    void canonicalOmittedNullableAndUuidExcluded() {
        var a = parse(node(""));
        var b = parse(node(",\"displayName\":null").replace(ID, UUID.randomUUID().toString()));
        assertThat(a.canonical()).isEqualTo(
                "{\"contractVersion\":\"ZS-1\",\"displayName\":null,\"externalId\":\"101\",\"kind\":\"REGISTER_NODE\",\"nodeKind\":\"STATION\",\"providerId\":\"1\",\"reason\":\"TEST\"}");
        assertThat(a.hash()).isEqualTo(b.hash()).hasSize(64);
        assertThat(ZoneSourceCodec.lock(1, a.operationId())).isNotEqualTo(ZoneSourceCodec.lock(2, a.operationId()));
    }
    @ParameterizedTest
    @ValueSource(strings = {",\"unknown\":true", ",\"reason\":\"duplicate\"", ",\"displayName\":12",
            ",\"displayName\":\"\\u0000\"", ",\"displayName\":\"\\ud800\"", ",\"displayName\":\"\\udc00\""})
    void rejectsMalformedAndUnknown(String extra) {
        assertThatThrownBy(() -> parse(node(extra))).isInstanceOf(ZoneSourceFailure.class);
    }
    @ParameterizedTest
    @ValueSource(strings = {"0", "01", "-1", "1.0", "9223372036854775808", " 1", "+1", "1e1"})
    void rejectsNoncanonicalIds(String value) {
        assertThatThrownBy(() -> parse(node("").replace("\"providerId\":\"1\"", "\"providerId\":\"" + value + "\"")))
                .isInstanceOf(ZoneSourceFailure.class);
    }
    @Test
    void rejectsInvalidUtf8TrailingAndSize() {
        assertThatThrownBy(() -> ZoneSourceCodec.parse(new byte[]{(byte) 0xc0, (byte) 0xaf}))
                .isInstanceOf(ZoneSourceFailure.class);
        assertThatThrownBy(() -> parse(node("") + "{}")).isInstanceOf(ZoneSourceFailure.class);
        assertThatThrownBy(() -> ZoneSourceCodec.parse(new byte[16385])).isInstanceOf(ZoneSourceFailure.class);
        assertThatThrownBy(() -> parse(node("").replace("\"providerId\":\"1\"", "\"providerId\":1")))
                .isInstanceOf(ZoneSourceFailure.class);
        assertThatThrownBy(() -> parse(node("").replace("TEST", "T\\nEST"))).isInstanceOf(ZoneSourceFailure.class);
    }
    @Test
    void unicodeIsNotNormalizedAndNoStrip() {
        assertThat(parse(node(",\"displayName\":\"é\"")).hash())
                .isNotEqualTo(parse(node(",\"displayName\":\"é\"")).hash());
        assertThat(parse(node(",\"displayName\":\"  A  \"")).text("displayName")).isEqualTo("  A  ");
    }
    @Test
    void exactAgeIncludingFractionAndFuture() {
        var now = Instant.parse("2026-11-24T00:00:00Z");
        var row = new HashMap<String, Object>();
        assertThat(ZoneSourceReader.evidence(row, now)).containsEntry("state", "NEVER_RECORDED");
        row.put("received_at", Timestamp.from(now.minusSeconds(7200)));
        assertThat(ZoneSourceReader.evidence(row, now)).containsEntry("state", "RECORDED_RECENTLY");
        row.put("received_at", Timestamp.from(now.minusSeconds(7200).minusNanos(1000)));
        assertThat(ZoneSourceReader.evidence(row, now)).containsEntry("state", "RECORDED_OLD");
        row.put("received_at", Timestamp.from(now.plusNanos(1000)));
        assertThat(ZoneSourceReader.evidence(row, now)).containsEntry("state", "TIME_INCONSISTENT");
    }
    @Test
    void queryRejectsRepeatedUnknownAndOutOfBounds() {
        assertThatThrownBy(() -> ZoneSourceReader.query(Map.of("limit", new String[]{"1", "2"}), Set.of("limit")))
                .isInstanceOf(ZoneSourceFailure.class);
        assertThatThrownBy(() -> ZoneSourceReader.query(Map.of("other", new String[]{"1"}), Set.of("limit")))
                .isInstanceOf(ZoneSourceFailure.class);
        assertThatThrownBy(() -> ZoneSourceReader.limit(Map.of("limit", "101"))).isInstanceOf(ZoneSourceFailure.class);
        assertThat(ZoneSourceReader.limit(Map.of())).isEqualTo(20);
    }
}
