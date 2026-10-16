package ctu.project.DuriCare.auth;

public record LoginResponse(String accessToken, UserSummary user) {
    @Override
    public String toString() {
        return "LoginResponse[accessToken redacted]";
    }
}
