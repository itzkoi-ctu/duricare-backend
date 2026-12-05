package ctu.project.duricare.knowledge.importing.worker;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ctu.project.duricare.knowledge.importing.config.ImportPrivateRoot;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportProcessTest {
    @TempDir
    Path temp;
    private ImportPrivateRoot root() {
        return new ImportPrivateRoot(temp.resolve("private"), Path.of("unused-application"));
    }
    @Test
    void realCredentialFreeProbeAndVietnameseExtraction() throws Exception {
        try (var root = root(); var task = root.create()) {
            var worker = new ImportChildProcess();
            worker.probe(task, null);
            Files.writeString(task.input(), "Độ ẩm < 30%; sau 2 giờ.\n");
            var value = worker.extract(task, null, ImportPolicy.Format.TXT);
            assertEquals("Độ ẩm < 30%; sau 2 giờ.\n", value.text());
            assertFalse(value.truncated());
        }
    }
    @Test
    void childDocxUsesOwnedFileAndReturnsCompleteExtraction() throws Exception {
        try (var root = root(); var task = root.create()) {
            Files.write(task.input(),
                    Files.readAllBytes(Path.of("docs/knowledge-import-001/c0-v2/fixtures/paragraph-table.docx")));
            var value = new ImportChildProcess().extract(task, null, ImportPolicy.Format.DOCX);
            assertTrue(value.text().contains("Điều kiện\t30%"));
        }
    }
    @Test
    void childPdfTextAndNoAutomaticOcr() throws Exception {
        try (var root = root(); var task = root.create()) {
            Files.write(task.input(),
                    Files.readAllBytes(Path.of("docs/knowledge-import-001/c0-v2/fixtures/one-page.pdf")));
            var value = new ImportChildProcess().extract(task, null, ImportPolicy.Format.PDF);
            assertTrue(value.text().contains("Synthetic moisture"));
            Files.write(task.input(),
                    Files.readAllBytes(Path.of("docs/knowledge-import-001/c0-v2/fixtures/image-only.pdf")));
            assertEquals("pdf_no_text", assertThrows(ImportFailure.class,
                    () -> new ImportChildProcess().extract(task, null, ImportPolicy.Format.PDF)).code());
        }
    }
    private static List<String> testEntry(List<String> command, Class<?> entry) {
        var result = new ArrayList<>(command);
        int cp = result.indexOf("-cp");
        result = new ArrayList<>(result.subList(0, cp + 3));
        result.set(cp + 2, entry.getName());
        return result;
    }
    @Test
    void actualChildDoesNotInheritSecretsOrSpringEnv() throws Exception {
        try (var root = root(); var task = root.create()) {
            var worker = new ImportChildProcess((args, dir, env) -> {
                assertTrue(env.keySet().stream().noneMatch(k -> k.contains("PASSWORD") || k.contains("TOKEN")
                        || k.contains("KNOWLEDGE") || k.equals("JAVA_TOOL_OPTIONS")));
                assertTrue(args.stream().mapToInt(String::length).sum() < 16000);
                return ImportChildProcess.builder(testEntry(args, EnvironmentCanary.class), dir, env).start();
            });
            worker.probe(task, null);
        }
    }
    @Test
    void hardDeadlineActuallyForceKillsAndReapsBlockingJvm() throws Exception {
        var child = new AtomicReference<Process>();
        long start = System.nanoTime();
        try (var root = root(); var task = root.create()) {
            var worker = new ImportChildProcess((args, dir, env) -> {
                var p = ImportChildProcess.builder(testEntry(args, HangingChild.class), dir, env).start();
                child.set(p);
                return p;
            });
            assertEquals("extraction_timeout",
                    assertThrows(ImportFailure.class, () -> worker.probe(task, null)).code());
            assertFalse(child.get().isAlive());
            assertTrue(Duration.ofNanos(System.nanoTime() - start).toSeconds() < 20);
        }
    }
    @Test
    void stdoutAndStderrOverflowBoundedAndChildReaped() throws Exception {
        for (Class<?> entry : List.of(StdoutFlood.class, StderrFlood.class)) {
            try (var root = new ImportPrivateRoot(temp.resolve(entry.getSimpleName()), Path.of("unused-application"));
                    var task = root.create()) {
                var child = new AtomicReference<Process>();
                var worker = new ImportChildProcess((args, dir, env) -> {
                    var p = ImportChildProcess.builder(testEntry(args, entry), dir, env).start();
                    child.set(p);
                    return p;
                });
                assertEquals("unsafe_document",
                        assertThrows(ImportFailure.class, () -> worker.probe(task, null)).code());
                assertFalse(child.get().isAlive());
            }
        }
    }
    public static class EnvironmentCanary {
        public static void main(String[] args) {
            boolean secret = System.getenv().keySet().stream()
                    .anyMatch(k -> k.contains("PASSWORD") || k.contains("TOKEN") || k.contains("KNOWLEDGE")
                            || k.equals("JAVA_TOOL_OPTIONS") || k.equals("DB_URL"));
            if (secret) {
                System.out.print("INVALID_TEST_ENVIRONMENT");
            } else {
                System.out.print(
                        ImportJson.encode(new ImportExtractorMain.Result(1L, true, true, null, null, null, List.of())));
            }
        }
    }
    public static class HangingChild {
        public static void main(String[] args) throws Exception {
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                while (true) {
                    try {
                        Thread.sleep(1000);
                    } catch (InterruptedException ignored) {
                    }
                }
            }));
            while (true) {
                Thread.sleep(1000);
            }
        }
    }
    public static class StdoutFlood {
        public static void main(String[] args) {
            byte[] bytes = new byte[8192];
            Arrays.fill(bytes, (byte) 'X');
            while (true) {
                System.out.write(bytes, 0, bytes.length);
            }
        }
    }
    public static class StderrFlood {
        public static void main(String[] args) {
            byte[] bytes = new byte[8192];
            Arrays.fill(bytes, (byte) 'X');
            while (true) {
                System.err.write(bytes, 0, bytes.length);
            }
        }
    }
    public static class HeapExhaustion {
        public static void main(String[] args) {
            var retained = new ArrayList<byte[]>();
            while (true) {
                retained.add(new byte[8 * 1024 * 1024]);
            }
        }
    }
    @Test
    void actualChildHeapExhaustionIsSafeAndReaped() throws Exception {
        var child = new AtomicReference<Process>();
        try (var root = root(); var task = root.create()) {
            var worker = new ImportChildProcess((args, dir, env) -> {
                var p = ImportChildProcess.builder(testEntry(args, HeapExhaustion.class), dir, env).start();
                child.set(p);
                return p;
            });
            assertEquals("unsafe_document", assertThrows(ImportFailure.class, () -> worker.probe(task, null)).code());
            assertFalse(child.get().isAlive());
        }
    }
}
