package ctu.project.duricare.identity.security;

import java.util.List;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;

/**
 * One authorization policy for HTTP, AI callbacks and unattended per-farm assessment.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class CurrentUserContext {
    public static final String TOOL_CONTEXT_KEY = "duricare.authorization";
    public static final String TOOL_REFUSAL = "Không có quyền truy cập khu vực này";
    private final ZoneScopeLookup zones;

    public record Identity(String email, Role role, Long farmId, boolean systemInvocation) {
    }

    public Identity getCurrentUser() {
        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()
                || !(authentication.getDetails() instanceof Identity identity)) {
            throw new AuthenticationCredentialsNotFoundException("Authentication required");
        }
        if (!authentication.getName().equals(identity.email()) || identity.role() == null || authentication
                .getAuthorities().stream().noneMatch(a -> a.getAuthority().equals("ROLE_" + identity.role()))) {
            throw new ForbiddenException();
        }
        if ((identity.role() == Role.OWNER && (identity.farmId() == null || identity.farmId() <= 0))
                || (identity.role() != Role.OWNER && identity.farmId() != null)) {
            throw new ForbiddenException();
        }
        return identity;
    }

    public Identity requireOperationalUser() {
        Identity user = getCurrentUser();
        if (user.role() != Role.ADMIN && user.role() != Role.OWNER) {
            throw new ForbiddenException();
        }
        return user;
    }

    public void assertFarmAccess(Long targetFarmId) {
        Identity user = requireOperationalUser();
        if (user.role() != Role.ADMIN && (targetFarmId == null || !targetFarmId.equals(user.farmId()))) {
            throw new ForbiddenException();
        }
    }

    public void assertZoneAccess(String zoneCode) {
        requireOperationalUser(); // Deny EXPERT before resolving a resource.
        if (zoneCode == null || zoneCode.isBlank()) {
            throw new ForbiddenException();
        }
        Long farm = zones.findFarmIdByCode(zoneCode).orElseThrow(() -> new ResourceNotFoundException("Zone not found"));
        assertFarmAccess(farm);
    }

    public void assertZoneIdAccess(Long zoneId) {
        requireOperationalUser();
        if (zoneId == null) {
            throw new ForbiddenException();
        }
        String code = zones.findCodeById(zoneId).orElseThrow(() -> new ResourceNotFoundException("Zone not found"));
        assertZoneAccess(code);
    }

    /**
     * Null means global for ADMIN; OWNER always receives their own farm, never caller input.
     */
    public Long listFarmId() {
        Identity user = requireOperationalUser();
        return user.role() == Role.ADMIN ? null : user.farmId();
    }

    public Long overviewFarmId(Long requestedFarmId) {
        Identity user = requireOperationalUser();
        Long farmId = user.role() == Role.OWNER ? user.farmId() : requestedFarmId;
        if (farmId == null || farmId <= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "farmId is required for ADMIN and must be positive");
        }
        assertFarmAccess(farmId);
        return farmId;
    }

    public boolean allowToolZone(String tool, String zoneCode) {
        try {
            assertZoneAccess(zoneCode);
            return true;
        } catch (ForbiddenException | AuthenticationException | ResourceNotFoundException denied) {
            log.warn("AI tool access denied tool={} zoneCode={}", tool, zoneCode);
            return false;
        }
    }

    /**
     * Only Java callers can create this scope: never expose a bypass flag in tool JSON.
     */
    public Scope systemFarm(Long farmId) {
        if (farmId == null || farmId <= 0) {
            throw new ForbiddenException();
        }
        return withIdentity(new Identity("duricare-scheduler", Role.OWNER, farmId, true));
    }

    public Scope withIdentity(Identity identity) {
        SecurityContext previous = SecurityContextHolder.getContext();
        var auth = new UsernamePasswordAuthenticationToken(identity.email(), null,
                List.of(new SimpleGrantedAuthority("ROLE_" + identity.role())));
        auth.setDetails(identity);
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        return () -> SecurityContextHolder.setContext(previous);
    }

    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }
}
