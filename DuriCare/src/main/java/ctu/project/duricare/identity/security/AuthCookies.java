package ctu.project.duricare.identity.security;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

@Component
public class AuthCookies {
    public static final String REFRESH_COOKIE = "refreshToken";
    private final boolean secure;
    private final String sameSite;

    public AuthCookies(@Value("${auth.refresh-cookie-secure:true}") boolean secure,
            @Value("${auth.cookie-same-site:Lax}") String sameSite) {
        this.secure = secure;
        this.sameSite = validateSameSite(sameSite, secure);
    }

    static String validateSameSite(String value, boolean secure) {
        String normalized = switch (value.toLowerCase(Locale.ROOT)) {
            case "none" -> "None";
            case "lax" -> "Lax";
            case "strict" -> "Strict";
            default -> throw new IllegalArgumentException("Invalid auth.cookie-same-site");
        };
        if (normalized.equals("None") && !secure) {
            throw new IllegalArgumentException("SameSite=None requires Secure cookies");
        }
        return normalized;
    }

    public ResponseCookie issue(String token, Instant expiresAt) {
        return cookie(token, Duration.ofSeconds(Math.max(0, Duration.between(Instant.now(), expiresAt).getSeconds())));
    }

    public ResponseCookie clear() {
        return cookie("", Duration.ZERO);
    }

    private ResponseCookie cookie(String value, Duration maxAge) {
        return ResponseCookie.from(REFRESH_COOKIE, value).httpOnly(true).secure(secure).sameSite(sameSite)
                .path("/api/auth").maxAge(maxAge).build();
    }
}
