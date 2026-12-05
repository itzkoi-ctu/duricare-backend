package ctu.project.duricare.knowledge.importing.worker;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;

import ctu.project.duricare.knowledge.importing.config.ImportPrivateRoot;
import ctu.project.duricare.knowledge.importing.dto.ImportDtos;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportAdmission;
import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;

/** Hard wall/reaping and bounded pipes, not Future cancellation as isolation. */
@Slf4j
public final class ImportChildProcess {
    private static final Set<String> WARNINGS = Set.of("PDF_READING_ORDER_REVIEW", "DOCX_LAYOUT_REVIEW",
            "TRACKED_CHANGES_VIEW", "HEADERS_FOOTERS_OMITTED", "COMMENTS_OMITTED", "FOOTNOTES_ENDNOTES_OMITTED",
            "DRAWING_TEXT_OMITTED", "FIELD_RESULT_REVIEW", "EXTERNAL_LINK_IGNORED", "LOCATOR_REVIEW",
            "MANUAL_CHUNKING_REQUIRED", "EXTRACTION_NOT_EXPERT_REVIEW");
    @FunctionalInterface
    interface Launcher {
        Process start(List<String> args, Path directory, Map<String, String> environment) throws IOException;
    }
    private final Launcher launcher;
    public ImportChildProcess() {
        this((args, dir, env) -> builder(args, dir, env).start());
    }
    static ProcessBuilder builder(List<String> args, Path dir, Map<String, String> env) {
        var b = new ProcessBuilder(args).directory(dir.toFile());
        b.environment().clear();
        b.environment().putAll(env);
        return b;
    }
    ImportChildProcess(Launcher launcher) {
        this.launcher = launcher;
    }
    public void probe(ImportPrivateRoot.Task task, ImportAdmission.Lease lease) {
        run(task, lease, null, true);
    }
    public ImportDtos.Extraction extract(ImportPrivateRoot.Task task, ImportAdmission.Lease lease,
            ImportPolicy.Format format) {
        return run(task, lease, format, false);
    }

