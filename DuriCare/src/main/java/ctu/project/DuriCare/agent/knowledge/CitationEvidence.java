package ctu.project.DuriCare.agent.knowledge;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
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
    private static final Pattern CITATION = Pattern.compile("Căn cứ:\\s*([^\\r\\n]+?)\\s*\\(tầng\\s+[^)]+\\)", Pattern.CASE_INSENSITIVE);
    private final Set<String> sources = ConcurrentHashMap.newKeySet();
    private final java.util.concurrent.atomic.AtomicInteger retrievals = new java.util.concurrent.atomic.AtomicInteger();

    public void record(List<KnowledgeHit> hits) {
        retrievals.incrementAndGet();
        for (var hit : hits) sources.add(hit.sourceName() == null ? UNKNOWN_SOURCE : hit.sourceName());
    }

    public boolean hasNoKnowledge() {
        return retrievals.get() > 0 && sources.isEmpty();
    }

    public void check(String answer, String modelUsed) {
        if (answer == null) return;
        var matcher = CITATION.matcher(answer);
        while (matcher.find()) {
            String source = matcher.group(1).replace("**", "").trim();
            if (sources.stream().noneMatch(s -> s.equalsIgnoreCase(source)))
                log.warn("Agent grounding warning reason=citation_not_in_tool_output modelUsed={} sourceName={}", modelUsed, source);
        }
    }
}
