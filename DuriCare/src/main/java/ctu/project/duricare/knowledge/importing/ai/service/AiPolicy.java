package ctu.project.duricare.knowledge.importing.ai.service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import ctu.project.duricare.knowledge.importing.ai.dto.AiBlocks;
import ctu.project.duricare.knowledge.importing.ai.dto.AiOutput;
import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.dto.ImportDtos.Extraction;

public final class AiPolicy {
    public static final String MODEL = "deepseek-flash";
    public static final String POLICY_HASH = AiCanonical.hash("POLICY",
            Map.ofEntries(Map.entry("version", "KIA-BUDGET-1"), Map.entry("model", MODEL), Map.entry("maxAttempts", 3),
                    Map.entry("wallSeconds", 300), Map.entry("inputBytes", 32768), Map.entry("outputTokens", 4096),
                    Map.entry("temperature", 0), Map.entry("reservationUsd", "0.075000"),
                    Map.entry("featureJobsPerDay", 20), Map.entry("actorJobsPerDay", 6), Map.entry("previewJobs", 3),
                    Map.entry("globalQueue", 10), Map.entry("globalFlights", 1), Map.entry("actorFlights", 1),
                    Map.entry("httpSeconds", 60), Map.entry("connectSeconds", 3), Map.entry("responseBytes", 262144),
                    Map.entry("contentBytes", 98304), Map.entry("selectionUtf16", 16000),
                    Map.entry("selectionBlocks", 320), Map.entry("maxSuggestions", 20),
                    Map.entry("maxChunkUtf16", 8000), Map.entry("maxSpans", 100), Map.entry("maxLocatorUtf16", 500),
                    Map.entry("thinking", "disabled"), Map.entry("tools", "none"),
                    Map.entry("systemSha256", AiCanonical.textHash(system()))));
    private AiPolicy() {
    }
    public static String system() {
        try (var in = AiPolicy.class.getResourceAsStream("/knowledge-import-ai-system.txt")) {
            return new String(Objects.requireNonNull(in).readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new AiFailure(503, "ai_provider_unavailable");
        }
    }
    public static String envelope(Extraction e, AiBlocks.Selected s) {
        var blocks = s
                .blocks().stream().map(b -> Map.of("id", b.id(), "text", e.text().substring(b.start(), b.end()),
                        "sourceKind", e.segments().get((int) b.segmentId()).locator().kind(), "reviewFlags", b.flags()))
                .toList();
        String user = AiCanonical.canonical(Map.of("schemaVersion", "KIA-OUTPUT-1", "blockMapVersion", "KIA-BLOCK-1",
                "allowedTopics", AiOutput.TOPICS.stream().sorted().toList(), "allowedStages",
                AiOutput.STAGES.stream().sorted().toList(), "allowedReviewFlags",
                AiOutput.FLAGS.stream().sorted().toList(), "selection", s.range(), "unselectedDocumentUtf16",
                e.text().length() - s.utf16(), "blocks", blocks));
        messages(user, false);
        return user;
    }
    public static List<Map<String, String>> messages(String envelope, boolean repair) {
        String system = system() + (repair
                ? "\nReturn one valid json for the SAME scope. Use inclusive ranges in source order, no shared block or endpoint. No previous output is included."
                : "");
        var messages = List.of(Map.of("role", "system", "content", system),
                Map.of("role", "user", "content", envelope));
        if (AiCanonical.bytes(messages).length > 32768) {
            throw new AiFailure(413, "selection_too_large");
        }
        return messages;
    }
    /** C0 binds actual provider/model metadata, not mutable progress or apply eligibility. */
    public static String resultHash(Object result, String returnedModel) {
        var provider = new LinkedHashMap<String, Object>();
        provider.put("name", "DEEPSEEK");
        provider.put("requestedModel", MODEL);
        provider.put("returnedModel", returnedModel);
        return AiCanonical.hash("RESULT", Map.of("provider", provider, "result", result));
    }
}
