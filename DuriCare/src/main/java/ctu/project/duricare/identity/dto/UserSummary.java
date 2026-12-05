package ctu.project.duricare.identity.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;

@JsonInclude(JsonInclude.Include.ALWAYS)
public record UserSummary(Long id, String email, Role role, Long farmId) {
    public static UserSummary from(User user) {
        return new UserSummary(user.getId(), user.getEmail(), user.getRole(), user.getFarmId());
    }
}
