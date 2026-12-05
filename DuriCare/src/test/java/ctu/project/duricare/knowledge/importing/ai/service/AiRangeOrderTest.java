package ctu.project.duricare.knowledge.importing.ai.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import ctu.project.duricare.knowledge.importing.ai.dto.AiBlocks;
import ctu.project.duricare.knowledge.importing.ai.dto.AiOutput;
import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AiRangeOrderTest {
    static Map<String, Object> range(AiBlocks.Selected s, int lo, int hi, String rationale) {
        var item = new LinkedHashMap<String, Object>();
        item.put("firstBlockId", s.blocks().get(lo).id());
        item.put("lastBlockId", s.blocks().get(hi).id());
        item.put("title", "TEST source range");
        item.put("topic", null);
        item.put("stage", null);
        item.put("rationale", rationale);
        item.put("reviewFlags", List.of());
        return item;
    }
    static byte[] output(List<Map<String, Object>> items) {
        return AiCanonical
                .bytes(Map.of("schemaVersion", "KIA-OUTPUT-1", "outcome", "SUGGESTIONS", "suggestions", items));
    }
    @ParameterizedTest
    @CsvSource({"0,0,1,1,true", "0,1,2,3,true", "0,0,3,5,true", "1,2,3,5,true", "0,3,4,5,true", "0,4,5,5,true",
            "0,1,1,2,false", "0,2,1,3,false", "0,2,0,2,false", "3,4,0,1,false", "2,1,3,4,false", "0,1,4,3,false",
            "0,5,2,2,false", "0,0,0,0,false"})
    void orderedDisjointInclusiveRangesRemainTheAcceptanceContract(int a, int b, int c, int d, boolean accepted) {
        var e = AiBlocksOutputTest.extraction(("TEST " + "x".repeat(895) + "\n").repeat(6), "LINES");
        var s = AiBlocksOutputTest.all(e);
        assertEquals(6, s.blocks().size());
        var body = output(List.of(range(s, a, b, "TEST first"), range(s, c, d, "TEST second")));
        if (accepted) {
            var result = AiOutput.validate(body, "stop", e, s);
            assertEquals(2, result.suggestions().size());
            assertEquals(e.text().substring(s.blocks().get(a).start(), s.blocks().get(b).end()).strip(),
                    result.suggestions().get(0).content());
            assertEquals(e.text().substring(s.blocks().get(c).start(), s.blocks().get(d).end()).strip(),
                    result.suggestions().get(1).content());
        } else {
            var failure = assertThrows(AiFailure.class, () -> AiOutput.validate(body, "stop", e, s));
            assertEquals("invalid_output", failure.code());
            assertEquals(AiFailure.Diagnostic.BLOCK_RANGE_ORDER, failure.diagnostic());
        }
    }
    @Test
    void twoIdeasSharingOneBlockCanBeKeptTogetherButNotDuplicated() {
        var e = AiBlocksOutputTest.extraction("TEST conditions and exception share an indivisible source block.",
                "LINES");
        var s = AiBlocksOutputTest.all(e);
        var item = range(s, 0, 0, "TEST combined context");
        var result = AiOutput.validate(output(List.of(item)), "stop", e, s);
        assertEquals(e.text(), result.suggestions().get(0).content());
        assertNull(result.suggestions().get(0).topic());
        assertEquals(AiFailure.Diagnostic.BLOCK_RANGE_ORDER,
                assertThrows(AiFailure.class, () -> AiOutput.validate(output(List.of(item, item)), "stop", e, s))
                        .diagnostic());
    }
}
