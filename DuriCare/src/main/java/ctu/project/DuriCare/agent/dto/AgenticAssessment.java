package ctu.project.DuriCare.agent.dto;

public record AgenticAssessment(boolean needsAlert, String severity, String explanation) {
}
