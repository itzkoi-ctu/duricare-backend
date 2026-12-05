package ctu.project.duricare.knowledge.importing.worker;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;

import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Counters;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Extraction;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Locator;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Segment;

/** Raw UTF-8 and Markdown source: no renderer, evaluator, fetcher or encoding guess. */
public final class ImportTextExtractor {
    private ImportTextExtractor() {
    }
    public static Extraction extract(Path input, ImportPolicy.Format format) throws IOException {
        byte[] bytes;
        try (var stream = Files.newInputStream(input)) {
            bytes = ImportPolicy.read(stream, ImportPolicy.FILE_BYTES, "file_too_large");
        }
        if (bytes.length == 0) {
            throw new ImportFailure(400, "empty_file");
        }
        ImportPolicy.signature(format, bytes);
        String text = ImportPolicy.utf8(bytes);
        ImportPolicy.textLimit(text);
        if (!hasText(text)) {
            throw new ImportFailure(422, "no_extractable_text");
        }
        var segments = new ArrayList<Segment>();
        if (format == ImportPolicy.Format.TXT) {
            segments.add(segment(0, 0, text.length(), locator("LINES", "lines1-" + lineCount(text), 1L,
                    (long) lineCount(text), null, null, null, null, null, null, null)));
        } else {
            var headings = new ArrayList<Heading>();
            Pattern heading = Pattern.compile("^ {0,3}#{1,6}[ \\t]+(.+?)(?:[ \\t]+#+[ \\t]*)?$");
            Character fence = null;
            int fenceSize = 0, line = 1;
            for (int start = 0; start < text.length(); line++) {
                int end = text.indexOf('\n', start);
                if (end < 0) {
                    end = text.length();
                }
                String value = text.substring(start, end), stripped = value.stripLeading();
                int run = 0;
                if (!stripped.isEmpty() && (stripped.charAt(0) == '`' || stripped.charAt(0) == '~')) {
                    while (run < stripped.length() && stripped.charAt(run) == stripped.charAt(0)) {
                        run++;
                    }
                }
                if (fence != null) {
                    if (run >= fenceSize && stripped.charAt(0) == fence && stripped.substring(run).isBlank()) {
                        fence = null;
                    }
                } else if (run >= 3 && value.length() - stripped.length() <= 3) {
                    fence = stripped.charAt(0);
                    fenceSize = run;
                } else {
                    Matcher m = heading.matcher(value);
                    if (m.matches()) {
                        String title = m.group(1);
                        if (title.length() > 2000) {
                            throw new ImportFailure(413, "segment_limit");
                        }
                        headings.add(new Heading(start, line, title));
                    }
                }
                start = end == text.length() ? end : end + 1;
            }
            if (headings.isEmpty() || headings.get(0).offset != 0) {
                headings.add(0, new Heading(0, 1, null));
            }
            for (int i = 0; i < headings.size(); i++) {
                Heading h = headings.get(i);
                int end = i + 1 < headings.size() ? headings.get(i + 1).offset : text.length();
                long last = i + 1 < headings.size() ? headings.get(i + 1).line - 1 : lineCount(text);
                segments.add(segment(i, h.offset, end, locator("MARKDOWN", "lines" + h.line + "-" + last, (long) h.line,
                        last, null, null, null, null, null, null, h.title)));
            }
        }
        return result("JDK-UTF8", Runtime.version() + " / DURI-IMPORT-TEXT-1", text, segments,
                List.of("EXTRACTION_NOT_EXPERT_REVIEW"), null, 0, 0, 0, 0, 0);
    }
    private record Heading(int offset, int line, String title) {
    }
    static int lineCount(String text) {
        int n = 1;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n' && i + 1 < text.length()) {
                n++;
            }
        }
        return n;
    }
    static boolean hasText(String text) {
        return text.codePoints().anyMatch(c -> !Character.isWhitespace(c) && !Character.isSpaceChar(c));
    }
    static Locator locator(String kind, String display, Long lineStart, Long lineEnd, Long pageStart, Long pageEnd,
            Long paragraph, Long table, Long row, Long cell, String heading) {
        return new Locator(kind, display, lineStart, lineEnd, pageStart, pageEnd, paragraph, table, row, cell, heading);
    }
    static Segment segment(long id, int start, int end, Locator locator) {
        if (start < 0 || end <= start) {
            throw new ImportFailure(422, "no_extractable_text");
        }
        return new Segment(id, (long) start, (long) end, locator);
    }
    static Extraction result(String parser, String version, String text, List<Segment> segments,
            Collection<String> warnings, Long pages, long paragraphs, long tables, long cells, long entries,
            long inflated) {
        ImportPolicy.textLimit(text);
        if (segments.size() > ImportPolicy.SEGMENTS) {
            throw new ImportFailure(413, "segment_limit");
        }
        if (!hasText(text) || segments.isEmpty()) {
            throw new ImportFailure(422, "no_extractable_text");
        }
        for (Segment s : segments) {
            if (s.start() < 0 || s.end() > text.length() || s.end() <= s.start()) {
                throw new ImportFailure(422, "unsafe_document");
            }
        }
        return new Extraction(parser, version, ImportPolicy.NORMALIZATION, text, ImportPolicy.sha(text),
                List.copyOf(segments), List.copyOf(new LinkedHashSet<>(warnings)),
                new Counters((long) text.length(), (long) text.getBytes(StandardCharsets.UTF_8).length,
                        (long) segments.size(), pages, paragraphs, tables, cells, entries, inflated),
                false);
    }
}
