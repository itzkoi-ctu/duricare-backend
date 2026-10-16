package ctu.project.DuriCare.agent.dto;

public record AgentAskRequest(
        @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 4000) String question,
        java.util.UUID conversationId,
        @jakarta.validation.constraints.Size(max = 128) String zoneCode) {
    public AgentAskRequest(String question) {
        this(question, null, null);
    }
}
