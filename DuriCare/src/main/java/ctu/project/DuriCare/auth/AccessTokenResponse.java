package ctu.project.DuriCare.auth;

public record AccessTokenResponse(String accessToken) {
    @Override
    public String toString() {
        return "AccessTokenResponse[accessToken redacted]";
    }
}
