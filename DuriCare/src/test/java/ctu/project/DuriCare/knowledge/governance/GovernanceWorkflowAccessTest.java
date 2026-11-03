package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.expert.ExpertAuthorization;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class GovernanceWorkflowAccessTest {
    @ParameterizedTest
    @EnumSource(value = Role.class, names = {"ADMIN", "EXPERT"})
    void K29_systemInvocationCannotGainGovernanceAuthorityOrReachPersistence(Role role) {
        var context = mock(CurrentUserContext.class);
        var users = mock(UserRepository.class);
        var accounts = mock(GovernanceAccountRepository.class);
        var experts = mock(ExpertAuthorization.class);
        var schema = mock(GovernanceSchemaCheck.class);
        var em = mock(EntityManager.class);
        when(context.getCurrentUser()).thenReturn(new CurrentUserContext.Identity("TEST-system@example.invalid", role, null, true));
        var access = new GovernanceWorkflowAccess(context, users, accounts, experts, schema, em);
        assertThatThrownBy(() -> access.actor(role, null)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(users, accounts, experts, schema, em);
    }
}
