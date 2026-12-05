package ctu.project.duricare.knowledge.governance.service;

import jakarta.persistence.EntityManager;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.expert.service.ExpertAuthorization;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.knowledge.governance.repository.GovernanceAccountRepository;
import ctu.project.duricare.knowledge.governance.repository.GovernanceSchemaCheck;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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
        when(context.getCurrentUser())
                .thenReturn(new CurrentUserContext.Identity("TEST-system@example.invalid", role, null, true));
        var access = new GovernanceWorkflowAccess(context, users, accounts, experts, schema, em);
        assertThatThrownBy(() -> access.actor(role, null)).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(users, accounts, experts, schema, em);
    }
}
