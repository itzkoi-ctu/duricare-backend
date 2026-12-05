package ctu.project.duricare.knowledge.importing.ai.dto;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.ai.service.AiCanonical;
import ctu.project.duricare.knowledge.importing.service.ImportChunking;

import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Extraction;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Segment;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Span;

/** Deterministic whole-line blocks; all excerpts/locators are reconstructed locally. */
public final class AiBlocks {
    public record Block(String id, int ordinal, long segmentId, int start, int end, String textSha256,
            boolean selectable, List<String> flags) {
    }
    public record Gap(int start, int end, String textSha256) {
    }
    public record SourceMap(String extractionIdentityHash, String textSha256, String normalization,
            String blockMapVersion, String blockMapHash, List<Block> blocks, List<Gap> gaps, Instant expiresAt) {
    }
    public record Selection(String firstBlockId, String lastBlockId) {
    }
    public record Selected(SourceMap map, Selection range, List<Block> blocks, String selectionHash, int utf16) {
    }
    private AiBlocks() {
    }
    public static SourceMap build(Extraction e, Instant expires) {
        if (e == null || e.text() == null || e.text().length() > 120000
                || !AiCanonical.textHash(e.text()).equals(e.textSha256()) || Boolean.TRUE.equals(e.truncated())) {
            throw new AiFailure(409, "stale_selection");
        }
        String identity = AiCanonical.hash("EXTRACTION", Map.of("textSha256", e.textSha256(), "parser", e.parser(),
                "parserVersion", e.parserVersion(), "normalization", e.normalization(), "segments", e.segments()));
        List<Block> blocks = new ArrayList<>();
        List<Gap> gaps = new ArrayList<>();
        int previous = 0;
        for (int segmentIndex = 0; segmentIndex < e.segments().size(); segmentIndex++) {
            Segment s = e.segments().get(segmentIndex);
            if (s.id() != segmentIndex || s.start() < previous || s.end() < s.start() || s.end() > e.text().length()) {
                throw new AiFailure(409, "stale_selection");
            }
            int start = Math.toIntExact(s.start()), end = Math.toIntExact(s.end());
            if (start > previous) {
                gaps.add(new Gap(previous, start, AiCanonical.textHash(e.text().substring(previous, start))));
            }
            int packedStart = start, packedEnd = start;
            for (int at = start; at < end;) {
                int lf = e.text().indexOf('\n', at), to = lf < 0 || lf >= end ? end : lf + 1;
                if (packedEnd > packedStart && to - packedStart > 1000) {
                    add(blocks, e, s, packedStart, packedEnd);
                    packedStart = at;
                }
                if (to - at > 1000) {
                    add(blocks, e, s, at, to);
                    packedStart = to;
                    packedEnd = to;
                } else {
                    packedEnd = to;
                }
                at = to;
            }
            if (packedEnd > packedStart) {
                add(blocks, e, s, packedStart, packedEnd);
            }
            previous = end;
        }
        if (previous < e.text().length()) {
            gaps.add(new Gap(previous, e.text().length(), AiCanonical.textHash(e.text().substring(previous))));
        }
        String hash = AiCanonical.hash("BLOCK_MAP", Map.of("extractionIdentityHash", identity, "blockMapVersion",
                "KIA-BLOCK-1", "blocks", blocks, "gaps", gaps));
        var result = new SourceMap(identity, e.textSha256(), e.normalization(), "KIA-BLOCK-1", hash,
                List.copyOf(blocks), List.copyOf(gaps), expires);
        if (AiCanonical.bytes(result).length > 1048576) {
            throw new AiFailure(413, "map_limit");
        }
        return result;
    }
    private static void add(List<Block> blocks, Extraction e, Segment s, int start, int end) {
        if (blocks.size() >= 4000) {
            throw new AiFailure(413, "map_limit");
        }
        String text = e.text().substring(start, end), hash = AiCanonical.textHash(text);
        List<String> flags = new ArrayList<>();
        boolean cell = "DOCX_CELL".equals(s.locator().kind());
        if (text.length() > 1000) {
            flags.add("EXTRACTION_REVIEW");
        }
        if (cell) {
            flags.add("TABLE_REVIEW");
        }
        blocks.add(new Block(String.format(Locale.ROOT, "b%06d-%s", blocks.size(), hash.substring(0, 16)),
                blocks.size(), s.id(), start, end, hash, text.length() <= 8000 && !cell, List.copyOf(flags)));
    }
    public static Selected select(SourceMap map, Selection range) {
        if (range == null) {
            throw new AiFailure(400, "invalid_range");
        }
        int first = index(map.blocks(), range.firstBlockId()), last = index(map.blocks(), range.lastBlockId());
        if (first > last) {
            throw new AiFailure(400, "invalid_range");
        }
        List<Block> selected = map.blocks().subList(first, last + 1);
        int units = selected.get(selected.size() - 1).end() - selected.get(0).start();
        if (selected.size() > 320 || units > 16000) {
            throw new AiFailure(413, "selection_too_large");
        }
        if (selected.stream().anyMatch(b -> !b.selectable())) {
            throw new AiFailure(400, "invalid_range");
        }
        String hash = AiCanonical.hash("SELECTION", Map.of("blockMapHash", map.blockMapHash(), "firstBlockId",
                range.firstBlockId(), "lastBlockId", range.lastBlockId()));
        return new Selected(map, range, List.copyOf(selected), hash, units);
    }
    static int index(List<Block> blocks, String id) {
        for (int i = 0; i < blocks.size(); i++) {
            if (blocks.get(i).id().equals(id)) {
                return i;
            }
        }
        throw new AiFailure(400, "invalid_range");
    }
    public static List<Span> spans(Extraction e, List<Block> selected, String first, String last) {
        int lo = index(selected, first), hi = index(selected, last);
        if (lo > hi) {
            throw new AiFailure(400, "invalid_range");
        }
        List<Span> spans = new ArrayList<>();
        for (Block b : selected.subList(lo, hi + 1)) {
            if (!b.selectable()) {
                throw new AiFailure(400, "invalid_range");
            }
            if (!spans.isEmpty() && spans.get(spans.size() - 1).segmentId() == b.segmentId()) {
                Span prev = spans.remove(spans.size() - 1);
                spans.add(new Span(prev.segmentId(), prev.start(), (long) b.end()));
            } else {
                spans.add(new Span(b.segmentId(), (long) b.start(), (long) b.end()));
            }
        }
        ImportChunking.validateSpans(e, spans);
        return List.copyOf(spans);
    }
}
