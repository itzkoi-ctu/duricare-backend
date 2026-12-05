package ctu.project.duricare.assistant.dto;

import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AgentAskRequest(@NotBlank @Size(max = 4000) String question, UUID conversationId,
        @Size(max = 128) String zoneCode) {
    public AgentAskRequest(String question) {
        this(question, null, null);
    }
}
