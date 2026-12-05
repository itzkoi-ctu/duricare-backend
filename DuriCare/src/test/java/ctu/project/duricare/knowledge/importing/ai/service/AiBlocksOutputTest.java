package ctu.project.duricare.knowledge.importing.ai.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import ctu.project.duricare.knowledge.importing.ai.dto.AiBlocks;
import ctu.project.duricare.knowledge.importing.ai.dto.AiOutput;
import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.service.ImportChunking;

import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Extraction;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Locator;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Segment;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AiBlocksOutputTest {
    static final Instant EXP = Instant.parse("2026-12-03T12:00:00Z");
    static Extraction extraction(String text, String kind) {
        var locator = new Locator(kind, kind.equals("PDF_PAGE") ? "page1" : "lines1-2", 1L, 2L,
                kind.equals("PDF_PAGE") ? 1L : null, kind.equals("PDF_PAGE") ? 1L : null, 0L, 0L, 0L, 0L, null);
        return new Extraction("TEST", "1", "DURI-IMPORT-TEXT-1", text, AiCanonical.textHash(text),
                List.of(new Segment(0L, 0L, (long) text.length(), locator)), List.of("PDF_READING_ORDER_REVIEW"), null,
                false);
    }
    static AiBlocks.Selected all(Extraction e) {
        var map = AiBlocks.build(e, EXP);
        return AiBlocks.select(map,
                new AiBlocks.Selection(map.blocks().get(0).id(), map.blocks().get(map.blocks().size() - 1).id()));
    }
    static byte[] output(AiBlocks.Selected s, String extra) {
        return ("{\"schemaVersion\":\"KIA-OUTPUT-1\",\"outcome\":\"SUGGESTIONS\",\"suggestions\":[{\"firstBlockId\":\""
                + s.range().firstBlockId() + "\",\"lastBlockId\":\"" + s.range().lastBlockId()
                + "\",\"title\":\"Điều kiện tưới\",\"topic\":null,\"stage\":null,\"rationale\":\"Giữ nguyên điều kiện\",\"reviewFlags\":[]"
                + extra + "}]}").getBytes(StandardCharsets.UTF_8);
    }
    @Test
    void mapDeterministicAndIdentityIncludesLocatorAndUnicode() {
        var e = extraction("Nếu đất khô 🌱\nChỉ tưới khi có căn cứ.\n", "LINES");
        assertEquals(AiBlocks.build(e, EXP), AiBlocks.build(e, EXP));
        assertNotEquals(AiBlocks.build(e, EXP).extractionIdentityHash(),
                AiBlocks.build(extraction(e.text(), "PDF_PAGE"), EXP).extractionIdentityHash());
        var selected = all(e);
        assertEquals(e.text().length(), selected.utf16());
        assertEquals(e.text().strip(), ImportChunking.content(e,
                AiBlocks.spans(e, selected.blocks(), selected.range().firstBlockId(), selected.range().lastBlockId())));
    }
    @Test
    void completeLinesNotSurrogatesAndLongAtomsNotTruncated() {
        var e = extraction("a".repeat(998) + "🌱\n" + "b".repeat(1100) + "\nend", "LINES");
        var m = AiBlocks.build(e, EXP);
        assertEquals(3, m.blocks().size());
        assertEquals(1001, m.blocks().get(0).end());
        assertTrue(m.blocks().stream().allMatch(AiBlocks.Block::selectable));
        assertEquals(e.text(),
                m.blocks().stream().map(b -> e.text().substring(b.start(), b.end())).reduce("", String::concat));
    }
    @Test
    void oversizedAtomicLineAndDocxCellsRemainManual() {
        for (var e : List.of(extraction("x".repeat(8001), "LINES"), extraction("N 20 mg/kg", "DOCX_CELL"))) {
            var m = AiBlocks.build(e, EXP);
            assertFalse(m.blocks().get(0).selectable());
            assertThrows(AiFailure.class, () -> all(e));
        }
    }
    @Test
    void rangeCannotSkipReverseOrExceedSelectionBudget() {
        var e = extraction(("a".repeat(900) + "\n").repeat(20), "LINES");
        var m = AiBlocks.build(e, EXP);
        assertEquals(413, assertThrows(AiFailure.class, () -> all(e)).status());
        assertThrows(AiFailure.class,
                () -> AiBlocks.select(m, new AiBlocks.Selection(m.blocks().get(1).id(), m.blocks().get(0).id())));
    }
    @Test
    void serverReconstructsVerbatimAndNullTaxonomyRequiresReview() {
        var e = extraction("Chỉ tưới 1–2 giờ nếu đất khô.\nKhông tưới nếu ngập.\n", "PDF_PAGE");
        var s = all(e);
        var r = AiOutput.validate(output(s, ""), "stop", e, s);
        var x = r.suggestions().get(0);
        assertEquals(e.text().strip(), x.originalExcerpt());
        assertEquals(x.originalExcerpt(), x.content());
        assertEquals("page1", x.locator());
        assertEquals("EXACT_SPAN", x.locatorStatus());
        assertTrue(x.reviewFlags().containsAll(List.of("TOPIC_UNCERTAIN", "STAGE_UNCERTAIN", "EXTRACTION_REVIEW")));
        assertEquals(e.warnings(), r.warnings());
    }
    @Test
    void modelWrittenExcerptUnknownFieldBlankAndBadFinishRejectEntireOutput() {
        var e = extraction("Điều kiện thật", "LINES");
        var s = all(e);
        assertThrows(AiFailure.class, () -> AiOutput.validate(output(s, ",\"originalExcerpt\":\"bịa\""), "stop", e, s));
        assertThrows(AiFailure.class, () -> AiOutput.validate(output(s, ""), "length", e, s));
        assertThrows(AiFailure.class, () -> AiOutput.validate("   ".getBytes(StandardCharsets.UTF_8), "stop", e, s));
        assertThrows(AiFailure.class, () -> AiOutput.validate(output(s, "").clone(), "tool_calls", e, s));
    }
    @Test
    void noSuggestionsIsSuccessfulEmptyNotFabricatedGeneral() {
        var e = extraction("Tài liệu không liên quan", "LINES");
        var s = all(e);
        var r = AiOutput
                .validate("{\"schemaVersion\":\"KIA-OUTPUT-1\",\"outcome\":\"NO_SUGGESTIONS\",\"suggestions\":[]}"
                        .getBytes(StandardCharsets.UTF_8), "stop", e, s);
        assertTrue(r.suggestions().isEmpty());
    }
    @Test
    void taxonomyUnknownAndOverlappingOrUnknownRangeReject() {
        var e = extraction("Căn cứ", "LINES");
        var s = all(e);
        String v = new String(output(s, ""), StandardCharsets.UTF_8);
        assertThrows(AiFailure.class,
                () -> AiOutput.validate(
                        v.replace("\"topic\":null", "\"topic\":\"OTHER\"").getBytes(StandardCharsets.UTF_8), "stop", e,
                        s));
        assertThrows(AiFailure.class, () -> AiOutput.validate(
                v.replace(s.range().firstBlockId(), "b999999-0000000000000000").getBytes(StandardCharsets.UTF_8),
                "stop", e, s));
    }
    @Test
    void resultDigestBindsReturnedModelAndExplicitUnknownIdentity() {
        var value = Map.of("suggestions", List.of());
        assertNotEquals(AiPolicy.resultHash(value, "model-A"), AiPolicy.resultHash(value, "model-B"));
        assertNotEquals(AiPolicy.resultHash(value, null), AiPolicy.resultHash(value, "model-A"));
        var provider = new LinkedHashMap<String, Object>();
        provider.put("name", "DEEPSEEK");
        provider.put("requestedModel", AiPolicy.MODEL);
        provider.put("returnedModel", null);
        assertEquals(AiCanonical.hash("RESULT", Map.of("provider", provider, "result", value)),
                AiPolicy.resultHash(value, null));
    }
}
