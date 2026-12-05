package ctu.project.duricare.knowledge.importing;

import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ctu.project.duricare.knowledge.importing.config.ImportPrivateRoot;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;
import ctu.project.duricare.knowledge.importing.worker.ImportChildProcess;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportNoFetchTest {
    @TempDir
    Path temp;
    static final String MAIN = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    byte[] docx(String document, String extraRelations) throws Exception {
        var files = new LinkedHashMap<String, String>();
        files.put("[Content_Types].xml",
                "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>");
        files.put("_rels/.rels",
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>");
        files.put("word/document.xml", document);
        if (extraRelations != null) {
            files.put("word/_rels/document.xml.rels",
                    "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                            + extraRelations + "</Relationships>");
        }
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(out)) {
            for (var e : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()));
                zip.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }
    @Test
    void actualChildRefusesEntityAndExternalImageBeforeHttpOrLocalContentLookup() throws Exception {
        var calls = new AtomicInteger();
        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", x -> {
            calls.incrementAndGet();
            byte[] b = "TEST_SECRET_SENTINEL".getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(200, b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        server.start();
        try (var root = new ImportPrivateRoot(temp.resolve("root"), Path.of("unused-application"))) {
            String endpoint = "http://127.0.0.1:" + server.getAddress().getPort() + "/sentinel";
            Path secret = temp.resolve("secret.txt");
            Files.writeString(secret, "TEST_SECRET_SENTINEL");
            String normal = "<w:document xmlns:w=\"" + MAIN
                    + "\"><w:body><w:p><w:r><w:t>TEST visible</w:t></w:r></w:p></w:body></w:document>";
            var worker = new ImportChildProcess();
            for (String target : List.of(endpoint, secret.toUri().toASCIIString())) {
                try (var task = root.create()) {
                    Files.write(task.input(), docx("<!DOCTYPE w:document [<!ENTITY x SYSTEM \"" + target + "\">]>"
                            + normal.replace("TEST visible", "&x;"), null));
                    assertEquals("unsafe_document", assertThrows(ImportFailure.class,
                            () -> worker.extract(task, null, ImportPolicy.Format.DOCX)).code());
                }
            }
            try (var task = root.create()) {
                Files.write(task.input(), docx(normal,
                        "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\""
                                + endpoint + "\" TargetMode=\"External\"/>"));
                assertEquals("unsafe_document",
                        assertThrows(ImportFailure.class, () -> worker.extract(task, null, ImportPolicy.Format.DOCX))
                                .code());
            }
            try (var task = root.create()) {
                Files.write(task.input(), docx(normal,
                        "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/hyperlink\" Target=\""
                                + endpoint + "\" TargetMode=\"External\"/>"));
                var e = worker.extract(task, null, ImportPolicy.Format.DOCX);
                assertTrue(e.warnings().contains("EXTERNAL_LINK_IGNORED"));
                assertFalse(e.text().contains("TEST_SECRET_SENTINEL"));
            }
            try (var task = root.create()) {
                String raw = "# TEST\n<img src=\"" + endpoint + "\">\n[link](" + endpoint + ")\n";
                Files.writeString(task.input(), raw);
                assertEquals(raw, worker.extract(task, null, ImportPolicy.Format.MD).text());
            }
            assertEquals(0, calls.get());
            assertEquals("TEST_SECRET_SENTINEL", Files.readString(secret));
        } finally {
            server.stop(0);
        }
    }
}
