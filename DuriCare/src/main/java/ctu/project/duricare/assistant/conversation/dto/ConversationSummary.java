package ctu.project.duricare.assistant.conversation.dto;

import java.time.Instant;
import java.util.UUID;

public record ConversationSummary(UUID id, String zoneCode, String title, Instant createdAt, Instant updatedAt) {
}
