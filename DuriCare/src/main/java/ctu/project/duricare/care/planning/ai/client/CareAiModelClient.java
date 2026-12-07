package ctu.project.duricare.care.planning.ai.client;

import java.util.concurrent.atomic.AtomicBoolean;

public interface CareAiModelClient {
    record Reply(String disposition, String content, String model, Long inputTokens, Long outputTokens) {
    }

    Reply generate(String envelope, AtomicBoolean cancelled);
}
