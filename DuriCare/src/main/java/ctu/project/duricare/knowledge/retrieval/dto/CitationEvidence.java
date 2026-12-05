package ctu.project.duricare.knowledge.retrieval.dto;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

import lombok.extern.slf4j.Slf4j;

/**
 * Per invocation, shared through trusted ToolContext even when callbacks run on worker threads.
 */
@Slf4j
public class CitationEvidence {
    public static final String CONTEXT_KEY = "duricare.citationEvidence";
    public static final String UNKNOWN_SOURCE = "chưa xác định nguồn";
    public static final String NO_KNOWLEDGE = "Hiện chưa có căn cứ trong cơ sở tri thức phù hợp để đánh giá câu hỏi này. "
            + "Tôi chưa thể đưa ra ngưỡng hoặc khuyến nghị canh tác. Cần bổ sung tài liệu phù hợp với giai đoạn và chủ đề trước khi đánh giá.";
    public static final String UNVERIFIED_CITATION = "Tôi chưa thể xác minh tên nguồn và tầng của trích dẫn trong câu trả lời này. "
            + "Vui lòng hỏi lại để tra cứu nguồn phù hợp; tôi chưa đưa ra khuyến nghị từ trích dẫn chưa được xác minh.";
    private static final Pattern HEADER = Pattern.compile("Căn cứ:", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern CITATION = Pattern.compile("Căn cứ:\\h*([^\\r\\n]+)\\h*\\(tầng\\h+([^\\r\\n)]+)\\)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private record Attribution(String source, String tier) {
    }
    private final Set<Attribution> sources = ConcurrentHashMap.newKeySet();
    private final AtomicInteger retrievals = new AtomicInteger();
    private volatile boolean currentRetrievalRequired;

    public void record(List<KnowledgeHit> hits) {
        retrievals.incrementAndGet();
        for (var hit : hits) {
            boolean unknown = hit.sourceName() == null || hit.sourceName().isBlank();
            var tier = unknown || hit.tier() == null ? KnowledgeEntry.Tier.UNKNOWN : hit.tier();
            sources.add(new Attribution(normalize(unknown ? UNKNOWN_SOURCE : hit.sourceName()),
                    tier.name().toLowerCase(Locale.ROOT)));
        }
    }

    public boolean hasNoKnowledge() {
        return retrievals.get() > 0 && sources.isEmpty();
    }

    public boolean hasCurrentRetrieval() {
        return retrievals.get() > 0;
    }

    public void requireCurrentRetrieval() {
        currentRetrievalRequired = true;
    }

    public boolean currentRetrievalRequired() {
        return currentRetrievalRequired && !hasCurrentRetrieval();
    }

    /** A historical attribution is not evidence for a fresh request. */
    public boolean needsCurrentRetrieval(String answer) {
        return !hasCurrentRetrieval() && answer != null
                && HEADER.matcher(Normalizer.normalize(answer, Normalizer.Form.NFC)).find();
    }

    public void check(String answer, String modelUsed) {
        if (answer == null) {
            return;
        }
        var matcher = CITATION.matcher(Normalizer.normalize(answer, Normalizer.Form.NFC));
        while (matcher.find()) {
            if (!sources.contains(new Attribution(normalize(matcher.group(1)), normalize(matcher.group(2))))) {
                log.warn(
                        "Agent grounding warning reason=citation_not_in_tool_output modelUsed={} sourceName={} tier={}",
                        modelUsed, matcher.group(1).trim(), matcher.group(2).trim());
            }
        }
    }

    /** Checks explicit attribution only; not claim relevance, entailment or missing citations. */
    public boolean hasUnsupportedCitations(String answer) {
        if (answer == null) {
            return false;
        }
        String text = Normalizer.normalize(answer, Normalizer.Form.NFC);
        long headers = HEADER.matcher(text).results().count();
        int parsed = 0;
        var matcher = CITATION.matcher(text);
        while (matcher.find()) {
            parsed++;
            if (!sources.contains(new Attribution(normalize(matcher.group(1)), normalize(matcher.group(2))))) {
                return true;
            }
        }
        // A malformed citation must not bypass the pair check by failing the parser.
        return headers != parsed;
    }

    private static String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFC).replace("**", "").strip().toLowerCase(Locale.ROOT);
    }
}
