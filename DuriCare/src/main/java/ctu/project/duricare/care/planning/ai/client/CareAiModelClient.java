package ctu.project.duricare.care.planning.ai.client;

import java.util.concurrent.atomic.AtomicBoolean;

import ctu.project.duricare.care.planning.ai.service.CareAiOutputDiagnostic;

public interface CareAiModelClient {
    record Reply(String disposition, String content, String model, Long inputTokens, Long outputTokens,
            CareAiOutputDiagnostic diagnostic) {
        public Reply(String disposition, String content, String model, Long inputTokens, Long outputTokens) {
            this(disposition, content, model, inputTokens, outputTokens, null);
        }
    }

    Reply generate(String envelope, AtomicBoolean cancelled);
}
