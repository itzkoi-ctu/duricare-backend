package ctu.project.duricare.identity;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.security.core.context.SecurityContextHolder;

import ctu.project.duricare.assistant.config.AuthorizedToolCallback;
import ctu.project.duricare.assistant.tool.SensorDataTool;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter;
import ctu.project.duricare.identity.entity.IdentityEntityTestAccess;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.expert.entity.ExpertProfile;
import ctu.project.duricare.identity.expert.entity.VerificationStatus;
import ctu.project.duricare.identity.expert.repository.ExpertProfileRepository;
import ctu.project.duricare.identity.expert.service.ExpertAuthorization;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.service.SensorReadingQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.ignoreStubs;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class ExpertFoundationTest {
    final ZoneRepository zones = mock(ZoneRepository.class);
    final CurrentUserContext context = new CurrentUserContext(new FarmZoneScopeLookupAdapter(zones));
    final UserRepository users = mock(UserRepository.class);
    final ExpertProfileRepository profiles = mock(ExpertProfileRepository.class);
    final ExpertAuthorization authorization = new ExpertAuthorization(context, users, profiles);

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void allRolesEnforceFarmInvariantInJavaAndJwt() {
        var unpersistedFarmOwner = new User();
        unpersistedFarmOwner.setEmail("owner@test.invalid");
        unpersistedFarmOwner.setRole(Role.OWNER);
        unpersistedFarmOwner.setFarm(new Farm());
        assertThatThrownBy(() -> IdentityEntityTestAccess.validateScope(unpersistedFarmOwner))
                .isInstanceOf(IllegalStateException.class);
        for (Role role : Role.values()) {
            for (boolean assigned : List.of(false, true)) {
                var user = new User();
                user.setEmail("EXPERT@Test.invalid");
                user.setRole(role);
                user.setFarm(assigned ? Farm.builder().id(1L).build() : null);
                if ((role == Role.OWNER) == assigned) {
                    IdentityEntityTestAccess.validateScope(user);
                    assertThat(user.getEmail()).isEqualTo("expert@test.invalid");
                    assertThat(JwtServiceTest.service()
                            .validateAccessToken(JwtServiceTest.service().generateAccessToken(user)).get("role"))
                            .isEqualTo(role.name());
                } else {
                    assertThatThrownBy(() -> IdentityEntityTestAccess.validateScope(user))
                            .isInstanceOf(IllegalStateException.class);
                    assertThatThrownBy(() -> JwtServiceTest.service().generateAccessToken(user))
                            .isInstanceOf(IllegalArgumentException.class);
                }
            }
        }
    }

    @Test
    void verifiedExpertReadsFreshDatabaseStatusAndFailsClosedForEveryOtherCondition() {
        var user = new User();
        user.setId(22L);
        user.setEmail("expert@test.invalid");
        user.setRole(Role.EXPERT);
        var profile = new ExpertProfile();
        profile.setUser(user);
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(profiles.findByUser_Id(22L)).thenReturn(Optional.of(profile));
        try (var scope = context
                .withIdentity(new CurrentUserContext.Identity(user.getEmail(), Role.EXPERT, null, false))) {
            assertThatThrownBy(authorization::requireVerifiedExpert).isInstanceOf(ForbiddenException.class);
            profile.setVerificationStatus(VerificationStatus.VERIFIED);
            authorization.requireVerifiedExpert();
            profile.setVerificationStatus(VerificationStatus.SUSPENDED);
            assertThatThrownBy(authorization::requireVerifiedExpert).isInstanceOf(ForbiddenException.class);
            profile.setVerificationStatus(VerificationStatus.VERIFIED);
            user.setEnabled(false);
            assertThatThrownBy(authorization::requireVerifiedExpert).isInstanceOf(ForbiddenException.class);
            user.setEnabled(true);
            when(profiles.findByUser_Id(22L)).thenReturn(Optional.empty());
            assertThatThrownBy(authorization::requireVerifiedExpert).isInstanceOf(ForbiddenException.class);
        }
        verify(users, times(5)).findByEmail(user.getEmail());
    }

    @Test
    void adminCannotImplicitlyBecomeScientificReviewer() {
        try (var scope = context
                .withIdentity(new CurrentUserContext.Identity("admin@test.invalid", Role.ADMIN, null, false))) {
            assertThatThrownBy(authorization::requireVerifiedExpert).isInstanceOf(ForbiddenException.class);
        }
        verifyNoInteractions(users, profiles);
    }

    @Test
    void expertFarmHelpersDenyBeforeResolvingAnyResourceEvenWithSystemFlag() {
        for (boolean system : List.of(false, true)) {
            try (var scope = context
                    .withIdentity(new CurrentUserContext.Identity("expert@test.invalid", Role.EXPERT, null, system))) {
                assertThatThrownBy(context::listFarmId).isInstanceOf(ForbiddenException.class);
                assertThatThrownBy(() -> context.assertFarmAccess(1L)).isInstanceOf(ForbiddenException.class);
                assertThatThrownBy(() -> context.assertFarmAccess(null)).isInstanceOf(ForbiddenException.class);
                assertThatThrownBy(() -> context.assertZoneAccess("REAL")).isInstanceOf(ForbiddenException.class);
                assertThatThrownBy(() -> context.assertZoneIdAccess(1L)).isInstanceOf(ForbiddenException.class);
                assertThatThrownBy(() -> context.overviewFarmId(1L)).isInstanceOf(ForbiddenException.class);
            }
        }
        verifyNoInteractions(zones);
    }

    private ToolCallback sensorCallback() {
        var delegate = mock(ToolCallback.class);
        when(delegate.getToolDefinition()).thenReturn(ToolDefinition.builder().name("getSensorData")
                .description("TEST operational sensor callback").inputSchema("{}").build());
        return delegate;
    }

    @Test
    void expertDirectToolAndCallbackWithTrustedExpertContextReturnSafeRefusal() {
        var readings = mock(SensorReadingQueryService.class);
        var tool = new SensorDataTool(readings, context);
        var delegate = sensorCallback();
        var callback = new AuthorizedToolCallback(delegate, context);
        try (var scope = context
                .withIdentity(new CurrentUserContext.Identity("expert@test.invalid", Role.EXPERT, null, false))) {
            assertThat(tool.getSensorData("OWN").error()).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
            assertThat(callback.call("{}")).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
        }
        var trusted = new ToolContext(Map.of(CurrentUserContext.TOOL_CONTEXT_KEY,
                new CurrentUserContext.Identity("expert@test.invalid", Role.EXPERT, null, false)));
        assertThat(callback.call("{}", trusted)).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
        verifyNoInteractions(zones, readings);
        verify(delegate, never()).call(anyString());
        verify(delegate, never()).call(anyString(), any(ToolContext.class));
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void fallbackPreservesToolContextForOperationalUserAndDeniesExpertAndAnonymous() {
        var delegate = sensorCallback();
        var callback = new AuthorizedToolCallback(delegate, context);
        var toolContext = new ToolContext(Map.of("TEST-marker", "preserved"));
        when(delegate.call("{}", toolContext)).thenReturn("TEST-result");
        assertThat(callback.call("{}", toolContext)).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
        try (var scope = context
                .withIdentity(new CurrentUserContext.Identity("expert@test.invalid", Role.EXPERT, null, false))) {
            assertThat(callback.call("{}", toolContext)).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
        }
        verify(delegate, never()).call(anyString());
        verify(delegate, never()).call(anyString(), any(ToolContext.class));
        try (var scope = context
                .withIdentity(new CurrentUserContext.Identity("admin@test.invalid", Role.ADMIN, null, false))) {
            assertThat(callback.call("{}", toolContext)).isEqualTo("TEST-result");
        }
        verify(delegate).call("{}", toolContext);
        verifyNoMoreInteractions(ignoreStubs(delegate));
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }
}
