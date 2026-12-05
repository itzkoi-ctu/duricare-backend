package ctu.project.duricare.identity.security;

import java.io.IOException;
import java.util.List;
import java.util.Objects;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.repository.UserRepository;

public class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtService jwtService;

    private final UserRepository users;

    public JwtAuthenticationFilter(JwtService jwtService, UserRepository users) {
        this.jwtService = jwtService;
        this.users = users;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.regionMatches(true, 0, "Bearer ", 0, 7)) {
            try {
                Claims claims = jwtService.validateAccessToken(header.substring(7).strip());
                User user = users.findByEmail(claims.getSubject()).filter(User::isEnabled)
                        .orElseThrow(() -> new JwtException("Account unavailable"));
                Number farmId = claims.get("farmId", Number.class);
                if (user.getRole() != Role.valueOf(claims.get("role", String.class))
                        || !Objects.equals(user.getFarmId(), farmId == null ? null : farmId.longValue())) {
                    throw new JwtException("Account scope changed");
                }
                if (user.getRole() == Role.OWNER && !ownerVersionMatches(claims, user.getOwnerAuthVersion())) {
                    throw new JwtException("Account session changed");
                }
                var authentication = new UsernamePasswordAuthenticationToken(user.getEmail(), null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole())));
                authentication.setDetails(
                        new CurrentUserContext.Identity(user.getEmail(), user.getRole(), user.getFarmId(), false));
                var context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(authentication);
                SecurityContextHolder.setContext(context);
            } catch (JwtException | IllegalArgumentException e) {
                SecurityContextHolder.clearContext();
                // Access rules produce 401; never echo or log a rejected token.
            }
        }
        chain.doFilter(request, response);
    }

    private static boolean ownerVersionMatches(Claims claims, long version) {
        if (version < 0) {
            return false;
        }
        if (!claims.containsKey("ownerAuthVersion")) {
            return version == 0;
        } // Pre-expansion JWT bridge.
        Object value = claims.get("ownerAuthVersion");
        // Reject fractional/string/null/out-of-range values instead of coercing them to a long.
        return (value instanceof Integer || value instanceof Long) && ((Number) value).longValue() >= 0
                && ((Number) value).longValue() == version;
    }
}
