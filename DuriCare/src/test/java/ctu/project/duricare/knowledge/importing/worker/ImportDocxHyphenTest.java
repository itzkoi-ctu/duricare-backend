package ctu.project.duricare.knowledge.importing.worker;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ctu.project.duricare.knowledge.importing.dto.ImportDtos;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportChunking;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;

import static ctu.project.duricare.knowledge.importing.worker.ImportDocxHyphenFixture.RANGE;
import static ctu.project.duricare.knowledge.importing.worker.ImportDocxHyphenFixture.RUN;
import static ctu.project.duricare.knowledge.importing.worker.ImportDocxHyphenFixture.write;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportDocxHyphenTest {
    @TempDir
    Path temp;
    private ImportDtos.Extraction extract(String body) throws Exception {
        return ImportDocxExtractor.extract(write(temp.resolve("synthetic.docx"), body));
    }
    private void complete(ImportDtos.Extraction e) {
        assertFalse(e.truncated());
        assertEquals(ImportPolicy.sha(e.text()), e.textSha256());
        assertEquals((long) e.text().length(), e.counters().utf16Units());
        assertEquals((long) e.text().getBytes(StandardCharsets.UTF_8).length, e.counters().utf8Bytes());
        for (var s : e.segments()) {
            assertFalse(e.text().substring(s.start().intValue(), s.end().intValue()).isEmpty());
        }
    }
    @Test
    void paragraphPreservesRangeAndProposal() throws Exception {
        var e = extract("<w:p>" + RUN + "</w:p>");
        assertEquals(RANGE, e.text());
        complete(e);
        assertEquals("DOCX_PARAGRAPH", e.segments().get(0).locator().kind());
        var proposal = ImportChunking.propose(e);
        assertEquals("PROPOSED", proposal.status());
        assertEquals(RANGE, proposal.chunks().get(0).content());
        assertEquals(RANGE, proposal.chunks().get(0).originalExcerpt());
    }
    @Test
    void tableCellsKeepHyphenOffsetsAndLocators() throws Exception {
        var e = extract("<w:tbl><w:tr><w:tc><w:p>" + RUN
                + "</w:p></w:tc><w:tc><w:p><w:r><w:t>3</w:t><w:noBreakHyphen/><w:t>4 ngày</w:t></w:r></w:p></w:tc></w:tr></w:tbl>");
        assertEquals(RANGE + "\t3\u20114 ngày", e.text());
        complete(e);
        assertEquals(2L, e.counters().cells());
        assertEquals(2, e.segments().size());
        for (int i = 0; i < 2; i++) {
            var s = e.segments().get(i);
            assertEquals("DOCX_CELL", s.locator().kind());
            assertEquals((long) i + 1, s.locator().cell());
            assertEquals(1L, s.locator().row());
            assertEquals(1L, s.locator().table());
        }
    }
    @Test
    void currentViewExcludesDeletionAndIncludesInsertion() throws Exception {
        var e = extract("<w:p><w:del>" + RUN + "<w:r><w:noBreakHyphen/></w:r></w:del><w:ins>" + RUN + "</w:ins></w:p>");
        assertEquals(RANGE, e.text());
        assertTrue(e.warnings().contains("TRACKED_CHANGES_VIEW"));
        complete(e);
    }
    @Test
    void omittedDrawingDoesNotLeakHyphen() throws Exception {
        var e = extract("<w:p><w:r><w:drawing><w:noBreakHyphen/><w:t>OMITTED</w:t></w:drawing></w:r>" + RUN + "</w:p>");
        assertEquals(RANGE, e.text());
        assertTrue(e.warnings().contains("DRAWING_TEXT_OMITTED"));
        complete(e);
    }
    @Test
    void otherNamespaceCannotInjectHyphen() throws Exception {
        var e = extract("<w:p><w:r><w:t>12 giờ</w:t><x:noBreakHyphen xmlns:x=\"urn:test\"/></w:r></w:p>");
        assertEquals("12 giờ", e.text());
        complete(e);
    }
    @Test
    void exactVisibleUnitLimitAccepted() throws Exception {
        var e = extract("<w:p><w:r>" + "<w:noBreakHyphen/>".repeat(120000) + "</w:r></w:p>");
        assertEquals("\u2011".repeat(120000), e.text());
        complete(e);
    }
    @Test
    void excessVisibleHyphensRejectedWithoutPartialPreview() throws Exception {
        var failure = assertThrows(ImportFailure.class,
                () -> extract("<w:p><w:r>" + "<w:noBreakHyphen/>".repeat(120001) + "</w:r></w:p>"));
        assertEquals(413, failure.status());
        assertEquals("extracted_text_limit", failure.code());
    }
    @Test
    void deletedHyphensDoNotConsumeVisibleBudget() throws Exception {
        var e = extract("<w:p><w:del><w:r>" + "<w:noBreakHyphen/>".repeat(120001) + "</w:r></w:del>" + RUN + "</w:p>");
        assertEquals(RANGE, e.text());
        complete(e);
    }
}
