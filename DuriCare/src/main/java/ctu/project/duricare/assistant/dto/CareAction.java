package ctu.project.duricare.assistant.dto;

/** A generic form-entry affordance, never a care command, scope or evidence receipt. */
public record CareAction(String schemaVersion, String kind, Integer windowDays) {
    public static final String SCHEMA_VERSION = "CHAT-CARE-1";
    public static final String OPEN_CARE_PLANNER = "OPEN_CARE_PLANNER";

    public CareAction {
        if (!SCHEMA_VERSION.equals(schemaVersion) || !OPEN_CARE_PLANNER.equals(kind)
                || windowDays != null && (windowDays < 1 || windowDays > 30)) {
            throw new IllegalArgumentException("Invalid care preparation descriptor");
        }
    }

    public static CareAction openPlanner(Integer days) {
        return new CareAction(SCHEMA_VERSION, OPEN_CARE_PLANNER, days);
    }
}
