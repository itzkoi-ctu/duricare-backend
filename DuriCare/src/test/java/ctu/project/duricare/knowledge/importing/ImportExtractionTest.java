package ctu.project.duricare.knowledge.importing;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionJavaScript;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import ctu.project.duricare.knowledge.importing.dto.ImportDtos;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;
import ctu.project.duricare.knowledge.importing.worker.ImportDocxExtractor;
import ctu.project.duricare.knowledge.importing.worker.ImportPdfExtractor;
import ctu.project.duricare.knowledge.importing.worker.ImportTextExtractor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportExtractionTest {
    static final Path FIXTURES = Path.of("docs/knowledge-import-001/c0-v2/fixtures");
    @TempDir
    static Path fontCache;
    @TempDir
    Path temp;
    private static String previousCache;
    @BeforeAll
    static void isolatedFonts() {
        previousCache = System.getProperty("pdfbox.fontcache");
        System.setProperty("pdfbox.fontcache", fontCache.toString());
    }
    @AfterAll
    static void restoreFonts() {
        if (previousCache == null) {
            System.clearProperty("pdfbox.fontcache");
        } else {
            System.setProperty("pdfbox.fontcache", previousCache);
        }
    }
    private ImportDtos.Extraction extract(Path p, String filename) throws Exception {
        var f = ImportPolicy.format(filename, null);
        try (var in = Files.newInputStream(p)) {
            ImportPolicy.signature(f, in.readNBytes(8));
        }
        return switch (f) {
            case TXT, MD -> ImportTextExtractor.extract(p, f);
            case PDF -> ImportPdfExtractor.extract(p);
            case DOCX -> ImportDocxExtractor.extract(p);
        };
    }
    @TestFactory
    Stream<DynamicTest> approvedSyntheticFixtures() throws Exception {
        var m = ImportJson.JSON
                .readTree(Files.readAllBytes(Path.of("docs/knowledge-import-001/c0-v2/FIXTURE-MANIFEST.json")));
        List<DynamicTest> cases = new ArrayList<>();
        for (var r : m.get("files")) {
            String name = r.get("path").asString(), expected = r.get("expected").asString();
            cases.add(DynamicTest.dynamicTest(name + " => " + expected, () -> {
                Path p = FIXTURES.resolve(name);
                assertEquals(r.get("sha256").asString(), ImportPolicy.sha(Files.readAllBytes(p)));
                if (expected.startsWith("READY")) {
                    var value = extract(p, name);
                    assertFalse(value.text().isBlank());
                    assertFalse(value.truncated());
                    assertEquals(ImportPolicy.sha(value.text()), value.textSha256());
                    assertFalse(value.segments().isEmpty());
                    if (expected.contains("EXTERNAL_LINK_IGNORED")) {
                        assertTrue(value.warnings().contains("EXTERNAL_LINK_IGNORED"));
                    }
                    if (expected.contains("TRACKED_CHANGES_VIEW")) {
                        assertTrue(value.warnings().contains("TRACKED_CHANGES_VIEW"));
                    }
                } else {
                    int status = Integer.parseInt(expected.substring(0, 3));
                    assertEquals(status, assertThrows(ImportFailure.class, () -> extract(p, name)).status());
                }
            }));
        }
        return cases.stream();
    }
    @Test
    void vietnameseAndBomProduceSameNormalizedHash() throws Exception {
        var normal = extract(FIXTURES.resolve("vietnamese.txt"), "vietnamese.txt");
        var bom = extract(FIXTURES.resolve("bom-crlf.txt"), "bom-crlf.txt");
        assertEquals(normal.text(), bom.text());
        assertEquals(normal.textSha256(), bom.textSha256());
        assertTrue(normal.text().contains("độ ẩm < 30%"));
    }
    @Test
    void markdownNeverRendersOrFetchesAndFenceHeadingNotInvented() throws Exception {
        var value = extract(FIXTURES.resolve("headings.md"), "headings.md");
        assertEquals(Files.readString(FIXTURES.resolve("headings.md")), value.text());
        assertEquals(2, value.segments().size());
        assertTrue(value.text().contains("<img src="));
        assertTrue(value.segments().stream().noneMatch(x -> "Không là heading".equals(x.locator().heading())));
    }
    @Test
    void pdfPageLocatorsAndReadingOrderWarning() throws Exception {
        var value = extract(FIXTURES.resolve("two-pages.pdf"), "two-pages.pdf");
        assertEquals(2L, value.counters().pages());
        assertEquals(2, value.segments().size());
        assertEquals(1L, value.segments().get(0).locator().pageStart());
        assertEquals(2L, value.segments().get(1).locator().pageEnd());
        assertTrue(value.warnings().contains("PDF_READING_ORDER_REVIEW"));
    }
    @Test
    void emptyPasswordEncryptionRejectedBeforeDecryption() throws Exception {
        Path p = temp.resolve("encrypted-empty.pdf");
        try (var document = new PDDocument()) {
            document.addPage(new PDPage());
            document.protect(new StandardProtectionPolicy("TEST_OWNER", "", new AccessPermission()));
            document.save(p.toFile());
        }
        assertEquals("pdf_encrypted",
                assertThrows(ImportFailure.class, () -> extract(p, "encrypted-empty.pdf")).code());
    }
    @Test
    void page101RefusedAndJavascriptNeverExecuted() throws Exception {
        Path large = temp.resolve("large.pdf");
        try (var d = new PDDocument()) {
            for (int i = 0; i < 101; i++) {
                d.addPage(new PDPage());
            }
            d.save(large.toFile());
        }
        assertEquals("page_limit", assertThrows(ImportFailure.class, () -> extract(large, "large.pdf")).code());
        Path active = temp.resolve("active.pdf");
        try (var d = new PDDocument()) {
            d.addPage(new PDPage());
            d.getDocumentCatalog().setOpenAction(new PDActionJavaScript("throw 'TEST_NEVER_EXECUTE'"));
            d.save(active.toFile());
        }
        assertEquals("unsafe_document", assertThrows(ImportFailure.class, () -> extract(active, "active.pdf")).code());
    }
    @Test
    void docxVisibleOrderCellsAndTrackedChanges() throws Exception {
        var table = extract(FIXTURES.resolve("paragraph-table.docx"), "table.docx");
        assertTrue(table.text().contains("Điều kiện\t30%"));
        assertEquals(1L, table.counters().tables());
        assertEquals(2L, table.counters().cells());
        assertTrue(table.segments().stream().anyMatch(s -> "DOCX_CELL".equals(s.locator().kind())));
        var tracked = extract(FIXTURES.resolve("tracked.docx"), "tracked.docx");
        assertTrue(tracked.text().contains("Hiện tại"));
        assertFalse(tracked.text().contains("Đã xóa"));
    }
    @Test
    void simplePkTextNotMisclassifiedAndSingleBomOnly() throws Exception {
        Path p = temp.resolve("plain.txt");
        Files.writeString(p, "PK là chữ bình thường\n");
        assertTrue(extract(p, "plain.txt").text().startsWith("PK"));
        Files.writeString(p, "\ufeff\ufefftext");
        assertEquals("\ufefftext", extract(p, "plain.txt").text());
    }
    @Test
    void overTextLimitFailsInsteadOfPartialPreview() throws Exception {
        Path p = temp.resolve("long.txt");
        Files.writeString(p, "A".repeat(120001));
        assertEquals("extracted_text_limit", assertThrows(ImportFailure.class, () -> extract(p, "long.txt")).code());
    }
    @Test
    void pdfNoTextIsDistinctFromCorruptAndEncrypted() throws Exception {
        assertEquals("pdf_no_text",
                assertThrows(ImportFailure.class, () -> extract(FIXTURES.resolve("image-only.pdf"), "scan.pdf"))
                        .code());
        assertEquals("pdf_corrupt",
                assertThrows(ImportFailure.class, () -> extract(FIXTURES.resolve("corrupt.pdf"), "corrupt.pdf"))
                        .code());
        assertEquals("pdf_encrypted",
                assertThrows(ImportFailure.class, () -> extract(FIXTURES.resolve("encrypted.pdf"), "encrypted.pdf"))
                        .code());
    }
    @Test
    void page100SucceedsWithoutInventingTextOnBlankPages() throws Exception {
        Path path = temp.resolve("exactly100.pdf");
        try (var d = new PDDocument()) {
            for (int i = 0; i < 100; i++) {
                d.addPage(new PDPage());
            }
            try (var stream = new PDPageContentStream(d, d.getPage(99))) {
                stream.beginText();
                stream.setFont(new PDType1Font(FontName.HELVETICA), 12);
                stream.newLineAtOffset(20, 700);
                stream.showText("TEST last page");
                stream.endText();
            }
            d.save(path.toFile());
        }
        var result = extract(path, "exactly100.pdf");
        assertEquals(100L, result.counters().pages());
        assertTrue(result.text().contains("TEST last page"));
        assertEquals(100L, result.segments().get(result.segments().size() - 1).locator().pageEnd());
        assertFalse(result.truncated());
    }
}
