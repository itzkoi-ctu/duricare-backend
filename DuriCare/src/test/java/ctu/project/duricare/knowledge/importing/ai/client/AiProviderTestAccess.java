package ctu.project.duricare.knowledge.importing.ai.client;

import java.time.Duration;

public final class AiProviderTestAccess {
    private AiProviderTestAccess() {
    }
    public static AiProvider create(String key, String base, Duration deadline) {
        return new AiProvider(key, base, deadline);
    }
}
