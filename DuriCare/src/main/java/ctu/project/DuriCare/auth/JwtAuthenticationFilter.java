package ctu.project.DuriCare.auth;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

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
                        || !java.util.Objects.equals(user.getFarmId(), farmId == null ? null : farmId.longValue())) {
                    throw new JwtException("Account scope changed");
                }
                var authentication = new UsernamePasswordAuthenticationToken(user.getEmail(), null,
                        List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole())));
                authentication.setDetails(new CurrentUserContext.Identity(user.getEmail(), user.getRole(), user.getFarmId(), false));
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
}
