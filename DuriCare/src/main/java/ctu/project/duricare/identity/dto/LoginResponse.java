package ctu.project.duricare.identity.dto;

public record LoginResponse(String accessToken, UserSummary user) {
    @Override
    public String toString() {
        return "LoginResponse[accessToken redacted]";
    }
}
