package ctu.project.duricare.identity.dto;

public record AccessTokenResponse(String accessToken) {
    @Override
    public String toString() {
        return "AccessTokenResponse[accessToken redacted]";
    }
}
