package ctu.project.duricare.identity.owner.dto;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

public final class OwnerDtos {
    private OwnerDtos() {
    }
    public record CreateRequest(@NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 12, max = 72) String initialPassword, @NotNull @Positive Long farmId) {
        public CreateRequest {
            email = email == null ? null : email.strip().toLowerCase(Locale.ROOT);
        }
        @Override
        public String toString() {
            return "CreateOwnerRequest[credentials redacted]";
        }
    }
    public record StatusRequest(@NotNull @PositiveOrZero Long version, @NotNull Boolean enabled,
            @NotBlank @Size(max = 4000) String reason) {
        public StatusRequest {
            reason = reason == null ? null : reason.strip();
        }
    }
    public record OwnerResponse(Long id, String email, String role, Long farmId, String farmName, boolean enabled,
            Instant createdAt, long version) {
    }
    public record OwnerPage(List<OwnerResponse> content, int page, int size, long totalElements, int totalPages) {
    }
    public record EventResponse(Long eventId, Long ownerUserId, Long actorUserId, String action, String reason,
            Boolean fromEnabled, boolean toEnabled, Long fromVersion, long version, Instant occurredAt) {
    }
    public record EventPage(List<EventResponse> content, int page, int size, long totalElements, int totalPages) {
    }
}
