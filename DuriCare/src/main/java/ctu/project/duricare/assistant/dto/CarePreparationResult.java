package ctu.project.duricare.assistant.dto;

import java.util.List;

/** Model-facing preparation result contains no identities, farm data or mutable authority. */
public record CarePreparationResult(List<CareAction> careActions, String error) {
    public static final String UNAVAILABLE_JSON =
            "{\"careActions\":[],\"error\":\"CARE_PREPARATION_UNAVAILABLE\"}";

    public CarePreparationResult {
        careActions = List.copyOf(careActions);
        if (careActions.size() > 1 || error != null && !careActions.isEmpty()) {
            throw new IllegalArgumentException("Invalid care preparation result");
        }
    }
}
