package ctu.project.duricare.knowledge.importing.ai.dto;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.ai.service.AiCanonical;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportChunking;

import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.BLOCK_IDS;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.BLOCK_NOT_SELECTED;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.BLOCK_RANGE_ORDER;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.EMPTY_EXCERPT;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.EMPTY_OUTPUT;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.EXCERPT_LIMIT;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.FINISH_NOT_STOP;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.ITEM_FIELDS;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.JSON_INVALID;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.LOCATOR_LIMIT;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.OUTCOME_OR_COUNT;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.OUTPUT_BYTES_LIMIT;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.RATIONALE_INVALID;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.RESULT_BYTES_LIMIT;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.RESULT_SERIALIZATION;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.REVIEW_FLAGS_INVALID;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.ROOT_FIELDS;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.SCHEMA_VERSION;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.SOURCE_RECONSTRUCTION;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.SPAN_LIMIT;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.STAGE_INVALID;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.TITLE_INVALID;
import static ctu.project.duricare.knowledge.importing.ai.exception.AiFailure.Diagnostic.TOPIC_INVALID;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Extraction;
import static ctu.project.duricare.knowledge.importing.dto.ImportDtos.Span;

/** Exact OUTPUT-SCHEMA + UTF16/range semantics. No partial acceptance of invalid output. */
public final class AiOutput {
    public static final Set<String> TOPICS = Set.of("IRRIGATION", "FERTILIZATION", "GENERAL");
    public static final Set<String> STAGES = Set.of("KIEN_THIET_CO_BAN", "XIET_NUOC", "RA_HOA", "DAU_TRAI",
            "PHAT_TRIEN_TRAI", "TRUOC_THU_HOACH", "CHIN_THU_HOACH");
    public static final Set<String> FLAGS = Set.of("CONDITIONS_REVIEW", "UNITS_REVIEW", "TABLE_REVIEW",
            "EXTRACTION_REVIEW", "STAGE_UNCERTAIN", "TOPIC_UNCERTAIN", "CONTINUATION_REVIEW", "HEADER_FOOTER_REVIEW");
    public record Suggestion(UUID suggestionId, UUID clientChunkKey, String title, String topic, String stage,
            String originalExcerpt, String content, String locator, List<Span> selectedSpans, String locatorStatus,
            String rationale, List<String> reviewFlags) {
    }
    public record Coverage(String selectedFirstBlockId, String selectedLastBlockId, int selectedUtf16,
            int consideredBlocks, int suggestedBlocks, int unselectedDocumentUtf16) {
    }
    public record Result(List<Suggestion> suggestions, Coverage coverage, List<String> warnings) {
    }
    private AiOutput() {
    }
    public static Result validate(byte[] content, String finish, Extraction e, AiBlocks.Selected selected) {
        if (!"stop".equals(finish)) {
            throw new AiFailure(400, "invalid_output", FINISH_NOT_STOP);
        }
        if (content == null || content.length == 0) {
            throw new AiFailure(400, "invalid_output", EMPTY_OUTPUT);
        }
        AiFailure.Diagnostic diagnostic = content.length > 98304 ? OUTPUT_BYTES_LIMIT : JSON_INVALID;
        try {
            var root = AiCanonical.parse(content, 98304);
            diagnostic = ROOT_FIELDS;
            AiCanonical.fields(root, "schemaVersion", "outcome", "suggestions");
            diagnostic = SCHEMA_VERSION;
            AiProtocol.fixed(root, "schemaVersion", "KIA-OUTPUT-1");
            diagnostic = OUTCOME_OR_COUNT;
            String outcome = AiProtocol.text(root, "outcome");
            var items = root.get("suggestions");
            if (!items.isArray() || items.size() > 20 || !Set.of("SUGGESTIONS", "NO_SUGGESTIONS").contains(outcome)
                    || outcome.equals("NO_SUGGESTIONS") != items.isEmpty()) {
                throw new AiFailure(400, "invalid_output");
            }
            List<Suggestion> result = new ArrayList<>();
            int last = -1, covered = 0;
            for (JsonNode item : items) {
                diagnostic = ITEM_FIELDS;
                AiCanonical.fields(item, "firstBlockId", "lastBlockId", "title", "topic", "stage", "rationale",
                        "reviewFlags");
                diagnostic = BLOCK_IDS;
                String first = AiProtocol.text(item, "firstBlockId"), end = AiProtocol.text(item, "lastBlockId");
                diagnostic = BLOCK_NOT_SELECTED;
                int lo = AiBlocks.index(selected.blocks(), first), hi = AiBlocks.index(selected.blocks(), end);
                diagnostic = BLOCK_RANGE_ORDER;
                if (lo > hi || lo <= last) {
                    throw new AiFailure(400, "invalid_output");
                }
                last = hi;
                covered += hi - lo + 1;
                diagnostic = TITLE_INVALID;
                String title = limited(item, "title", 200);
                diagnostic = RATIONALE_INVALID;
                String rationale = limited(item, "rationale", 300);
                diagnostic = TOPIC_INVALID;
                String topic = taxonomy(item.get("topic"), TOPICS);
                diagnostic = STAGE_INVALID;
                String stage = taxonomy(item.get("stage"), STAGES);
                diagnostic = REVIEW_FLAGS_INVALID;
                var flags = item.get("reviewFlags");
                if (!flags.isArray() || flags.size() > 8) {
                    throw new AiFailure(400, "invalid_output");
                }
                Set<String> reviews = new TreeSet<>();
                for (var f : flags) {
                    if (!f.isString() || !FLAGS.contains(f.asString()) || !reviews.add(f.asString())) {
                        throw new AiFailure(400, "invalid_output");
                    }
                }
                if (topic == null) {
                    reviews.add("TOPIC_UNCERTAIN");
                }
                if (stage == null) {
                    reviews.add("STAGE_UNCERTAIN");
                }
                diagnostic = SOURCE_RECONSTRUCTION;
                for (var block : selected.blocks().subList(lo, hi + 1)) {
                    reviews.addAll(block.flags());
                    if ("PDF_PAGE".equals(e.segments().get((int) block.segmentId()).locator().kind())) {
                        reviews.add("EXTRACTION_REVIEW");
                    }
                }
                var spans = AiBlocks.spans(e, selected.blocks(), first, end);
                String text = ImportChunking.content(e, spans), locator = ImportChunking.locator(e, spans);
                diagnostic = EMPTY_EXCERPT;
                if (text.isBlank()) {
                    throw new AiFailure(400, "invalid_output");
                }
                diagnostic = EXCERPT_LIMIT;
                if (text.length() > 8000) {
                    throw new AiFailure(400, "invalid_output");
                }
                diagnostic = SPAN_LIMIT;
                if (spans.size() > 100) {
                    throw new AiFailure(400, "invalid_output");
                }
                diagnostic = LOCATOR_LIMIT;
                if (locator.length() > 500) {
                    throw new AiFailure(400, "invalid_output");
                }
                if (spans.size() > 1) {
                    reviews.add("CONTINUATION_REVIEW");
                }
                result.add(new Suggestion(UUID.randomUUID(), UUID.randomUUID(), title, topic, stage, text, text,
                        locator, spans, "EXACT_SPAN", rationale, List.copyOf(reviews)));
            }
            var value = new Result(
                    List.copyOf(result), new Coverage(selected.range().firstBlockId(), selected.range().lastBlockId(),
                            selected.utf16(), selected.blocks().size(), covered, e.text().length() - selected.utf16()),
                    e.warnings());
            diagnostic = RESULT_SERIALIZATION;
            byte[] encoded = AiCanonical.bytes(value);
            diagnostic = RESULT_BYTES_LIMIT;
            if (encoded.length > 262144) {
                throw new AiFailure(400, "invalid_output");
            }
            return value;
        } catch (AiFailure | ImportFailure invalid) {
            throw new AiFailure(400, "invalid_output", diagnostic);
        }
    }
    private static String taxonomy(JsonNode n, Set<String> allowed) {
        if (n != null && n.isNull()) {
            return null;
        }
        if (n == null || !n.isString() || !allowed.contains(n.asString())) {
            throw new AiFailure(400, "invalid_output");
        }
        return n.asString();
    }
    private static String limited(JsonNode n, String key, int max) {
        String raw = AiProtocol.text(n, key);
        String s = raw.strip();
        if (raw.length() > max || s.isEmpty() || s.length() > max) {
            throw new AiFailure(400, "invalid_output");
        }
        return s;
    }
}
