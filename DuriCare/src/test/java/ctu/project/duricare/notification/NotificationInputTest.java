package ctu.project.duricare.notification;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ctu.project.duricare.notification.dto.NotificationInput;
import ctu.project.duricare.notification.exception.NotificationFailure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class NotificationInputTest {
    @ParameterizedTest
    @ValueSource(strings = {"-1", "+1", "01", "1.0", "1e2", " 1", "1 ", "", "9223372036854775808"})
    void rejectsAmbiguousOrOverflowDecimalStrings(String value) {
        assertThatThrownBy(() -> NotificationInput.decimal(value, true)).isInstanceOf(NotificationFailure.class);
    }

    @Test
    void preservesIdentifiersAboveJavascriptSafeInteger() {
        assertThat(NotificationInput.decimal("9007199254740993", false)).isEqualTo(9007199254740993L);
        assertThat(NotificationInput.decimal("9223372036854775807", false)).isEqualTo(Long.MAX_VALUE);
        assertThat(NotificationInput.decimal("0", true)).isZero();
        assertThatThrownBy(() -> NotificationInput.decimal("0", false)).isInstanceOf(NotificationFailure.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}{}", "{\"x\":1,\"x\":2}", "{\"extra\":1}", "[]", "null", "{"})
    void exactRequestsRejectDuplicatesTrailingValuesAndUnknownKeys(String input) {
        assertThatThrownBy(() -> NotificationInput.exact(input.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(NotificationFailure.class);
    }

    @Test
    void rejectsMalformedUtf8AndBodyLimit() {
        assertThatThrownBy(() -> NotificationInput.object(new byte[]{(byte) 0xC3}, 4))
                .isInstanceOf(NotificationFailure.class);
        assertThatThrownBy(() -> NotificationInput.object("{}".getBytes(StandardCharsets.UTF_8), 1))
                .isInstanceOf(NotificationFailure.class);
    }

    @Test
    void versionsMustBeStringsAndChoicesMustBeBooleans() {
        var node = NotificationInput.object("{\"v\":1,\"b\":\"true\"}".getBytes(StandardCharsets.UTF_8), 100);
        assertThatThrownBy(() -> NotificationInput.version(node.get("v"))).isInstanceOf(NotificationFailure.class);
        assertThatThrownBy(() -> NotificationInput.bool(node.get("b"))).isInstanceOf(NotificationFailure.class);
    }

    @Test
    void callbackFitsTelegramLimitWithoutLosingLongIds() {
        String encoded = NotificationInput.callback(Long.MAX_VALUE, 9007199254740993L, Long.MAX_VALUE, 3);
        assertThat(encoded.getBytes(StandardCharsets.UTF_8)).hasSizeLessThanOrEqualTo(64);
        var result = NotificationInput.callback(encoded);
        assertThat(result.generation()).isEqualTo(Long.MAX_VALUE);
        assertThat(result.zoneId()).isEqualTo(9007199254740993L);
        assertThat(result.version()).isEqualTo(Long.MAX_VALUE);
        assertThat(result.action()).isEqualTo(3);
        assertThatThrownBy(() -> NotificationInput.callback(encoded + "=")).isInstanceOf(NotificationFailure.class);
        assertThatThrownBy(() -> NotificationInput.callback("bad")).isInstanceOf(NotificationFailure.class);
        assertThatThrownBy(() -> NotificationInput.callback(-1, 1, 0, 0)).isInstanceOf(NotificationFailure.class);
    }

    @Test
    void uuidHasOneWireRepresentation() {
        assertThatThrownBy(() -> NotificationInput.uuid("1-1-1-1-1")).isInstanceOf(NotificationFailure.class);
        String id = "abcdefff-1234-4321-abcd-123456789012";
        assertThat(NotificationInput.uuid(id).toString()).isEqualTo(id);
        assertThatThrownBy(() -> NotificationInput.uuid(id.toUpperCase())).isInstanceOf(NotificationFailure.class);
    }
}
