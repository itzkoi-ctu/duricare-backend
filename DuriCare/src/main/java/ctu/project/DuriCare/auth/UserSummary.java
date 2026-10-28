package ctu.project.DuriCare.auth;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record UserSummary(Long id, String email, Role role, Long farmId) {
    public static UserSummary from(User user) {
        return new UserSummary(user.getId(), user.getEmail(), user.getRole(), user.getFarmId());
    }
}
