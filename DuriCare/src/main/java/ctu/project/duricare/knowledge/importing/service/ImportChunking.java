package ctu.project.duricare.knowledge.importing.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.StringJoiner;

import ctu.project.duricare.knowledge.importing.exception.ImportFailure;

import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Extraction;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Locator;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.ProposedChunk;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Segment;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Span;

/** Deterministic structure/line boundaries only. No language model or authority inference. */
public final class ImportChunking {
    public record Proposal(String status, List<ProposedChunk> chunks) {
    }
    private ImportChunking() {
    }
    public static Proposal propose(Extraction extraction) {
        List<List<Span>> groups = new ArrayList<>();
        List<Span> current = new ArrayList<>();
        int[] lines = linePrefix(extraction.text());
        for (Segment segment : extraction.segments()) {
            int start = segment.start().intValue(), end = segment.end().intValue();
            List<Span> atoms = new ArrayList<>();
            if (end - start <= 8000) {
                atoms.add(new Span(segment.id(), (long) start, (long) end));
            } else {
                for (int from = start; from < end;) {
                    int newline = extraction.text().indexOf('\n', from);
                    int to = newline < 0 || newline >= end ? end : newline + 1;
                    if (to - from > 8000 && extraction.text().substring(from, to).strip().length() > 8000) {
                        return manual();
                    }
                    atoms.add(new Span(segment.id(), (long) from, (long) to));
                    from = to;
                }
            }
            for (Span atom : atoms) {
                List<Span> candidate = append(current, atom);
                if (!current.isEmpty() && (rawLength(candidate) > 8000 || candidate.size() > 100
                        || locator(extraction, candidate, lines).length() > 500)) {
                    groups.add(current);
                    current = new ArrayList<>();
                    candidate = append(current, atom);
                }
                if (rawLength(candidate) > 8000 && content(extraction, candidate).length() > 8000
                        || locator(extraction, candidate, lines).length() > 500) {
                    return manual();
                }
                current = candidate;
                if (rawLength(current) >= 6000) {
                    groups.add(current);
                    current = new ArrayList<>();
                }
                if (groups.size() > 20) {
                    return manual();
                }
            }
        }
        if (!current.isEmpty()) {
            groups.add(current);
        }
        var result = new ArrayList<ProposedChunk>();
        for (List<Span> spans : groups) {
            String content = content(extraction, spans);
            if (content.isEmpty()) {
                continue;
            }
            String heading = extraction.segments().get(spans.get(0).segmentId().intValue()).locator().heading();
            String title = heading != null && !heading.isBlank() && heading.length() <= 200
                    ? heading.strip()
                    : String.format(Locale.ROOT, "Đoạn %02d", result.size() + 1);
            result.add(new ProposedChunk((long) result.size(), title, null, null, content, content,
                    locator(extraction, spans, lines), List.copyOf(spans)));
        }
        if (result.isEmpty() || result.size() > 20) {
            return manual();
        }
        return new Proposal("PROPOSED", List.copyOf(result));
    }
    private static Proposal manual() {
        return new Proposal("MANUAL_REQUIRED", List.of());
    }
    private static long rawLength(List<Span> spans) {
        long n = Math.max(0, spans.size() - 1);
        for (Span s : spans) {
            n += s.end() - s.start();
        }
        return n;
    }
    private static int[] linePrefix(String text) {
        int[] prefix = new int[text.length() + 1];
        for (int i = 0; i < text.length(); i++) {
            prefix[i + 1] = prefix[i] + (text.charAt(i) == '\n' ? 1 : 0);
        }
        return prefix;
    }
    private static List<Span> append(List<Span> input, Span next) {
        var result = new ArrayList<>(input);
        if (!result.isEmpty()) {
            Span last = result.get(result.size() - 1);
            if (last.segmentId().equals(next.segmentId()) && last.end().equals(next.start())) {
                result.set(result.size() - 1, new Span(last.segmentId(), last.start(), next.end()));
                return result;
            }
        }
        result.add(next);
        return result;
    }
    public static void validateSpans(Extraction value, List<Span> spans) {
        if (spans == null || spans.size() > 100) {
            throw new ImportFailure(400, "invalid_binding");
        }
        long previous = -1;
        for (Span span : spans) {
            if (span == null || span.segmentId() == null || span.start() == null || span.end() == null
                    || span.segmentId() < 0 || span.segmentId() >= value.segments().size()) {
                throw new ImportFailure(400, "invalid_binding");
            }
            Segment segment = value.segments().get(span.segmentId().intValue());
            if (span.start() < segment.start() || span.end() > segment.end() || span.end() <= span.start()
                    || span.start() < previous) {
                throw new ImportFailure(400, "invalid_binding");
            }
            if (span.start() > 0 && Character.isLowSurrogate(value.text().charAt(span.start().intValue()))
                    || span.end() < value.text().length()
                            && Character.isLowSurrogate(value.text().charAt(span.end().intValue()))) {
                throw new ImportFailure(400, "invalid_binding");
            }
            previous = span.end();
        }
    }
    public static String content(Extraction value, List<Span> spans) {
        var join = new StringJoiner("\n");
        for (Span span : spans) {
            join.add(value.text().substring(span.start().intValue(), span.end().intValue()));
        }
        return join.toString().strip();
    }
    public static String locator(Extraction value, List<Span> spans) {
        return locator(value, spans, linePrefix(value.text()));
    }
    private static String locator(Extraction value, List<Span> spans, int[] prefix) {
        if (spans.isEmpty()) {
            return "";
        }
        List<Locator> locs = spans.stream().map(s -> value.segments().get(s.segmentId().intValue()).locator()).toList();
        if (locs.stream().allMatch(l -> Set.of("LINES", "MARKDOWN").contains(l.kind()))) {
            int first = spans.get(0).start().intValue(), last = spans.get(spans.size() - 1).end().intValue();
            long start = 1L + prefix[first], end = 1L + prefix[last];
            if (last > 0 && value.text().charAt(last - 1) == '\n') {
                end--;
            }
            return "lines" + start + "-" + Math.max(start, end);
        }
        if (locs.stream().allMatch(l -> "PDF_PAGE".equals(l.kind()))) {
            long first = locs.get(0).pageStart(), last = locs.get(locs.size() - 1).pageEnd();
            return first == last ? "page" + first : "pages" + first + "-" + last;
        }
        if (locs.stream().allMatch(l -> "DOCX_PARAGRAPH".equals(l.kind()))) {
            long first = locs.get(0).paragraph(), last = locs.get(locs.size() - 1).paragraph();
            return first == last ? "paragraph" + first : "paragraphs" + first + "-" + last;
        }
        return String.join("; ", new LinkedHashSet<>(locs.stream().map(Locator::display).toList()));
    }
    public static long omitted(Extraction value, List<? extends Collection<Span>> all) {
        var intervals = new ArrayList<Span>();
        all.forEach(intervals::addAll);
        intervals.sort(Comparator.comparingLong(Span::start));
        long covered = 0, start = -1, end = -1;
        for (Span s : intervals) {
            if (start < 0) {
                start = s.start();
                end = s.end();
            } else if (s.start() <= end) {
                end = Math.max(end, s.end());
            } else {
                covered += end - start;
                start = s.start();
                end = s.end();
            }
        }
        if (start >= 0) {
            covered += end - start;
        }
        return value.text().length() - covered;
    }
}
