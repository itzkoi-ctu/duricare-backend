package ctu.project.duricare.knowledge.importing.worker;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;

import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Extraction;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Segment;

/** Transitional OOXML only. ZIP names/relationships never become filesystem/network paths. */
public final class ImportDocxExtractor {
    private static final String W = "http://schemas.openxmlformats.org/wordprocessingml/2006/main";
    private static final String REL = "http://schemas.openxmlformats.org/package/2006/relationships";
    private static final String MAIN = "application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml";
    private final Set<String> warnings = new LinkedHashSet<>(
            List.of("DOCX_LAYOUT_REVIEW", "EXTRACTION_NOT_EXPERT_REVIEW"));
    private final Map<String, byte[]> xml = new LinkedHashMap<>();
    private long entries, inflated, events, visibleUnits;
    private int paragraphs, tables, cells;
    private ImportDocxExtractor() {
    }
    public static Extraction extract(Path file) {
        return new ImportDocxExtractor().read(file);
    }
    private static ImportFailure corrupt() {
        return new ImportFailure(422, "docx_corrupt");
    }
    private static ImportFailure unsafe() {
        return new ImportFailure(422, "unsafe_document");
    }
    private static ImportFailure limit() {
        return new ImportFailure(413, "docx_expansion_limit");
    }
    private Extraction read(Path file) {
        try {
            byte[] raw;
            try (var in = Files.newInputStream(file)) {
                raw = ImportPolicy.read(in, ImportPolicy.FILE_BYTES, "file_too_large");
            }
            ImportPolicy.signature(ImportPolicy.Format.DOCX, raw);
            Set<String> central = central(raw), seen = new HashSet<>();
            try (var in = new ZipInput(new ByteArrayInputStream(raw))) {
                ZipEntry e;
                while ((e = in.getNextEntry()) != null) {
                    String name = e.getName();
                    path(name);
                    if (!seen.add(name) || !central.contains(name)) {
                        throw unsafe();
                    }
                    if (++entries > 128) {
                        throw limit();
                    }
                    var bytes = new ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    long size = 0;
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                        size += n;
                        inflated += n;
                        if (size > 8_388_608 || inflated > 33_554_432) {
                            throw limit();
                        }
                        long compressed = e.getMethod() == ZipEntry.STORED ? size : in.compressedRead();
                        if (size > 100L * Math.max(1, compressed)) {
                            throw limit();
                        }
                        if (name.endsWith(".xml") || name.endsWith(".rels")) {
                            bytes.write(buffer, 0, n);
                        }
                    }
                    if (e.isDirectory() && size != 0) {
                        throw unsafe();
                    }
                    if (name.toLowerCase(Locale.ROOT).contains("vbaproject")) {
                        throw new ImportFailure(415, "unsupported_docx_profile");
                    }
                    if (name.startsWith("word/embeddings/")) {
                        throw unsafe();
                    }
                    if (name.endsWith(".xml") || name.endsWith(".rels")) {
                        xml.put(name, bytes.toByteArray());
                    }
                    if (name.startsWith("word/header") || name.startsWith("word/footer")) {
                        warnings.add("HEADERS_FOOTERS_OMITTED");
                    }
                    if (name.equals("word/comments.xml")) {
                        warnings.add("COMMENTS_OMITTED");
                    }
                    if (name.equals("word/footnotes.xml") || name.equals("word/endnotes.xml")) {
                        warnings.add("FOOTNOTES_ENDNOTES_OMITTED");
                    }
                }
            }
            if (!seen.equals(central) || !xml.containsKey("[Content_Types].xml") || !xml.containsKey("_rels/.rels")
                    || !xml.containsKey("word/document.xml")) {
                throw new ImportFailure(415, "unsupported_docx_profile");
            }
            contentTypes();
            relationships();
            Map<String, Boolean> headings = styles();
            // Validate every ignored XML part under the same global event/depth bounds.
            for (var entry : xml.entrySet()) {
                if (!entry.getKey().equals("[Content_Types].xml") && !entry.getKey().endsWith(".rels")
                        && !entry.getKey().equals("word/styles.xml") && !entry.getKey().equals("word/document.xml")) {
                    try (var x = new Xml(entry.getValue())) {
                        while (x.more()) {
                            x.next();
                        }
                    }
                }
            }
            List<Block> body = document(headings);
            var text = new StringBuilder();
            var segments = new ArrayList<Segment>();
            for (Block block : body) {
                if (block instanceof Paragraph p) {
                    if (text.length() > 0) {
                        text.append('\n');
                    }
                    int start = text.length();
                    text.append(p.text);
                    ImportPolicy.textLimit(text.toString());
                    if (text.length() > start) {
                        segments.add(ImportTextExtractor.segment(segments.size(), start, text.length(),
                                ImportTextExtractor.locator("DOCX_PARAGRAPH", "paragraph" + p.index, null, null, null,
                                        null, (long) p.index, null, null, null,
                                        p.heading ? heading(p.text.toString()) : null)));
                    }
                } else {
                    Table table = (Table) block;
                    for (int row = 0; row < table.rows.size(); row++) {
                        if (text.length() > 0) {
                            text.append('\n');
                        }
                        var values = table.rows.get(row);
                        for (int cell = 0; cell < values.size(); cell++) {
                            if (cell > 0) {
                                text.append('\t');
                            }
                            int start = text.length();
                            text.append(render(values.get(cell).blocks));
                            ImportPolicy.textLimit(text.toString());
                            if (text.length() > start) {
                                segments.add(
                                        ImportTextExtractor.segment(segments.size(), start, text.length(),
                                                ImportTextExtractor.locator("DOCX_CELL",
                                                        "table" + table.index + "/row" + (row + 1) + "/cell"
                                                                + (cell + 1),
                                                        null, null, null, null, null, (long) table.index,
                                                        (long) row + 1, (long) cell + 1, null)));
                            }
                        }
                    }
                }
                if (segments.size() > 2000) {
                    throw new ImportFailure(413, "segment_limit");
                }
            }
            return ImportTextExtractor.result("JDK-DOCX", Runtime.version() + " / DURI-DOCX-1", text.toString(),
                    segments, warnings, null, paragraphs, tables, cells, entries, inflated);
        } catch (ImportFailure failure) {
            throw failure;
        } catch (IOException | XMLStreamException | RuntimeException invalid) {
            throw corrupt();
        }
    }
    private static String heading(String text) {
        if (text.length() > 2000) {
            throw new ImportFailure(413, "segment_limit");
        }
        return text;
    }
    private static String render(List<Block> blocks) {
        var out = new StringJoiner("\n");
        for (Block block : blocks) {
            if (block instanceof Paragraph p) {
                out.add(p.text.toString());
            } else {
                for (var row : ((Table) block).rows) {
                    var cells = new StringJoiner("\t");
                    for (Cell cell : row) {
                        cells.add(render(cell.blocks));
                    }
                    out.add(cells.toString());
                }
            }
        }
        String result = out.toString();
        ImportPolicy.textLimit(result);
        return result;
    }
    private static final class ZipInput extends ZipInputStream {
        ZipInput(InputStream in) {
            super(in, StandardCharsets.UTF_8);
        }
        long compressedRead() {
            return inf.getBytesRead();
        }
    }
    private static long u32(byte[] b, int p) {
        if (p < 0 || p + 4 > b.length) {
            throw corrupt();
        }
        return (b[p] & 255L) | ((b[p + 1] & 255L) << 8) | ((b[p + 2] & 255L) << 16) | ((b[p + 3] & 255L) << 24);
    }
    private static int u16(byte[] b, int p) {
        if (p < 0 || p + 2 > b.length) {
            throw corrupt();
        }
        return (b[p] & 255) | ((b[p + 1] & 255) << 8);
    }
    private static void extras(byte[] b, int off, int size) {
        int end = off + size;
        if (end > b.length) {
            throw corrupt();
        }
        while (off < end) {
            if (off + 4 > end) {
                throw corrupt();
            }
            int id = u16(b, off), len = u16(b, off + 2);
            if (id == 1) {
                throw unsafe();
            }
            off += 4 + len;
            if (off > end) {
                throw corrupt();
            }
        }
    }
    private static void path(String name) {
        if (name == null || name.isEmpty() || name.startsWith("/") || name.contains("\\") || name.contains(":")
                || name.chars().anyMatch(Character::isISOControl)) {
            throw unsafe();
        }
        String value = name.endsWith("/") ? name.substring(0, name.length() - 1) : name;
        for (String p : value.split("/", -1)) {
            if (p.isEmpty() || p.equals(".") || p.equals("..")) {
                throw unsafe();
            }
        }
        ImportPolicy.validUnicode(name);
    }
    private static Set<String> central(byte[] raw) {
        int end = -1;
        for (int p = raw.length - 22; p >= Math.max(0, raw.length - 65557); p--) {
            if (u32(raw, p) == 0x06054b50L && p + 22 + u16(raw, p + 20) == raw.length) {
                end = p;
                break;
            }
        }
        if (end < 0) {
            throw corrupt();
        }
        if (u16(raw, end + 4) != 0 || u16(raw, end + 6) != 0 || u16(raw, end + 8) != u16(raw, end + 10)) {
            throw unsafe();
        }
        int count = u16(raw, end + 10);
        long length = u32(raw, end + 12), offset = u32(raw, end + 16);
        if (count == 65535 || length == 0xffffffffL || offset == 0xffffffffL
                || (end >= 20 && u32(raw, end - 20) == 0x07064b50L)) {
            throw unsafe();
        }
        if (count > 128) {
            throw limit();
        }
        if (offset + length != end) {
            throw corrupt();
        }
        int p = (int) offset;
        var names = new HashSet<String>();
        for (int i = 0; i < count; i++) {
            if (u32(raw, p) != 0x02014b50L) {
                throw corrupt();
            }
            int flags = u16(raw, p + 8), method = u16(raw, p + 10), n = u16(raw, p + 28), x = u16(raw, p + 30),
                    comment = u16(raw, p + 32);
            long mode = u32(raw, p + 38) >>> 16, local = u32(raw, p + 42);
            if ((flags & 1) != 0 || (mode & 0170000) == 0120000 || local == 0xffffffffL) {
                throw unsafe();
            }
            if (method != ZipEntry.STORED && method != ZipEntry.DEFLATED) {
                throw unsafe();
            }
            if (p + 46L + n + x + comment > raw.length) {
                throw corrupt();
            }
            String name = ImportPolicy.utf8(Arrays.copyOfRange(raw, p + 46, p + 46 + n));
            path(name);
            if (!names.add(name)) {
                throw unsafe();
            }
            extras(raw, p + 46 + n, x);
            int l = (int) local;
            if (u32(raw, l) != 0x04034b50L) {
                throw corrupt();
            }
            if ((u16(raw, l + 6) & 1) != 0) {
                throw unsafe();
            }
            extras(raw, l + 30 + u16(raw, l + 26), u16(raw, l + 28));
            p += 46 + n + x + comment;
        }
        if (p != end) {
            throw corrupt();
        }
        return names;
    }
    private final class Xml implements AutoCloseable {
        final XMLStreamReader reader;
        int depth;
        Xml(byte[] bytes) throws XMLStreamException {
            XMLInputFactory f = XMLInputFactory.newDefaultFactory();
            f.setProperty(XMLInputFactory.SUPPORT_DTD, false);
            f.setProperty("javax.xml.stream.isSupportingExternalEntities", false);
            f.setProperty(XMLInputFactory.IS_REPLACING_ENTITY_REFERENCES, false);
            f.setProperty(XMLInputFactory.IS_VALIDATING, false);
            f.setXMLResolver((publicId, systemId, base, namespace) -> {
                throw new XMLStreamException("External resources disabled");
            });
            reader = f.createXMLStreamReader(new ByteArrayInputStream(bytes));
        }
        boolean more() throws XMLStreamException {
            return reader.hasNext();
        }
        int next() throws XMLStreamException {
            if (++events > 2_000_000) {
                throw limit();
            }
            int event = reader.next();
            if (event == XMLStreamConstants.DTD || event == XMLStreamConstants.ENTITY_REFERENCE) {
                throw unsafe();
            }
            if (event == XMLStreamConstants.START_ELEMENT) {
                if (++depth > 64 || reader.getAttributeCount() > 64) {
                    throw limit();
                }
                if ("http://www.w3.org/2001/XInclude".equals(reader.getNamespaceURI())) {
                    throw unsafe();
                }
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                depth--;
            }
            return event;
        }
        String attr(String name) {
            return reader.getAttributeValue(null, name);
        }
        String wAttr(String name) {
            return reader.getAttributeValue(W, name);
        }
        @Override
        public void close() throws XMLStreamException {
            reader.close();
        }
    }
    private void contentTypes() throws XMLStreamException {
        boolean main = false;
        try (var x = new Xml(xml.get("[Content_Types].xml"))) {
            while (x.more()) {
                if (x.next() == XMLStreamConstants.START_ELEMENT) {
                    String type = x.attr("ContentType"), part = x.attr("PartName");
                    if (type != null
                            && (type.contains("macroEnabled") || type.toLowerCase(Locale.ROOT).contains("vba"))) {
                        throw new ImportFailure(415, "unsupported_docx_profile");
                    }
                    if (type != null && type.contains("oleObject")) {
                        throw unsafe();
                    }
                    if ("/word/document.xml".equals(part)) {
                        if (!MAIN.equals(type)) {
                            throw new ImportFailure(415, "unsupported_docx_profile");
                        }
                        main = true;
                    }
                }
            }
        }
        if (!main) {
            throw new ImportFailure(415, "unsupported_docx_profile");
        }
    }
    private void relationships() throws XMLStreamException {
        boolean main = false;
        for (var entry : xml.entrySet()) {
            if (entry.getKey().endsWith(".rels")) {
                try (var x = new Xml(entry.getValue())) {
                    while (x.more()) {
                        if (x.next() == XMLStreamConstants.START_ELEMENT
                                && "Relationship".equals(x.reader.getLocalName())
                                && REL.equals(x.reader.getNamespaceURI())) {
                            String type = x.attr("Type"), target = x.attr("Target"), mode = x.attr("TargetMode");
                            if (type == null || target == null) {
                                throw corrupt();
                            }
                            if (type.endsWith("/oleObject") || type.endsWith("/package") || type.endsWith("/aFChunk")) {
                                throw unsafe();
                            }
                            if ("External".equals(mode)) {
                                if (type.endsWith("/hyperlink")) {
                                    warnings.add("EXTERNAL_LINK_IGNORED");
                                    continue;
                                }
                                throw unsafe();
                            }
                            if (type.endsWith("/hyperlink")) {
                                continue;
                            }
                            String resolved = target(entry.getKey(), target);
                            if (entry.getKey().equals("_rels/.rels") && type.equals(
                                    "http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument")) {
                                if (!resolved.equals("word/document.xml")) {
                                    throw new ImportFailure(415, "unsupported_docx_profile");
                                }
                                main = true;
                            }
                        }
                    }
                }
            }
        }
        if (!main) {
            throw new ImportFailure(415, "unsupported_docx_profile");
        }
    }
    private static String target(String relationships, String target) {
        if (target.contains("\\") || target.contains(":") || target.indexOf(0) >= 0 || target.contains("?")
                || target.contains("#")) {
            throw unsafe();
        }
        String base = relationships.equals("_rels/.rels")
                ? ""
                : relationships.substring(0, relationships.indexOf("/_rels/")) + "/";
        var parts = new ArrayDeque<String>();
        String full = target.startsWith("/") ? target.substring(1) : base + target;
        for (String part : full.split("/")) {
            if (part.equals("..")) {
                if (parts.isEmpty()) {
                    throw unsafe();
                }
                parts.removeLast();
            } else if (!part.isEmpty() && !part.equals(".")) {
                parts.add(part);
            }
        }
        return String.join("/", parts);
    }
    private Map<String, Boolean> styles() throws XMLStreamException {
        Map<String, Boolean> result = new HashMap<>();
        if (!xml.containsKey("word/styles.xml")) {
            return result;
        }
        String id = null;
        boolean heading = false;
        try (var x = new Xml(xml.get("word/styles.xml"))) {
            while (x.more()) {
                int event = x.next();
                if (event == XMLStreamConstants.START_ELEMENT && W.equals(x.reader.getNamespaceURI())) {
                    String name = x.reader.getLocalName();
                    if (name.equals("style")) {
                        id = x.wAttr("styleId");
                        heading = false;
                    } else if (id != null && name.equals("outlineLvl")) {
                        String v = x.wAttr("val");
                        heading = v != null && v.matches("[0-8]");
                    }
                } else if (event == XMLStreamConstants.END_ELEMENT && "style".equals(x.reader.getLocalName())) {
                    if (id != null) {
                        result.put(id, heading);
                    }
                    id = null;
                }
            }
        }
        return result;
    }
    private interface Block {
    }
    private static final class Paragraph implements Block {
        final int index;
        final StringBuilder text = new StringBuilder();
        boolean heading;
        Paragraph(int index) {
            this.index = index;
        }
    }
    private static final class Table implements Block {
        final int index;
        final List<List<Cell>> rows = new ArrayList<>();
        Table(int index) {
            this.index = index;
        }
    }
    private static final class Cell {
        final List<Block> blocks = new ArrayList<>();
    }
    private List<Block> document(Map<String, Boolean> styles) throws XMLStreamException {
        List<Block> body = new ArrayList<>();
        var tableStack = new ArrayDeque<Table>();
        var cellStack = new ArrayDeque<Cell>();
        Paragraph paragraph = null;
        boolean inside = false, inText = false, root = false;
        int skip = 0, deleted = 0;
        try (var x = new Xml(xml.get("word/document.xml"))) {
            while (x.more()) {
                int event = x.next();
                String namespace = (event == XMLStreamConstants.START_ELEMENT
                        || event == XMLStreamConstants.END_ELEMENT) ? x.reader.getNamespaceURI() : null;
                String name = (event == XMLStreamConstants.START_ELEMENT || event == XMLStreamConstants.END_ELEMENT)
                        ? x.reader.getLocalName()
                        : null;
                if (event == XMLStreamConstants.START_ELEMENT && !root) {
                    root = true;
                    if (!"document".equals(name) || !W.equals(namespace)) {
                        throw new ImportFailure(415, "unsupported_docx_profile");
                    }
                }
                if (skip > 0) {
                    if (event == XMLStreamConstants.END_ELEMENT && x.depth < skip) {
                        skip = 0;
                    }
                    continue;
                }
                if (event == XMLStreamConstants.START_ELEMENT && W.equals(namespace)) {
                    if (name.equals("body")) {
                        inside = true;
                        continue;
                    }
                    if (!inside) {
                        continue;
                    }
                    if (name.equals("altChunk") || name.equals("object")) {
                        throw unsafe();
                    }
                    if (Set.of("drawing", "pict", "txbxContent").contains(name)) {
                        warnings.add("DRAWING_TEXT_OMITTED");
                        skip = x.depth;
                        continue;
                    }
                    if (name.equals("del")) {
                        deleted++;
                        warnings.add("TRACKED_CHANGES_VIEW");
                    }
                    if (name.equals("ins")) {
                        warnings.add("TRACKED_CHANGES_VIEW");
                    }
                    if (Set.of("fldSimple", "fldChar", "instrText").contains(name)) {
                        warnings.add("FIELD_RESULT_REVIEW");
                    }
                    if (name.equals("tbl")) {
                        if (++tables > 200) {
                            throw limit();
                        }
                        var table = new Table(tables);
                        (cellStack.isEmpty() ? body : cellStack.peek().blocks).add(table);
                        tableStack.push(table);
                    } else if (name.equals("tr")) {
                        if (tableStack.isEmpty()) {
                            throw corrupt();
                        }
                        tableStack.peek().rows.add(new ArrayList<>());
                    } else if (name.equals("tc")) {
                        if (++cells > 2000) {
                            throw limit();
                        }
                        if (tableStack.isEmpty() || tableStack.peek().rows.isEmpty()) {
                            throw corrupt();
                        }
                        var cell = new Cell();
                        var rows = tableStack.peek().rows;
                        rows.get(rows.size() - 1).add(cell);
                        cellStack.push(cell);
                    } else if (name.equals("p")) {
                        if (paragraph != null) {
                            throw corrupt();
                        }
                        if (++paragraphs > 2000) {
                            throw limit();
                        }
                        paragraph = new Paragraph(paragraphs);
                        (cellStack.isEmpty() ? body : cellStack.peek().blocks).add(paragraph);
                    } else if (name.equals("pStyle") && paragraph != null) {
                        paragraph.heading = Boolean.TRUE.equals(styles.get(x.wAttr("val")));
                    } else if (name.equals("outlineLvl") && paragraph != null) {
                        String v = x.wAttr("val");
                        paragraph.heading = v != null && v.matches("[0-8]");
                    } else if (name.equals("t")) {
                        inText = true;
                    } else if (name.equals("noBreakHyphen") && paragraph != null && deleted == 0) {
                        append(paragraph, "\u2011");
                    } else if (name.equals("tab") && paragraph != null && deleted == 0) {
                        append(paragraph, "\t");
                    } else if (Set.of("br", "cr").contains(name) && paragraph != null && deleted == 0) {
                        append(paragraph, "\n");
                    }
                } else if (event == XMLStreamConstants.END_ELEMENT && W.equals(namespace)) {
                    if (name.equals("body")) {
                        inside = false;
                    }
                    if (!inside && !name.equals("body")) {
                        continue;
                    }
                    if (name.equals("t")) {
                        inText = false;
                    } else if (name.equals("del")) {
                        deleted--;
                    } else if (name.equals("p")) {
                        paragraph = null;
                    } else if (name.equals("tc")) {
                        if (cellStack.isEmpty()) {
                            throw corrupt();
                        }
                        cellStack.pop();
                    } else if (name.equals("tbl")) {
                        if (tableStack.isEmpty()) {
                            throw corrupt();
                        }
                        tableStack.pop();
                    }
                } else if ((event == XMLStreamConstants.CHARACTERS || event == XMLStreamConstants.CDATA) && inside
                        && inText && paragraph != null && deleted == 0) {
                    append(paragraph, x.reader.getText());
                }
            }
        }
        if (!root || inside || !tableStack.isEmpty() || !cellStack.isEmpty() || paragraph != null) {
            throw corrupt();
        }
        return body;
    }
    private void append(Paragraph p, String text) {
        String value = ImportPolicy.normalize(text);
        visibleUnits += value.length();
        if (visibleUnits > ImportPolicy.TEXT_UNITS) {
            throw new ImportFailure(413, "extracted_text_limit");
        }
        p.text.append(value);
    }
}
