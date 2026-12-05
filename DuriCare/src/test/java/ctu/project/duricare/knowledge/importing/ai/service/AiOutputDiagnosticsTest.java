package ctu.project.duricare.knowledge.importing.ai.service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import ctu.project.duricare.knowledge.importing.ai.dto.AiBlocks;
import ctu.project.duricare.knowledge.importing.ai.dto.AiOutput;
import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;

import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.BLOCK_IDS;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.BLOCK_NOT_SELECTED;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.BLOCK_RANGE_ORDER;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.EMPTY_EXCERPT;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.EMPTY_OUTPUT;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.EXCERPT_LIMIT;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.FINISH_NOT_STOP;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.ITEM_FIELDS;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.JSON_INVALID;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.LOCATOR_LIMIT;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.OUTCOME_OR_COUNT;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.OUTPUT_BYTES_LIMIT;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.RATIONALE_INVALID;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.REVIEW_FLAGS_INVALID;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.ROOT_FIELDS;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.SCHEMA_VERSION;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.SOURCE_RECONSTRUCTION;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.STAGE_INVALID;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.TITLE_INVALID;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.TOPIC_INVALID;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Extraction;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Locator;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Segment;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiOutputDiagnosticsTest {
    record Fixture(String name, byte[] bytes, String finish, AiFailure.Diagnostic reason) {
    }
    static final Extraction SOURCE = AiBlocksOutputTest.extraction("TEST source private 🌱\n", "LINES");
    static final AiBlocks.Selected SELECTED = AiBlocksOutputTest.all(SOURCE);
    static Map<String, Object> item() {
        var item = new LinkedHashMap<String, Object>();
        item.put("firstBlockId", SELECTED.range().firstBlockId());
        item.put("lastBlockId", SELECTED.range().lastBlockId());
        item.put("title", "TEST title");
        item.put("topic", null);
        item.put("stage", null);
        item.put("rationale", "TEST rationale");
        item.put("reviewFlags", List.of());
        return item;
    }
    static byte[] output(Map<String, Object> item) {
        return AiCanonical
                .bytes(Map.of("schemaVersion", "KIA-OUTPUT-1", "outcome", "SUGGESTIONS", "suggestions", List.of(item)));
    }
    static Fixture change(String field, Object value, AiFailure.Diagnostic reason) {
        var item = item();
        item.put(field, value);
        return new Fixture(field + "=" + value, output(item), "stop", reason);
    }
    static Fixture raw(String name, String json, AiFailure.Diagnostic reason) {
        return new Fixture(name, json.getBytes(StandardCharsets.UTF_8), "stop", reason);
    }
    static Stream<Fixture> rejected() {
        var valid = output(item());
        var text = new String(valid, StandardCharsets.UTF_8);
        return Stream.of(new Fixture("finish length", valid, "length", FINISH_NOT_STOP),
                new Fixture("finish tools", valid, "tool_calls", FINISH_NOT_STOP),
                new Fixture("finish missing", valid, null, FINISH_NOT_STOP),
                new Fixture("finish untrusted", valid, "PRIVATE_PROVIDER_TEXT\nSECRET", FINISH_NOT_STOP),
                new Fixture("empty", new byte[0], "stop", EMPTY_OUTPUT),
                new Fixture("null body", null, "stop", EMPTY_OUTPUT),
                new Fixture("byte cap", new byte[98305], "stop", OUTPUT_BYTES_LIMIT),
                new Fixture("invalid UTF8", new byte[]{(byte) 0xc3, 0x28}, "stop", JSON_INVALID),
                raw("malformed", "{PRIVATE_PROVIDER_TEXT", JSON_INVALID), raw("whitespace", "   ", JSON_INVALID),
                raw("BOM", "\ufeff" + text, JSON_INVALID),
                raw("duplicate keys",
                        text.replace("\"schemaVersion\":", "\"schemaVersion\":\"KIA-OUTPUT-1\",\"schemaVersion\":"),
                        JSON_INVALID),
                raw("unpaired surrogate", text.replace("TEST title", "\\ud800"), JSON_INVALID),
                raw("root null", "null", ROOT_FIELDS), raw("root array", "[]", ROOT_FIELDS),
                raw("root unknown", text.substring(0, text.length() - 1) + ",\"PRIVATE_UNKNOWN_KEY\":true}",
                        ROOT_FIELDS),
                raw("schema", text.replace("KIA-OUTPUT-1", "WRONG"), SCHEMA_VERSION),
                raw("outcome", text.replace("\"SUGGESTIONS\"", "\"OTHER\""), OUTCOME_OR_COUNT),
                raw("outcome inconsistent", text.replace("\"SUGGESTIONS\"", "\"NO_SUGGESTIONS\""), OUTCOME_OR_COUNT),
                raw("empty suggestions",
                        "{\"schemaVersion\":\"KIA-OUTPUT-1\",\"outcome\":\"SUGGESTIONS\",\"suggestions\":[]}",
                        OUTCOME_OR_COUNT),
                new Fixture("21 suggestions",
                        AiCanonical.bytes(Map.of("schemaVersion", "KIA-OUTPUT-1", "outcome", "SUGGESTIONS",
                                "suggestions", Collections.nCopies(21, item()))),
                        "stop", OUTCOME_OR_COUNT),
                change("originalExcerpt", "FORGED_PROVIDER_EXCERPT", ITEM_FIELDS),
                change("firstBlockId", 42, BLOCK_IDS),
                change("firstBlockId", "b999999-0000000000000000", BLOCK_NOT_SELECTED),
                change("title", 42, TITLE_INVALID), change("title", "   ", TITLE_INVALID),
                change("title", "x".repeat(201), TITLE_INVALID), change("title", "🌱".repeat(101), TITLE_INVALID),
                change("rationale", null, RATIONALE_INVALID), change("rationale", "x".repeat(301), RATIONALE_INVALID),
                change("topic", "OTHER", TOPIC_INVALID), change("topic", 42, TOPIC_INVALID),
                change("stage", "OTHER", STAGE_INVALID), change("reviewFlags", "not an array", REVIEW_FLAGS_INVALID),
                change("reviewFlags", List.of("OTHER"), REVIEW_FLAGS_INVALID),
                change("reviewFlags", List.of("UNITS_REVIEW", "UNITS_REVIEW"), REVIEW_FLAGS_INVALID),
                change("reviewFlags", Collections.nCopies(9, "UNITS_REVIEW"), REVIEW_FLAGS_INVALID),
                change("reviewFlags", List.of(42), REVIEW_FLAGS_INVALID));
    }
    static void assertRejected(byte[] bytes, String finish, Extraction source, AiBlocks.Selected selected,
            AiFailure.Diagnostic reason) {
        var failure = assertThrows(AiFailure.class, () -> AiOutput.validate(bytes, finish, source, selected));
        assertEquals(400, failure.status());
        assertEquals("invalid_output", failure.code());
        assertEquals("invalid_output", failure.getMessage());
        assertEquals(reason, failure.diagnostic());
        assertNull(failure.getCause());
    }
    @ParameterizedTest(name = "{index}: {0}")
    @MethodSource("rejected")
    void rejectsEntireOutputWithSafeInternalCategory(Fixture f) {
        assertRejected(f.bytes(), f.finish(), SOURCE, SELECTED, f.reason());
    }
    @Test
    void rangesMustStayWithinSelectionInOrderWithoutOverlap() {
        var e = AiBlocksOutputTest.extraction(("x".repeat(900) + "\n").repeat(3), "LINES");
        var all = AiBlocksOutputTest.all(e);
        var first = all.blocks().get(0).id();
        var second = all.blocks().get(1).id();
        var one = item();
        one.put("firstBlockId", second);
        one.put("lastBlockId", first);
        assertRejected(output(one), "stop", e, all, BLOCK_RANGE_ORDER);
        one.put("firstBlockId", first);
        one.put("lastBlockId", second);
        byte[] overlap = AiCanonical.bytes(
                Map.of("schemaVersion", "KIA-OUTPUT-1", "outcome", "SUGGESTIONS", "suggestions", List.of(one, one)));
        assertRejected(overlap, "stop", e, all, BLOCK_RANGE_ORDER);
        var selected = AiBlocks.select(all.map(), new AiBlocks.Selection(second, second));
        assertRejected(output(one), "stop", e, selected, BLOCK_NOT_SELECTED);
    }
    @Test
    void reconstructedExcerptLimitsRemainEnforced() {
        for (String text : List.of(" \n", ("x".repeat(900) + "\n").repeat(10))) {
            var e = AiBlocksOutputTest.extraction(text, "LINES");
            var s = AiBlocksOutputTest.all(e);
            assertRejected(AiBlocksOutputTest.output(s, ""), "stop", e, s,
                    text.isBlank() ? EMPTY_EXCERPT : EXCERPT_LIMIT);
        }
    }
    @Test
    void excessiveSpansAreRejectedByExistingSourceValidator() {
        String text = "x\n".repeat(101);
        var segments = new ArrayList<Segment>();
        var locator = new Locator("LINES", "TEST lines", 1L, 1L, null, null, null, null, null, null, null);
        for (int i = 0; i < 101; i++) {
            segments.add(new Segment((long) i, 2L * i, 2L * i + 2, locator));
        }
        var e = new Extraction("TEST", "1", "DURI-IMPORT-TEXT-1", text, AiCanonical.textHash(text), segments, List.of(),
                null, false);
        var s = AiBlocksOutputTest.all(e);
        assertRejected(AiBlocksOutputTest.output(s, ""), "stop", e, s, SOURCE_RECONSTRUCTION);
    }
    @Test
    void longMixedLocatorIsRejected() {
        var a = new Locator("TEST_A", "a".repeat(300), null, null, null, null, null, null, null, null, null);
        var b = new Locator("TEST_B", "b".repeat(300), null, null, null, null, null, null, null, null, null);
        var e = new Extraction("TEST", "1", "DURI-IMPORT-TEXT-1", "a\nb\n", AiCanonical.textHash("a\nb\n"),
                List.of(new Segment(0L, 0L, 2L, a), new Segment(1L, 2L, 4L, b)), List.of(), null, false);
        var s = AiBlocksOutputTest.all(e);
        assertRejected(AiBlocksOutputTest.output(s, ""), "stop", e, s, LOCATOR_LIMIT);
    }
    @Test
    void acceptedResultStillReconstructsOnlySourceAndNullTaxonomy() {
        var r = AiOutput.validate(output(item()), "stop", SOURCE, SELECTED);
        var suggestion = r.suggestions().get(0);
        assertEquals(SOURCE.text().strip(), suggestion.content());
        assertEquals(suggestion.content(), suggestion.originalExcerpt());
        assertEquals("EXACT_SPAN", suggestion.locatorStatus());
        assertNull(suggestion.topic());
        assertTrue(suggestion.reviewFlags().containsAll(List.of("TOPIC_UNCERTAIN", "STAGE_UNCERTAIN")));
    }
}
