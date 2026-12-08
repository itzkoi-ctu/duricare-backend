package ctu.project.duricare.care.planning.ai.service;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.service.CareValue;

/** One deterministic index for prompt binding and output membership. Never reads model-supplied authority. */
public final class CareAiEvidenceIndex {
    private CareAiEvidenceIndex() {
    }

    public static Set<String> handles(JsonNode context) {
        var handles = new LinkedHashSet<String>();
        for (String name : new String[]{"sources", "observations", "history"}) {
            JsonNode items = context == null ? null : context.get(name);
            if (items == null || !items.isArray()) {
                throw new CareAiFailure(422, "CCPA_NEEDS_INPUT");
            }
            for (var item : items) {
                if (!item.isObject() || !item.hasNonNull("handle") || !item.get("handle").isString()) {
                    throw new CareAiFailure(422, "CCPA_NEEDS_INPUT");
                }
                handles.add(CareValue.text(item.get("handle").asString(), "handle", 1000));
                if (handles.size() > 128) {
                    throw new CareAiFailure(422, "CCPA_NEEDS_INPUT");
                }
            }
        }
        return Collections.unmodifiableSet(handles);
    }
}
