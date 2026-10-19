package ctu.project.DuriCare.auth;

import ctu.project.DuriCare.expert.*;
import ctu.project.DuriCare.device.entity.Farm;
import ctu.project.DuriCare.device.repository.ZoneRepository;
import ctu.project.DuriCare.device.service.SensorReadingQueryService;
import ctu.project.DuriCare.agent.config.AuthorizedToolCallback;
import ctu.project.DuriCare.agent.tool.SensorDataTool;
import org.junit.jupiter.api.*;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExpertFoundationTest {
    final ZoneRepository zones = mock(ZoneRepository.class);
    final CurrentUserContext context = new CurrentUserContext(zones);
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
        assertThatThrownBy(unpersistedFarmOwner::validateScope).isInstanceOf(IllegalStateException.class);
        for (Role role : Role.values()) {
            for (boolean assigned : List.of(false, true)) {
                var user = new User();
                user.setEmail("EXPERT@Test.invalid");
                user.setRole(role);
                user.setFarm(assigned ? Farm.builder().id(1L).build() : null);
                if ((role == Role.OWNER) == assigned) {
                    user.validateScope();
                    assertThat(user.getEmail()).isEqualTo("expert@test.invalid");
                    assertThat(JwtServiceTest.service().validateAccessToken(JwtServiceTest.service().generateAccessToken(user)).get("role")).isEqualTo(role.name());
                } else {
                    assertThatThrownBy(user::validateScope).isInstanceOf(IllegalStateException.class);
                    assertThatThrownBy(() -> JwtServiceTest.service().generateAccessToken(user)).isInstanceOf(IllegalArgumentException.class);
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
        try (var scope = context.withIdentity(new CurrentUserContext.Identity(user.getEmail(), Role.EXPERT, null, false))) {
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
        try (var scope = context.withIdentity(new CurrentUserContext.Identity("admin@test.invalid", Role.ADMIN, null, false))) {
            assertThatThrownBy(authorization::requireVerifiedExpert).isInstanceOf(ForbiddenException.class);
        }
        verifyNoInteractions(users, profiles);
    }

    @Test
    void expertFarmHelpersDenyBeforeResolvingAnyResourceEvenWithSystemFlag() {
        for (boolean system : List.of(false, true)) {
            try (var scope = context.withIdentity(new CurrentUserContext.Identity("expert@test.invalid", Role.EXPERT, null, system))) {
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

    @Test
    void expertDirectToolAndCallbackWithTrustedExpertContextReturnSafeRefusal() {
        var readings = mock(SensorReadingQueryService.class);
        var tool = new SensorDataTool(readings, context);
        var delegate = mock(org.springframework.ai.tool.ToolCallback.class);
        var callback = new AuthorizedToolCallback(delegate, context);
        try (var scope = context.withIdentity(new CurrentUserContext.Identity("expert@test.invalid", Role.EXPERT, null, false))) {
            assertThat(tool.getSensorData("OWN").error()).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
            assertThat(callback.call("{}")).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
        }
        var trusted = new ToolContext(Map.of(CurrentUserContext.TOOL_CONTEXT_KEY,
                new CurrentUserContext.Identity("expert@test.invalid", Role.EXPERT, null, false)));
        assertThat(callback.call("{}", trusted)).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
        verifyNoInteractions(zones, readings, delegate);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }

    @Test
    void fallbackPreservesToolContextForOperationalUserAndDeniesExpertAndAnonymous() {
        var delegate = mock(org.springframework.ai.tool.ToolCallback.class);
        var callback = new AuthorizedToolCallback(delegate, context);
        var toolContext = new ToolContext(Map.of("TEST-marker", "preserved"));
        when(delegate.call("{}", toolContext)).thenReturn("TEST-result");
        assertThat(callback.call("{}", toolContext)).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
        try (var scope = context.withIdentity(new CurrentUserContext.Identity("expert@test.invalid", Role.EXPERT, null, false))) {
            assertThat(callback.call("{}", toolContext)).isEqualTo(CurrentUserContext.TOOL_REFUSAL);
        }
        verifyNoInteractions(delegate);
        try (var scope = context.withIdentity(new CurrentUserContext.Identity("admin@test.invalid", Role.ADMIN, null, false))) {
            assertThat(callback.call("{}", toolContext)).isEqualTo("TEST-result");
        }
        verify(delegate).call("{}", toolContext);
        verifyNoMoreInteractions(delegate);
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }
}
