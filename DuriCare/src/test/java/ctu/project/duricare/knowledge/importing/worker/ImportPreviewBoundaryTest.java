package ctu.project.duricare.knowledge.importing.worker;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.web.MockHttpServletRequest;

import ctu.project.duricare.knowledge.importing.config.ImportPrivateRoot;
import ctu.project.duricare.knowledge.importing.controller.ImportMultipart;
import ctu.project.duricare.knowledge.importing.dto.ImportDtos;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportChunking;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportPreviewBoundaryTest {
    @TempDir
    Path temp;
    private ImportPrivateRoot root() {
        return new ImportPrivateRoot(temp.resolve("private"), Path.of("unused-app"));
    }
    private MockHttpServletRequest request(String name, String content) {
        var r = new MockHttpServletRequest() {
            @Override
            public long getContentLengthLong() {
                return -1;
            }
        };
        r.setContentType("multipart/form-data; boundary=TEST_BOUNDARY");
        r.setContent(("--TEST_BOUNDARY\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + name
                + "\"\r\nContent-Type: text/plain\r\n\r\n" + content + "\r\n--TEST_BOUNDARY--\r\n")
                .getBytes(StandardCharsets.UTF_8));
        return r;
    }
    @Test
    void utf8FilenameAndActualBytesWithUnknownLength() throws Exception {
        try (var root = root(); var task = root.create()) {
            var upload = ImportMultipart.read(request("Tài liệu.txt", "Độ ẩm < 30%"), task, null);
            assertEquals("Tài liệu.txt", upload.file().displayName());
            assertEquals("Độ ẩm < 30%", Files.readString(task.input()));
            assertEquals(ImportPolicy.sha(Files.readAllBytes(task.input())), upload.file().sha256());
        }
    }
    @Test
    void boundaryPrefixInsideFileNotSilentlyTruncated() throws Exception {
        String text = "one\r\n--TEST_BOUNDARY--not-a-boundary\r\ntwo";
        try (var root = root(); var task = root.create()) {
            ImportMultipart.read(request("a.txt", text), task, null);
            assertEquals(text, Files.readString(task.input()));
        }
    }
    @Test
    void secondPartAndTextFieldRefused() throws Exception {
        var r = request("a.txt", "one\r\n--TEST_BOUNDARY\r\nContent-Disposition: form-data; name=\"other\"\r\n\r\ntwo");
        try (var root = root(); var task = root.create()) {
            assertEquals("multiple_files",
                    assertThrows(ImportFailure.class, () -> ImportMultipart.read(r, task, null)).code());
            assertEquals(0, Files.size(task.input()));
        }
    }
    @Test
    void fileAndRequestBytesActuallyBounded() throws Exception {
        try (var root = root(); var task = root.create()) {
            assertEquals("file_too_large", assertThrows(ImportFailure.class,
                    () -> ImportMultipart.read(request("a.txt", "A".repeat(ImportPolicy.FILE_BYTES + 1)), task, null))
                    .code());
            assertEquals("request_too_large", assertThrows(ImportFailure.class, () -> ImportMultipart
                    .read(request("a.txt", "A".repeat(ImportPolicy.REQUEST_BYTES + 1)), task, null)).code());
        }
    }
    @Test
    void emptyAndTraversalRefused() throws Exception {
        try (var root = root(); var task = root.create()) {
            assertEquals("empty_file",
                    assertThrows(ImportFailure.class, () -> ImportMultipart.read(request("a.txt", ""), task, null))
                            .code());
            assertEquals("unsafe_filename", assertThrows(ImportFailure.class,
                    () -> ImportMultipart.read(request("../a.txt", "text"), task, null)).code());
        }
    }
    @Test
    void extendedUtf8FilenamePreservesLiteralPlus() throws Exception {
        var r = request("fallback.txt", "text");
        String body = new String(r.getContentAsByteArray(), StandardCharsets.UTF_8).replace("filename=\"fallback.txt\"",
                "filename=\"fallback.txt\"; filename*=UTF-8''T%C3%A0i+li%E1%BB%87u.txt");
        r.setContent(body.getBytes(StandardCharsets.UTF_8));
        try (var root = root(); var task = root.create()) {
            assertEquals("Tài+liệu.txt", ImportMultipart.read(r, task, null).file().displayName());
        }
    }
    private ImportDtos.Extraction text(String content) throws Exception {
        Path p = temp.resolve("synthetic.txt");
        Files.writeString(p, content);
        return ImportTextExtractor.extract(p, ImportPolicy.Format.TXT);
    }
    @Test
    void proposalDeterministicNoTopicStageOrAuthority() throws Exception {
        var extraction = text("Điều kiện < 30%; sau 2 giờ.\nKhông tự động tưới.\n");
        var a = ImportChunking.propose(extraction);
        assertEquals(a, ImportChunking.propose(extraction));
        assertEquals("PROPOSED", a.status());
        assertNull(a.chunks().get(0).topic());
        assertNull(a.chunks().get(0).stage());
        assertEquals("lines1-2", a.chunks().get(0).locator());
        assertEquals(0, ImportChunking.omitted(extraction,
                a.chunks().stream().map(ImportDtos.ProposedChunk::selectedSpans).toList()));
    }
    @Test
    void oversizedIndivisibleConditionRequiresManualFullPreview() throws Exception {
        var extraction = text("A".repeat(8001));
        var result = ImportChunking.propose(extraction);
        assertEquals("MANUAL_REQUIRED", result.status());
        assertTrue(result.chunks().isEmpty());
        assertEquals(8001, extraction.text().length());
        assertEquals("PROPOSED", ImportChunking.propose(text("A".repeat(8000) + "\n")).status());
    }
    @Test
    void neverCutsSurrogatePairOrAcceptsOverlappingSpans() throws Exception {
        var extraction = text("🌱".repeat(4000));
        assertEquals("PROPOSED", ImportChunking.propose(extraction).status());
        assertThrows(ImportFailure.class,
                () -> ImportChunking.validateSpans(extraction, List.of(new ImportDtos.Span(0L, 0L, 1L))));
        assertThrows(ImportFailure.class, () -> ImportChunking.validateSpans(extraction,
                List.of(new ImportDtos.Span(0L, 0L, 2L), new ImportDtos.Span(0L, 0L, 2L))));
    }
    @Test
    void moreThanTwentyWholeAtomsIsManualNotPartial() {
        var body = new StringBuilder();
        var segments = new ArrayList<ImportDtos.Segment>();
        for (int i = 0; i < 21; i++) {
            if (i > 0) {
                body.append('\n');
            }
            int start = body.length();
            body.append("A".repeat(4000));
            segments.add(
                    ImportTextExtractor.segment(i, start, body.length(), ImportTextExtractor.locator("DOCX_PARAGRAPH",
                            "paragraph" + (i + 1), null, null, null, null, (long) i + 1, null, null, null, null)));
        }
        var extraction = ImportTextExtractor.result("JDK-DOCX", "TEST", body.toString(), segments, List.of(), null, 21,
                0, 0, 0, 0);
        var value = ImportChunking.propose(extraction);
        assertEquals("MANUAL_REQUIRED", value.status());
        assertTrue(value.chunks().isEmpty());
        assertEquals(body.toString(), extraction.text());
    }
    @Test
    void newlineHeavyPreviewHasBoundedChunkingWork() throws Exception {
        var extraction = text("A" + "\n".repeat(119999));
        assertTimeoutPreemptively(Duration.ofSeconds(4), () -> {
            var result = ImportChunking.propose(extraction);
            assertFalse(result.chunks().isEmpty());
        });
    }
}