    static List<String> command(Path directory, ImportPolicy.Format format, boolean probe) {
        Path javaExe = Path.of(System.getProperty("java.home"), "bin",
                System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java");
        if (!Files.isRegularFile(javaExe)) {
            throw new ImportFailure(503, "import_worker_unavailable");
        }
        String cp = Arrays.stream(System.getProperty("java.class.path").split(Pattern.quote(File.pathSeparator)))
                .map(s -> Path.of(s).toAbsolutePath().normalize().toString())
                .collect(Collectors.joining(File.pathSeparator));
        var args = new ArrayList<>(List.of(javaExe.toString(), "-Xmx256m", "-XX:MaxDirectMemorySize=32m",
                "-XX:MaxMetaspaceSize=128m", "-Xss512k", "-XX:-CreateCoredumpOnCrash", "-XX:-UsePerfData",
                "-XX:ErrorFile=" + directory.resolve("jvm-error.log"), "-Duser.home=" + directory,
                "-Djava.io.tmpdir=" + directory, "-Dpdfbox.fontcache=" + directory));
        boolean boot = false;
        if (!cp.contains(File.pathSeparator) && Files.isRegularFile(Path.of(cp))) {
            try (var jar = new JarFile(cp)) {
                boot = jar.getJarEntry("org/springframework/boot/loader/launch/PropertiesLauncher.class") != null
                        && jar.getJarEntry(
                                "BOOT-INF/classes/ctu/project/duricare/knowledge/importing/worker/ImportExtractorMain.class") != null;
            } catch (IOException invalid) {
                throw new ImportFailure(503, "import_worker_unavailable");
            }
        }
        if (!boot && cp.length() > 8192) {
            // Windows CreateProcess has a finite command-line bound. Keep the
            // fixed classpath in a private parent-written manifest, not a shell.
            var manifest = new Manifest();
            manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
            String classpath = Arrays.stream(cp.split(Pattern.quote(File.pathSeparator)))
                    .map(s -> Path.of(s).toUri().toASCIIString()).collect(Collectors.joining(" "));
            manifest.getMainAttributes().put(Attributes.Name.CLASS_PATH, classpath);
            Path bridge = directory.resolve(UUID.randomUUID() + ".classpath.jar");
            try {
                ImportPrivateRoot.createPrivate(bridge);
            } catch (IOException failure) {
                throw new ImportFailure(503, "import_storage_not_ready");
            }
            try (var out = Files.newOutputStream(bridge, StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE); var jar = new JarOutputStream(out, manifest)) {
            } catch (IOException failure) {
                throw new ImportFailure(503, "import_worker_unavailable");
            }
            cp = bridge.toString();
        }
        if (boot) {
            args.add("-Dloader.main=" + ImportExtractorMain.class.getName());
        }
        args.add("-cp");
        args.add(cp);
        args.add(boot
                ? "org.springframework.boot.loader.launch.PropertiesLauncher"
                : ImportExtractorMain.class.getName());
        if (probe) {
            args.add("--probe");
        } else {
            args.add("--extract");
            args.add(format.name());
            args.add(directory.resolve("input.bin").toString());
        }
        return List.copyOf(args);
    }
    private ImportDtos.Extraction run(ImportPrivateRoot.Task task, ImportAdmission.Lease lease,
            ImportPolicy.Format format, boolean probe) {
        if (lease != null) {
            lease.check();
        }
        var env = new HashMap<String, String>();
        for (String name : List.of("SystemRoot", "WINDIR")) {
            String value = System.getenv(name);
            if (value != null) {
                env.put(name, value);
            }
        }
        env.put("TEMP", task.directory().toString());
        env.put("TMP", task.directory().toString());
        Process process = null;
        Pump stdout = null, stderr = null;
        Thread outThread = null, errThread = null;
        boolean timedOut = false;
        String stage = "command";
        try {
            var args = command(task.directory(), format, probe);
            stage = "start";
            process = launcher.start(args, task.directory(), Map.copyOf(env));
            stage = "wait";
            task.child(process);
            if (lease != null) {
                lease.child(process);
            }
            process.getOutputStream().close();
            stdout = new Pump(process.getInputStream(), ImportPolicy.JSON_BYTES, true, process);
            stderr = new Pump(process.getErrorStream(), 16 * 1024, false, process);
            outThread = new Thread(stdout, "knowledge-import-stdout");
            errThread = new Thread(stderr, "knowledge-import-stderr");
            outThread.setDaemon(true);
            errThread.setDaemon(true);
            outThread.start();
            errThread.start();
            if (!process.waitFor(15, TimeUnit.SECONDS)) {
                timedOut = true;
                kill(process);
            }
            if (process.isAlive()) {
                throw new ImportFailure(503, "import_cleanup_failed");
            }
            outThread.join(1000);
            errThread.join(1000);
            if (outThread.isAlive() || errThread.isAlive()) {
                if (lease != null) {
                    lease.quarantine();
                }
                throw new ImportFailure(503, "import_worker_unavailable");
            }
            if (timedOut) {
                throw new ImportFailure(422, "extraction_timeout");
            }
            if (lease != null) {
                lease.check();
            }
            if (stdout.overflow.get() || stderr.overflow.get() || stdout.failed || stderr.failed
                    || process.exitValue() != 0) {
                throw new ImportFailure(422, "unsafe_document");
            }
            stage = "decode";
            ImportExtractorMain.Result result;
            try {
                result = ImportJson.read(stdout.bytes.toByteArray(), ImportExtractorMain.Result.class);
            } catch (ImportFailure invalidProtocol) {
                throw new ImportFailure(503, "import_worker_unavailable");
            }
            if (!Long.valueOf(1).equals(result.version()) || result.ok() == null
                    || !Boolean.valueOf(probe).equals(result.probe()) && Boolean.TRUE.equals(result.ok())) {
                throw new ImportFailure(503, "import_worker_unavailable");
            }
            if (!result.ok()) {
                if (result.status() == null || !Set.of(400L, 413L, 415L, 422L).contains(result.status())
                        || result.code() == null) {
                    throw new ImportFailure(503, "import_worker_unavailable");
                }
                throw new ImportFailure(result.status().intValue(), result.code(),
                        result.fields() == null ? List.of() : result.fields());
            }
            if (probe) {
                if (result.extraction() != null) {
                    throw new ImportFailure(503, "import_worker_unavailable");
                }
                return null;
            }
            stage = "validate";
            validate(result.extraction(), format);
            return result.extraction();
        } catch (ImportFailure failure) {
            if (failure.status() == 503) {
                log.warn("Knowledge import worker refused stage={} code={}", stage, failure.code());
            }
            throw failure;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new ImportFailure(503, "import_worker_unavailable");
        } catch (IOException | RuntimeException failure) {
            var match = Pattern.compile("error=(\\d+)")
                    .matcher(failure.getMessage() == null ? "" : failure.getMessage());
            log.warn("Knowledge import worker failed stage={} type={} osCode={}", stage,
                    failure.getClass().getSimpleName(), match.find() ? match.group(1) : "unclassified");
            throw new ImportFailure(503, "import_worker_unavailable");
        } finally {
            if (process != null && process.isAlive()) {
                kill(process);
                if (process.isAlive() && lease != null) {
                    lease.quarantine();
                }
            }
        }
    }
    private static void kill(Process process) {
        process.destroy();
        try {
            if (!process.waitFor(100, TimeUnit.MILLISECONDS)) {
                process.destroyForcibly();
                process.waitFor(1900, TimeUnit.MILLISECONDS);
            }
        } catch (InterruptedException interrupted) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
        }
    }
    static void validate(ImportDtos.Extraction value, ImportPolicy.Format format) {
        if (value == null || !Boolean.FALSE.equals(value.truncated())
                || !ImportPolicy.NORMALIZATION.equals(value.normalization()) || value.text() == null
                || !ImportTextExtractor.hasText(value.text())
                || !ImportPolicy.sha(value.text()).equals(value.textSha256()) || value.segments() == null
                || value.segments().isEmpty() || value.segments().size() > 2000 || value.warnings() == null
                || !WARNINGS.containsAll(value.warnings()) || value.warnings().size() > 12
                || value.counters() == null) {
            throw new ImportFailure(422, "unsafe_document");
        }
        ImportPolicy.textLimit(value.text());
        ImportPolicy.validUnicode(value.text());
        String expected = switch (format) {
            case TXT, MD -> "JDK-UTF8";
            case PDF -> "PDFBox";
            case DOCX -> "JDK-DOCX";
        };
        if (!expected.equals(value.parser()) || value.parserVersion() == null || value.parserVersion().length() > 80
                || format == ImportPolicy.Format.PDF && !"3.0.8".equals(value.parserVersion())) {
            throw new ImportFailure(422, "unsafe_document");
        }
        var c = value.counters();
        if (!Long.valueOf(value.text().length()).equals(c.utf16Units())
                || !Long.valueOf(value.text().getBytes(StandardCharsets.UTF_8).length).equals(c.utf8Bytes())
                || !Long.valueOf(value.segments().size()).equals(c.segments())) {
            throw new ImportFailure(422, "unsafe_document");
        }
        bounded(c.paragraphs(), 2000);
        bounded(c.tables(), 200);
        bounded(c.cells(), 2000);
        bounded(c.zipEntries(), 128);
        bounded(c.inflatedBytes(), 33_554_432);
        if (format == ImportPolicy.Format.PDF) {
            if (c.pages() == null || c.pages() < 1 || c.pages() > 100) {
                throw new ImportFailure(422, "unsafe_document");
            }
        } else if (c.pages() != null) {
            throw new ImportFailure(422, "unsafe_document");
        }
        long last = 0;
        for (int i = 0; i < value.segments().size(); i++) {
            var s = value.segments().get(i);
            if (s == null || !Long.valueOf(i).equals(s.id()) || s.start() == null || s.end() == null || s.start() < last
                    || s.end() <= s.start() || s.end() > value.text().length() || s.locator() == null) {
                throw new ImportFailure(422, "unsafe_document");
            }
            var l = s.locator();
            if (l.display() == null || l.display().isBlank() || l.display().length() > 500
                    || l.heading() != null && l.heading().length() > 2000
                    || !Set.of("LINES", "MARKDOWN", "PDF_PAGE", "DOCX_PARAGRAPH", "DOCX_CELL").contains(l.kind())) {
                throw new ImportFailure(422, "unsafe_document");
            }
            for (Long n : Arrays.asList(l.lineStart(), l.lineEnd(), l.pageStart(), l.pageEnd(), l.paragraph(),
                    l.table(), l.row(), l.cell())) {
                if (n != null && n < 1) {
                    throw new ImportFailure(422, "unsafe_document");
                }
            }
            if ("PDF_PAGE".equals(l.kind()) && (c.pages() == null || l.pageStart() == null || l.pageEnd() == null
                    || l.pageStart() > l.pageEnd() || l.pageEnd() > c.pages())) {
                throw new ImportFailure(422, "unsafe_document");
            }
            if (s.start() > 0 && Character.isLowSurrogate(value.text().charAt(s.start().intValue()))
                    || s.end() < value.text().length()
                            && Character.isLowSurrogate(value.text().charAt(s.end().intValue()))) {
                throw new ImportFailure(422, "unsafe_document");
            }
            last = s.end();
        }
    }
    private static void bounded(Long n, long max) {
        if (n == null || n < 0 || n > max) {
            throw new ImportFailure(422, "unsafe_document");
        }
    }
    private static final class Pump implements Runnable {
        private final InputStream stream;
        private final int limit;
        private final boolean capture;
        private final Process process;
        final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        final AtomicBoolean overflow = new AtomicBoolean();
        volatile boolean failed;
        Pump(InputStream stream, int limit, boolean capture, Process process) {
            this.stream = stream;
            this.limit = limit;
            this.capture = capture;
            this.process = process;
        }
        @Override
        public void run() {
            try (stream) {
                byte[] buffer = new byte[8192];
                long total = 0;
                int n;
                while ((n = stream.read(buffer)) != -1) {
                    total += n;
                    if (total > limit) {
                        overflow.set(true);
                        process.destroyForcibly();
                    } else if (capture) {
                        bytes.write(buffer, 0, n);
                    }
                }
            } catch (IOException e) {
                failed = true;
            }
        }
    }
}
