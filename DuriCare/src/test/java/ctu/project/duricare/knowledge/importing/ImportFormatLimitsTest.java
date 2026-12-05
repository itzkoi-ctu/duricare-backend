package ctu.project.duricare.knowledge.importing;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ctu.project.duricare.knowledge.importing.dto.ImportDtos;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.worker.ImportDocxExtractor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportFormatLimitsTest {
    @TempDir
    Path temp;
    static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    static final String P = "<w:p><w:r><w:t>TEST</w:t></w:r></w:p>";
    Map<String, byte[]> base(String body) {
        var map = new LinkedHashMap<String, byte[]>();
        map.put("[Content_Types].xml",
                ("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\"><Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/></Types>")
                        .getBytes(StandardCharsets.UTF_8));
        map.put("_rels/.rels",
                ("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>")
                        .getBytes(StandardCharsets.UTF_8));
        map.put("word/document.xml", ("<w:document xmlns:w=\"" + W + "\"><w:body>" + body + "</w:body></w:document>")
                .getBytes(StandardCharsets.UTF_8));
        return map;
    }
    ImportDtos.Extraction extract(Map<String, byte[]> map, boolean stored) throws Exception {
        Path path = temp.resolve(UUID.randomUUID() + ".docx");
        try (var zip = new ZipOutputStream(Files.newOutputStream(path))) {
            for (var e : map.entrySet()) {
                var entry = new ZipEntry(e.getKey());
                if (stored) {
                    var crc = new CRC32();
                    crc.update(e.getValue());
                    entry.setMethod(ZipEntry.STORED);
                    entry.setSize(e.getValue().length);
                    entry.setCrc(crc.getValue());
                }
                zip.putNextEntry(entry);
                zip.write(e.getValue());
                zip.closeEntry();
            }
        }
        return ImportDocxExtractor.extract(path);
    }
    void refused(Map<String, byte[]> map, boolean stored) throws Exception {
        assertEquals("docx_expansion_limit", assertThrows(ImportFailure.class, () -> extract(map, stored)).code());
    }
    @Test
    void xmlDepth64AndAttributes64Boundaries() throws Exception {
        assertFalse(extract(base(P + "<x>".repeat(62) + "</x>".repeat(62)), true).text().isBlank());
        refused(base(P + "<x>".repeat(63) + "</x>".repeat(63)), true);
        String attrs = "";
        for (int i = 0; i < 64; i++) {
            attrs += " a" + i + "=\"x\"";
        }
        assertFalse(extract(base(P + "<x" + attrs + "/>"), true).text().isBlank());
        refused(base(P + "<x" + attrs + " extra=\"x\"/>"), true);
    }
    @Test
    void paragraphsTablesAndCellsExactBoundaries() throws Exception {
        assertEquals(2000L, extract(base(P.repeat(2000)), true).counters().paragraphs());
        refused(base(P.repeat(2001)), true);
        String table = "<w:tbl><w:tr><w:tc>" + P + "</w:tc></w:tr></w:tbl>";
        assertEquals(200L, extract(base(table.repeat(200)), true).counters().tables());
        refused(base(table.repeat(201)), true);
        String cell = "<w:tc>" + P + "</w:tc>";
        assertEquals(2000L,
                extract(base("<w:tbl><w:tr>" + cell.repeat(2000) + "</w:tr></w:tbl>"), true).counters().cells());
        // Empty cells isolate the cell counter from the independent paragraph cap.
        refused(base(P + "<w:tbl><w:tr>" + "<w:tc/>".repeat(2001) + "</w:tr></w:tbl>"), true);
    }
    @Test
    void entryCount128AndActualInflationBounds() throws Exception {
        var count = base(P);
        for (int i = 3; i < 128; i++) {
            count.put("ignored/" + i + ".dat", new byte[0]);
        }
        assertEquals(128L, extract(count, true).counters().zipEntries());
        count.put("ignored/129.dat", new byte[0]);
        refused(count, true);
        var entry = base(P);
        entry.put("ignored/data.dat", pattern(8388608));
        assertTrue(extract(entry, false).counters().inflatedBytes() > 8388608);
        entry.put("ignored/data.dat", pattern(8388609));
        refused(entry, false);
        for (int extra : List.of(0, 1)) {
            var total = base(P);
            int left = 33554432 + extra - total.values().stream().mapToInt(a -> a.length).sum();
            int ordinal = 0;
            while (left > 0) {
                int take = Math.min(left, 8388608);
                total.put("ignored/block" + (ordinal++) + ".dat", pattern(take));
                left -= take;
            }
            if (extra == 0) {
                assertEquals(33554432L, extract(total, false).counters().inflatedBytes());
            } else {
                refused(total, false);
            }
        }
    }
    static byte[] pattern(int size) {
        byte[] data = new byte[size], noise = new byte[1024];
        var random = new Random(7001);
        for (int offset = 0; offset < size; offset += 16384) {
            random.nextBytes(noise);
            System.arraycopy(noise, 0, data, offset, Math.min(noise.length, size - offset));
        }
        return data;
    }
    @Test
    void xmlEventFloodAndCompressionRatioIncludeIgnoredParts() throws Exception {
        assertFalse(extract(base(P + "<x/>".repeat(499000)), true).text().isBlank());
        refused(base(P + "<x/>".repeat(1000001)), true);
        var ratio = base(P);
        ratio.put("ignored/data.dat", new byte[1048576]);
        refused(ratio, false);
    }
    @Test
    void duplicateNamesUnixSymlinkAndZip64SentinelRefused() throws Exception {
        var map = base(P);
        map.put("ignored/a.dat", new byte[0]);
        map.put("ignored/b.dat", new byte[0]);
        var out = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(out)) {
            for (var e : map.entrySet()) {
                zip.putNextEntry(new ZipEntry(e.getKey()));
                zip.write(e.getValue());
                zip.closeEntry();
            }
        }
        byte[] original = out.toByteArray();
        byte[] duplicate = original.clone(), from = "ignored/b.dat".getBytes(StandardCharsets.UTF_8),
                to = "ignored/a.dat".getBytes(StandardCharsets.UTF_8);
        outer : for (int i = 0; i <= duplicate.length - from.length; i++) {
            for (int j = 0; j < from.length; j++) {
                if (duplicate[i + j] != from[j]) {
                    continue outer;
                }
            }
            System.arraycopy(to, 0, duplicate, i, to.length);
        }
        byte[] symlink = original.clone();
        for (int i = 0; i < symlink.length - 46; i++) {
            if (symlink[i] == 0x50 && symlink[i + 1] == 0x4b && symlink[i + 2] == 1 && symlink[i + 3] == 2) {
                int length = (symlink[i + 28] & 255) | ((symlink[i + 29] & 255) << 8);
                String name = new String(symlink, i + 46, length, StandardCharsets.UTF_8);
                if (name.equals("ignored/b.dat")) {
                    symlink[i + 5] = 3;
                    int attrs = 0120777 << 16;
                    for (int j = 0; j < 4; j++) {
                        symlink[i + 38 + j] = (byte) (attrs >>> (8 * j));
                    }
                    break;
                }
            }
        }
        byte[] zip64 = original.clone();
        for (int i = zip64.length - 22; i >= 0; i--) {
            if (zip64[i] == 0x50 && zip64[i + 1] == 0x4b && zip64[i + 2] == 5 && zip64[i + 3] == 6) {
                zip64[i + 8] = (byte) 255;
                zip64[i + 9] = (byte) 255;
                zip64[i + 10] = (byte) 255;
                zip64[i + 11] = (byte) 255;
                break;
            }
        }
        for (byte[] bytes : List.of(duplicate, symlink, zip64)) {
            Path path = temp.resolve(UUID.randomUUID() + ".docx");
            Files.write(path, bytes);
            assertEquals("unsafe_document",
                    assertThrows(ImportFailure.class, () -> ImportDocxExtractor.extract(path)).code());
        }
    }
}
