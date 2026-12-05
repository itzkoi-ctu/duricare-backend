package ctu.project.duricare.identity.security;

import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.core.context.SecurityContextHolder;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class CurrentUserScopePortTest {
    private final ZoneScopeLookup lookup = mock(ZoneScopeLookup.class);
    private final CurrentUserContext users = new CurrentUserContext(lookup);

    private CurrentUserContext.Scope actor(Role role) {
        return users.withIdentity(
                new CurrentUserContext.Identity("TEST@example.invalid", role, role == Role.OWNER ? 1L : null, false));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void expertIsDeniedBeforeAnyResourceLookup() {
        try (var scope = actor(Role.EXPERT)) {
            assertThatThrownBy(() -> users.assertZoneAccess("TEST-SECRET")).isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(lookup);
        }
    }

    @Test
    void ownerCanResolveOwnZoneThroughNarrowLookup() {
        when(lookup.findFarmIdByCode("TEST-OWN")).thenReturn(Optional.of(1L));
        try (var scope = actor(Role.OWNER)) {
            assertThatCode(() -> users.assertZoneAccess("TEST-OWN")).doesNotThrowAnyException();
        }
    }

    @Test
    void ownerCannotResolveForeignFarmAsAuthorized() {
        when(lookup.findFarmIdByCode("TEST-OTHER")).thenReturn(Optional.of(2L));
        try (var scope = actor(Role.OWNER)) {
            assertThatThrownBy(() -> users.assertZoneAccess("TEST-OTHER")).isInstanceOf(ForbiddenException.class);
        }
    }

    @Test
    void absentZoneKeepsNotFoundSemanticsForOperationalActor() {
        when(lookup.findFarmIdByCode("TEST-MISSING")).thenReturn(Optional.empty());
        try (var scope = actor(Role.ADMIN)) {
            assertThatThrownBy(() -> users.assertZoneAccess("TEST-MISSING"))
                    .isInstanceOf(ResourceNotFoundException.class);
        }
    }

    @Test
    void zoneIdLookupRetainsCodeThenFarmOrder() {
        when(lookup.findCodeById(10L)).thenReturn(Optional.of("TEST-OWN"));
        when(lookup.findFarmIdByCode("TEST-OWN")).thenReturn(Optional.of(1L));
        try (var scope = actor(Role.OWNER)) {
            users.assertZoneIdAccess(10L);
            var order = inOrder(lookup);
            order.verify(lookup).findCodeById(10L);
            order.verify(lookup).findFarmIdByCode("TEST-OWN");
        }
    }

    @Test
    void closingScopeRestoresPreviousAuthentication() {
        try (var scope = actor(Role.OWNER)) {
            assertThat(users.getCurrentUser().farmId()).isEqualTo(1L);
        }
        assertThatThrownBy(users::getCurrentUser).isInstanceOf(AuthenticationCredentialsNotFoundException.class);
    }
}
