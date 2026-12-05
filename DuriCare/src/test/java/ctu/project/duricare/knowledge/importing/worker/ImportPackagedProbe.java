package ctu.project.duricare.knowledge.importing.worker;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.AclEntryType;
import java.nio.file.attribute.AclFileAttributeView;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import ctu.project.duricare.knowledge.importing.config.ImportPrivateRoot;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportChunking;
import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;

/** Test-classpath-only launcher. Never packaged in the backend JAR. */
public final class ImportPackagedProbe {
    public static void main(String[] args) throws Exception {
        Path scratch = Path.of(args[0]), fixtures = Path.of(args[1]);
        var evidence = new LinkedHashMap<String, Object>();
        if (System.getProperty("java.class.path").contains(File.pathSeparator)) {
            throw new AssertionError("Expected one exact packaged JAR");
        }
        try (var root = new ImportPrivateRoot(scratch, Path.of(System.getProperty("user.dir")))) {
            try (var task = root.create()) {
                new ImportChildProcess().probe(task, null);
                evidence.put("packagedProbe", "PASS");
            }
            for (var format : List.of(ImportPolicy.Format.TXT, ImportPolicy.Format.PDF, ImportPolicy.Format.DOCX)) {
                try (var task = root.create()) {
                    String name = switch (format) {
                        case TXT -> "vietnamese.txt";
                        case PDF -> "one-page.pdf";
                        case DOCX -> "paragraph-table.docx";
                        default -> throw new AssertionError();
                    };
                    Files.write(task.input(), Files.readAllBytes(fixtures.resolve(name)));
                    var e = new ImportChildProcess().extract(task, null, format);
                    if (e.truncated() || e.text().isBlank()) {
                        throw new AssertionError("Incomplete extraction");
                    }
                    evidence.put(format.name(), e.textSha256());
                    checkModes(task.directory());
                }
            }
            try (var task = root.create()) {
                ImportDocxHyphenFixture.write(task.input(),
                        "<w:p><w:del><w:r><w:noBreakHyphen/></w:r></w:del>" + ImportDocxHyphenFixture.RUN + "</w:p>");
                var e = new ImportChildProcess().extract(task, null, ImportPolicy.Format.DOCX);
                if (!ImportDocxHyphenFixture.RANGE.equals(e.text())
                        || !ImportPolicy.sha(e.text()).equals(e.textSha256()) || e.truncated()
                        || e.counters().utf16Units() != e.text().length()) {
                    throw new AssertionError("Packaged DOCX hyphen changed range");
                }
                if (!ImportDocxHyphenFixture.RANGE
                        .equals(ImportChunking.propose(e).chunks().get(0).originalExcerpt())) {
                    throw new AssertionError("Packaged range proposal changed");
                }
                evidence.put("docxNoBreakHyphen", "PASS");
                evidence.put("docxNoBreakHyphenSha256", e.textSha256());
                checkModes(task.directory());
            }
            var ref = new AtomicReference<Process>();
            long start = System.nanoTime();
            try (var task = root.create()) {
                var worker = new ImportChildProcess((command, dir, env) -> {
                    var fixed = new ArrayList<>(command);
                    int main = -1;
                    for (int i = 0; i < fixed.size(); i++) {
                        if (fixed.get(i).startsWith("-Dloader.main=")) {
                            main = i;
                        }
                    }
                    if (main < 0) {
                        throw new AssertionError("Packaged PropertiesLauncher branch not selected");
                    }
                    fixed.set(main, "-Dloader.main=" + ImportProcessTest.HangingChild.class.getName());
                    fixed.add(1, "-Dloader.path=" + System.getProperty("loader.path"));
                    var process = ImportChildProcess.builder(fixed, dir, env).start();
                    ref.set(process);
                    return process;
                });
                try {
                    worker.probe(task, null);
                    throw new AssertionError("Hung child returned success");
                } catch (ImportFailure failure) {
                    if (!"extraction_timeout".equals(failure.code())) {
                        throw failure;
                    }
                }
                if (ref.get() == null || ref.get().isAlive()
                        || Duration.ofNanos(System.nanoTime() - start).toMillis() > 18000) {
                    throw new AssertionError("Hard kill/reap bound failed");
                }
                evidence.put("forceKillReaped", "PASS");
                evidence.put("killElapsedMs", Duration.ofNanos(System.nanoTime() - start).toMillis());
            }
            try (var files = Files.list(scratch)) {
                if (files.count() != 2) {
                    throw new AssertionError("Scratch retained original bytes");
                }
            }
            evidence.put("privateCleanup", "PASS");
        }
        evidence.put("platform", System.getProperty("os.name"));
        System.out.println(ImportJson.encode(evidence));
    }
    private static void checkModes(Path directory) throws Exception {
        try (var files = Files.walk(directory)) {
            for (Path path : files.toList()) {
                var posix = Files.getFileAttributeView(path, PosixFileAttributeView.class);
                if (posix != null) {
                    String expected = Files.isDirectory(path) ? "rwx------" : "rw-------";
                    if (!posix.readAttributes().permissions().equals(PosixFilePermissions.fromString(expected))) {
                        throw new AssertionError("Private scratch mode mismatch");
                    }
                } else {
                    var acl = Files.getFileAttributeView(path, AclFileAttributeView.class);
                    var owner = Files.getOwner(path);
                    for (var e : acl.getAcl()) {
                        if (e.type() == AclEntryType.ALLOW && !e.principal().equals(owner)
                                && !Set.of("NT AUTHORITY\\SYSTEM", "BUILTIN\\Administrators")
                                        .contains(e.principal().getName())) {
                            throw new AssertionError("Private scratch ACL mismatch");
                        }
                    }
                }
            }
        }
    }
}
