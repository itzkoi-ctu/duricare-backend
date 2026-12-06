package ctu.project.duricare.identity.security;

import java.net.URI;
import java.util.Arrays;
import java.util.List;

import jakarta.servlet.DispatcherType;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfFilter;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import ctu.project.duricare.identity.repository.UserRepository;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    UrlBasedCorsConfigurationSource corsConfigurationSource(@Value("${cors.allowed-origins}") String allowedOrigins) {
        List<String> origins = Arrays.stream(allowedOrigins.split(",")).map(String::strip).filter(s -> !s.isEmpty())
                .distinct().toList();
        if (origins.isEmpty()) {
            throw new IllegalArgumentException("cors.allowed-origins cannot be empty");
        }
        for (String origin : origins) {
            URI uri = URI.create(origin);
            if (origin.contains("*") || !("https".equals(uri.getScheme()) || "http".equals(uri.getScheme()))
                    || uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null
                    || uri.getFragment() != null || (uri.getPath() != null && !uri.getPath().isEmpty())) {
                throw new IllegalArgumentException("CORS requires explicit HTTP(S) origins without wildcard or path");
            }
        }
        CorsConfiguration cors = new CorsConfiguration();
        cors.setAllowedOrigins(origins);
        cors.setAllowCredentials(true);
        cors.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "HEAD"));
        cors.setAllowedHeaders(
                List.of("Authorization", "Content-Type", "Accept", "X-XSRF-TOKEN", "Cache-Control", "Idempotency-Key"));
        cors.setMaxAge(3600L);
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cors);
        return source;
    }

    @Bean
    @ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwtService, UserRepository users,
            UrlBasedCorsConfigurationSource corsConfigurationSource,
            @Value("${auth.csrf-cookie-secure:true}") boolean secureCookie,
            @Value("${auth.cookie-same-site:#{null}}") String sameSite) throws Exception {
        String cookieSameSite = AuthCookies.validateSameSite(sameSite == null ? "Lax" : sameSite, secureCookie);
        CookieCsrfTokenRepository csrfTokens = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfTokens.setCookieCustomizer(
                cookie -> cookie.httpOnly(false).secure(secureCookie).sameSite(cookieSameSite).path("/"));
        http.cors(cors -> cors.configurationSource(corsConfigurationSource))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(cache -> cache.requestCache(new NullRequestCache()))
                .csrf(csrf -> csrf.csrfTokenRepository(csrfTokens)
                        .csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler())
                        // Only cookie-authenticated operations need CSRF; bearer APIs do not.
                        .requireCsrfProtectionMatcher(request -> {
                            String path = request.getRequestURI().substring(request.getContextPath().length());
                            return CsrfFilter.DEFAULT_CSRF_MATCHER.matches(request)
                                    && (path.equals("/api/auth/refresh") || path.startsWith("/api/auth/refresh/")
                                            || path.equals("/api/auth/logout") || path.startsWith("/api/auth/logout/"));
                        }))
                .formLogin(form -> form.disable()).httpBasic(basic -> basic.disable())
                .logout(logout -> logout.disable())
                .exceptionHandling(errors -> errors.authenticationEntryPoint((request, response, exception) -> {
                    response.setStatus(401);
                    response.setContentType("application/json");
                    response.getWriter().write("{\"error\":\"unauthorized\"}");
                }).accessDeniedHandler((request, response, exception) -> {
                    response.setStatus(403);
                    response.setContentType("application/json");
                    response.getWriter().write("{\"error\":\"forbidden\"}");
                }))
                .authorizeHttpRequests(rules -> rules.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/refresh").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/auth/csrf", "/swagger-ui/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/notifications/telegram/webhook").permitAll()
                        .requestMatchers("/api/admin/iotlab/**").hasRole("ADMIN")
                        .requestMatchers("/api/admin/owners", "/api/admin/owners/**").hasRole("ADMIN")
                        .requestMatchers("/api/admin/setup-operations", "/api/admin/setup-operations/**")
                        .hasRole("ADMIN")
                        // Match only FarmController routes, never nested OWNER weather APIs.
                        .requestMatchers("/api/farms", "/api/farms/*").hasRole("ADMIN")
                        .requestMatchers("/api/admin/knowledge/sources/*/publication-head",
                                "/api/admin/knowledge/sources/*/publications", "/api/admin/knowledge/publications",
                                "/api/admin/knowledge/publications/**", "/api/admin/knowledge/publication-jobs/**",
                                "/api/admin/knowledge/publication-operations/**")
                        .hasRole("ADMIN").requestMatchers("/api/v2/admin/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v2/farms/*/layout/operations/*").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/v2/farms/*/layout").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v2/farms/*/layout").hasAnyRole("ADMIN", "OWNER")
                        .requestMatchers("/api/**").authenticated().anyRequest().denyAll())
                // Created here so Boot cannot also register it as a standalone servlet filter.
                .addFilterBefore(new JwtAuthenticationFilter(jwtService, users),
                        UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}
