package ctu.project.duricare.identity.security;

import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

/** Test-only bridge; production Bean method remains package-private. */
public final class SecurityConfigTestAccess {
    private SecurityConfigTestAccess() {
    }
    public static UrlBasedCorsConfigurationSource cors(SecurityConfig config, String origins) {
        return config.corsConfigurationSource(origins);
    }
}
