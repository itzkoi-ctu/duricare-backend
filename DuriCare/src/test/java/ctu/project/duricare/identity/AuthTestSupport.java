package ctu.project.duricare.identity;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.security.CurrentUserContext;

import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.nullable;
import static org.mockito.Mockito.when;

/**
 * Mock context only for existing provider/data-mapping unit tests. Authorization has real-policy tests.
 */
public final class AuthTestSupport {
    public static CurrentUserContext adminContext() {
        CurrentUserContext context = mock(CurrentUserContext.class);
        when(context.getCurrentUser())
                .thenReturn(new CurrentUserContext.Identity("admin@test.invalid", Role.ADMIN, null, false));
        when(context.requireOperationalUser())
                .thenReturn(new CurrentUserContext.Identity("admin@test.invalid", Role.ADMIN, null, false));
        when(context.allowToolZone(anyString(), nullable(String.class))).thenReturn(true);
        when(context.overviewFarmId(any())).thenReturn(1L);
        when(context.listFarmId()).thenReturn(null);
        return context;
    }
}
