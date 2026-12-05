package ctu.project.duricare.knowledge.importing.ai.config;

import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.ai.repository.AiStore;
import ctu.project.duricare.knowledge.importing.ai.service.AiRoleProfile;

/** Feature-only state. An OFF, unconfigured lane never touches its schema/provider. */
public final class AiReadiness {
    private final AiProperties properties;
    private final AiStore store;
    private volatile AiRoleProfile role;
    private volatile boolean healthy;
    public AiReadiness(AiProperties properties, AiStore store) {
        this.properties = properties;
        this.store = store;
    }
    public void initialize() {
        if (!properties.isEnabled() && properties.getDatabaseRoleProfile().equals("UNVERIFIED")) {
            return;
        }
        try {
            var checked = new AiRoleProfile(properties);
            checked.startup(store.jdbc, store.schema);
            role = checked;
            healthy = true;
        } catch (RuntimeException unavailable) {
            healthy = false;
            if (properties.isEnabled()) {
                throw new AiFailure(503, "ai_schema_not_ready");
            }
        }
    }
    public boolean healthy() {
        return healthy;
    }
    public boolean enabled() {
        return properties.isEnabled();
    }
    public void require(boolean dispatch) {
        if (dispatch && !enabled()) {
            throw new AiFailure(503, "ai_disabled");
        }
        if (!healthy) {
            throw new AiFailure(503, "ai_schema_not_ready");
        }
    }
    public void transaction() {
        require(false);
        role.transaction(store.jdbc);
    }
    public void failed() {
        healthy = false;
    }
}
