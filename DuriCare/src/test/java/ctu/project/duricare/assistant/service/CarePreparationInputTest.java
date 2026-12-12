package ctu.project.duricare.assistant.service;

import java.math.BigInteger;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.assistant.conversation.dto.MessageResponse;
import ctu.project.duricare.assistant.conversation.entity.AgentMessage;
import ctu.project.duricare.assistant.dto.AgentAskResponse;
import ctu.project.duricare.assistant.dto.CareAction;
import ctu.project.duricare.assistant.dto.CarePreparationInput;
import ctu.project.duricare.assistant.dto.CarePreparationResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CarePreparationInputTest {
    private final ObjectMapper json = new ObjectMapper();

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"windowDays\":null}", "{\"windowDays\":1}",
            "{\"windowDays\":7}", "{\"windowDays\":30}"})
    void acceptsOnlyBoundedOptionalInteger(String input) {
        assertThat(CarePreparationInput.decode(input)).isPresent();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "null", "[]", "{", "{\"windowDays\":0}", "{\"windowDays\":31}",
            "{\"windowDays\":-1}", "{\"windowDays\":1.5}", "{\"windowDays\":1.0}",
            "{\"windowDays\":\"7\"}", "{\"windowDays\":true}", "{\"windowDays\":[]}",
            "{\"windowDays\":999999999999999999999999}", "{\"windowDays\":7,\"actorId\":3}",
            "{\"windowDays\":7,\"zoneId\":1}", "{\"url\":\"javascript:alert(1)\"}",
            "{\"windowDays\":7,\"windowDays\":8}", "{} {}"})
    void refusesCoercionUnknownFieldsDuplicatesAndTrailingInput(String input) {
        assertThat(CarePreparationInput.decode(input)).isEmpty();
    }

    @Test
    void nullAndOversizedInputFailClosed() {
        assertThat(CarePreparationInput.decode(null)).isEmpty();
        assertThat(CarePreparationInput.decode(" ".repeat(1025))).isEmpty();
    }

    @Test
    void storedArgumentsAreStrictAndDoNotConvertStringsOrFloatingPointNumbers() {
        assertThat(CarePreparationInput.fromArguments(Map.of())).contains(new CarePreparationInput(null));
        for (Object value : List.of(7, 7L, BigInteger.valueOf(7))) {
            assertThat(CarePreparationInput.fromArguments(Map.of("windowDays", value)))
                    .contains(new CarePreparationInput(7));
        }
        for (Object value : List.of("7", true, 7.0, 1.5, BigInteger.ONE.shiftLeft(80), 0, 31)) {
            assertThat(CarePreparationInput.fromArguments(Map.of("windowDays", value))).isEmpty();
        }
        assertThat(CarePreparationInput.fromArguments(null)).isEmpty();
        assertThat(CarePreparationInput.fromArguments(Map.of("windowDays", 7, "operation", "ACTIVATE_PLAN")))
                .isEmpty();
    }

    @Test
    void successfulOutputMustMatchTheActualRequestedDaysAndExactShape() {
        String output = json.writeValueAsString(new CarePreparationResult(List.of(CareAction.openPlanner(7)), null));
        assertThat(CarePreparationInput.matchesOutput("{\"windowDays\":7}", output)).isTrue();
        assertThat(CarePreparationInput.matchesOutput("{\"windowDays\":8}", output)).isFalse();
        assertThat(CarePreparationInput.matchesOutput("{}", output)).isFalse();
        assertThat(CarePreparationInput.matchesOutput("{}", "null")).isFalse();
        assertThat(CarePreparationInput.matchesOutput("{}", CarePreparationResult.UNAVAILABLE_JSON)).isFalse();
        String unspecified = json.writeValueAsString(
                new CarePreparationResult(List.of(CareAction.openPlanner(null)), null));
        assertThat(CarePreparationInput.matchesOutput("{}", unspecified)).isTrue();
        assertThat(CarePreparationInput.matchesOutput("{\"windowDays\":null}", unspecified)).isTrue();
        assertThat(CarePreparationInput.matchesOutput("{}", unspecified.replace("CHAT-CARE-1", "CHAT-CARE-2")))
                .isFalse();
        assertThat(CarePreparationInput.matchesOutput("{}", unspecified.replace("OPEN_CARE_PLANNER", "ACTIVATE")))
                .isFalse();
        assertThat(CarePreparationInput.matchesOutput("{}", unspecified + " {}" )).isFalse();
    }

    @Test
    void additiveResponseDefaultsAreEmptyAndSourceCompatible() {
        var ask = new AgentAskResponse("answer", "fixture", null, List.of());
        var message = new MessageResponse(1L, AgentMessage.Role.ASSISTANT, "answer", "fixture", List.of(), 1L, null);
        assertThat(json.readTree(json.writeValueAsString(ask)).path("careActions").isArray()).isTrue();
        assertThat(ask.careActions()).isEmpty();
        assertThat(message.careActions()).isEmpty();
        assertThatThrownBy(() -> CareAction.openPlanner(0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CareAction("OTHER", CareAction.OPEN_CARE_PLANNER, 7))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CarePreparationResult(List.of(CareAction.openPlanner(1),
                CareAction.openPlanner(2)), null)).isInstanceOf(IllegalArgumentException.class);
    }
}
