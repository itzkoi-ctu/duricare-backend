package ctu.project.duricare.identity.expert.dto;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import ctu.project.duricare.identity.expert.entity.VerificationStatus;

public final class ExpertDtos {
    private ExpertDtos() {
    }

    public record CreateRequest(@NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 12, max = 72) String initialPassword, @NotBlank @Size(max = 200) String fullName,
            @Size(max = 300) String affiliation, @NotBlank @Size(max = 4000) String specialties) {
        public CreateRequest {
            if (email != null) {
                email = email.strip().toLowerCase(Locale.ROOT);
            }
        }

        @Override
        public String toString() {
            return "CreateRequest[credentials redacted]";
        }
    }

    public record TransitionRequest(@NotNull @PositiveOrZero Long version, @NotBlank @Size(max = 4000) String reason) {
    }

    public record ProfileResponse(Long id, Long userId, String email, boolean enabled, String role, String fullName,
            String affiliation, String specialties, VerificationStatus verificationStatus, String verificationNote,
            Long verifiedBy, Instant verifiedAt, Long suspendedBy, Instant suspendedAt, String suspensionReason,
            Instant createdAt, Instant updatedAt, long version) {
    }

    public record ProfilePage(List<ProfileResponse> content, int page, int size, long totalElements, int totalPages) {
    }
}
