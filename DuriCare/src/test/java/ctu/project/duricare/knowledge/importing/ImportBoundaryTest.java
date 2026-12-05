package ctu.project.duricare.knowledge.importing;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ctu.project.duricare.knowledge.importing.config.ImportPrivateRoot;
import ctu.project.duricare.knowledge.importing.dto.ImportDtos;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportBoundaryTest {
    @TempDir
    Path temp;
    @Test
    void utf8BomAndAccentsAndNumbersPreserved() {
        String value = "Độ ẩm < 30%; sau 2 giờ.\r\n";
        assertEquals("Độ ẩm < 30%; sau 2 giờ.\n",
                ImportPolicy.utf8(("\ufeff" + value).getBytes(StandardCharsets.UTF_8)));
    }
    @Test
    void invalidUtf8NeverReplaced() {
        assertEquals("invalid_utf8",
                assertThrows(ImportFailure.class, () -> ImportPolicy.utf8(new byte[]{(byte) 0xc3, 0x28})).code());
    }
    @Test
    void nulBinaryRejected() {
        assertEquals(415, assertThrows(ImportFailure.class, () -> ImportPolicy.utf8(new byte[]{0, 1})).status());
    }
    @Test
    void streamedUnknownLengthBoundary() throws Exception {
        var out = new ByteArrayOutputStream();
        assertEquals(8, ImportPolicy.copy(new ByteArrayInputStream(new byte[8]), out, 8, "file_too_large"));
        assertEquals("file_too_large", assertThrows(ImportFailure.class, () -> ImportPolicy
                .copy(new ByteArrayInputStream(new byte[9]), new ByteArrayOutputStream(), 8, "file_too_large")).code());
    }
    @Test
    void nameNeverBecomesPath() {
        for (String bad : List.of("../a.txt", "C:\\fake\\a.txt", "/etc/a.txt", "..", "a\u0000.txt")) {
            assertThrows(ImportFailure.class, () -> ImportPolicy.filename(bad));
        }
        assertEquals("Tài liệu.txt", ImportPolicy.filename("Tài liệu.txt"));
    }
    @Test
    void signaturesOverrideLabels() {
        assertThrows(ImportFailure.class,
                () -> ImportPolicy.signature(ImportPolicy.Format.TXT, "%PDF-1.4".getBytes(StandardCharsets.US_ASCII)));
        assertThrows(ImportFailure.class, () -> ImportPolicy.format("a.pdf", "text/plain"));
        assertEquals(ImportPolicy.Format.MD, ImportPolicy.format("a.MD", "text/plain"));
    }
    @Test
    void surrogateAndTextBounds() {
        assertThrows(ImportFailure.class, () -> ImportPolicy.validUnicode("a\ud800"));
        assertThrows(ImportFailure.class, () -> ImportPolicy.textLimit("a".repeat(120001)));
        ImportPolicy.textLimit("🌱".repeat(60000));
    }
    @Test
    void privateRootGeneratedPathsAndCleanupAndExclusiveOwner() throws Exception {
        Path root = temp.resolve("private");
        try (var owned = new ImportPrivateRoot(root, Path.of("unused-app-root"))) {
            var first = owned.create();
            var second = owned.create();
            assertNotEquals(first.directory(), second.directory());
            Files.writeString(first.input(), "TEST synthetic private text");
            assertThrows(ImportFailure.class, () -> new ImportPrivateRoot(root, Path.of("unused-app-root")));
            first.close();
            second.close();
            assertFalse(Files.exists(first.directory()));
            assertTrue(Files.exists(root.resolve(".knowledge-import-root-id")));
        }
        try (var reopened = new ImportPrivateRoot(root, Path.of("unused-app-root"))) {
            reopened.requireHealthy();
        }
    }
    @Test
    void rootInsideApplicationAndRelativeRejected() {
        assertThrows(ImportFailure.class, () -> new ImportPrivateRoot(Path.of("relative"), temp));
        assertThrows(ImportFailure.class, () -> new ImportPrivateRoot(temp.resolve("app-private"), temp));
    }
    @Test
    void canonicalImportShortEscapesAndNoNfc() {
        assertEquals("\"x\\n\\t\\u0001đ\"", ImportJson.encode("x\n\t\u0001đ"));
        assertNotEquals(ImportJson.digest("DURI-IMPORT-METADATA-1", "é"),
                ImportJson.digest("DURI-IMPORT-METADATA-1", "e\u0301"));
    }
    @Test
    void canonicalMatchesApprovedRequestVector() throws Exception {
        var examples = ImportJson.JSON
                .readTree(Files.readAllBytes(Path.of("docs/knowledge-import-001/c0-v2/examples.json")));
        var request = examples.get("examples").findValues("name");
        ImportDtos.ConfirmRequest confirm = null;
        for (var e : examples.get("examples")) {
            if (e.get("name").asString().equals("confirm-request")) {
                confirm = ImportJson.JSON.treeToValue(e.get("value"), ImportDtos.ConfirmRequest.class);
            }
        }
        assertNotNull(confirm);
        assertFalse(request.isEmpty());
        assertEquals(examples.get("digestExamples").get("requestSha256").asString(),
                ImportJson.requestDigest(UUID.fromString("00000000-0000-4000-8000-000000000003"), 1001, confirm));
    }
    @Test
    void strictMapperRejectsCoercionDuplicatesAndUnknown() {
        for (String json : List.of("{\"segmentId\":\"0\",\"start\":0,\"end\":1}",
                "{\"segmentId\":0,\"start\":0,\"end\":1,\"end\":2}",
                "{\"segmentId\":0,\"start\":0,\"end\":1,\"extra\":1}", "{\"segmentId\":0,\"start\":0.1,\"end\":1}")) {
            assertThrows(ImportFailure.class,
                    () -> ImportJson.read(json.getBytes(StandardCharsets.UTF_8), ImportDtos.Span.class));
        }
    }
    @Test
    void shutdownRetainsExclusiveRootUntilActiveScratchIsCleaned() throws Exception {
        Path dir = temp.resolve("active-root");
        var root = new ImportPrivateRoot(dir, Path.of("unused-app-root"));
        var task = root.create();
        assertEquals("import_cleanup_failed", assertThrows(ImportFailure.class, root::close).code());
        assertThrows(ImportFailure.class, () -> new ImportPrivateRoot(dir, Path.of("unused-app-root")));
        task.close();
        root.close();
        try (var reopened = new ImportPrivateRoot(dir, Path.of("unused-app-root"))) {
            reopened.requireHealthy();
        }
    }
}
