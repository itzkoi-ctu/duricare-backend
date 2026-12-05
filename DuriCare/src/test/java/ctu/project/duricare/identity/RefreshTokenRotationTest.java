package ctu.project.duricare.identity;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import ctu.project.duricare.identity.dto.LoginRequest;
import ctu.project.duricare.identity.entity.RefreshToken;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.AuthFailure;
import ctu.project.duricare.identity.repository.RefreshTokenRepository;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.identity.service.AuthService;
import ctu.project.duricare.identity.service.RefreshTokenCleanup;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RefreshTokenRotationTest {
    UserRepository users = mock(UserRepository.class);
    RefreshTokenRepository tokens = mock(RefreshTokenRepository.class);
    JwtService jwt = JwtServiceTest.service();
    User user = JwtServiceTest.admin();
    AuthService auth = new AuthService(users, tokens, new BCryptPasswordEncoder(), jwt);
    Map<String, RefreshToken> stored = new HashMap<>();

    @BeforeEach
    void setup() {
        user.setId(1L);
        user.setPasswordHash(new BCryptPasswordEncoder().encode("test-password"));
        when(users.findByEmail(user.getEmail())).thenReturn(Optional.of(user));
        when(users.findIdByEmail(user.getEmail())).thenReturn(Optional.of(user.getId()));
        when(users.findByIdForUpdate(1L)).thenReturn(Optional.of(user));
        when(tokens.save(any())).thenAnswer(invocation -> {
            RefreshToken token = invocation.getArgument(0);
            stored.put(token.getTokenHash(), token);
            return token;
        });
        when(tokens.findUserIdByTokenHash(anyString())).thenAnswer(
                invocation -> stored.containsKey(invocation.getArgument(0)) ? Optional.of(1L) : Optional.empty());
        when(tokens.findByTokenHash(anyString()))
                .thenAnswer(invocation -> Optional.ofNullable(stored.get(invocation.getArgument(0))));
        when(tokens.revokeFamily(any())).thenAnswer(invocation -> {
            UUID family = invocation.getArgument(0);
            int count = 0;
            for (RefreshToken token : stored.values()) {
                if (token.getFamilyId().equals(family)) {
                    token.setRevoked(true);
                    count++;
                }
            }
            return count;
        });
    }

    @Test
    void rotatesSingleUseTokenAndReplayRevokesOnlyItsFamily() {
        var login = auth.login(new LoginRequest(user.getEmail(), "test-password"));
        var independent = auth.login(new LoginRequest(user.getEmail(), "test-password"));
        RefreshToken a = stored.get(jwt.hashRefreshToken(login.rawRefreshToken()));
        RefreshToken other = stored.get(jwt.hashRefreshToken(independent.rawRefreshToken()));
        assertThat(other.getFamilyId()).isNotEqualTo(a.getFamilyId());
        var rotated = auth.refresh(login.rawRefreshToken());
        RefreshToken b = stored.get(jwt.hashRefreshToken(rotated.rawRefreshToken()));
        assertThat(a.isRevoked()).isTrue();
        assertThat(b.isRevoked()).isFalse();
        assertThat(b.getFamilyId()).isEqualTo(a.getFamilyId());
        assertThat(b.getExpiresAt()).isEqualTo(a.getExpiresAt());
        assertThat(rotated.rawRefreshToken()).isNotEqualTo(login.rawRefreshToken());
        assertThat(rotated.response().accessToken()).isNotEqualTo(login.response().accessToken());
        assertThatThrownBy(() -> auth.refresh(login.rawRefreshToken())).isInstanceOf(AuthFailure.class)
                .hasMessage("Phiên đăng nhập không hợp lệ");
        assertThat(b.isRevoked()).isTrue();
        assertThat(other.isRevoked()).isFalse();
        assertThatThrownBy(() -> auth.refresh(rotated.rawRefreshToken())).isInstanceOf(AuthFailure.class);
        assertThat(auth.refresh(independent.rawRefreshToken()).response().accessToken()).isNotBlank();
    }

    @Test
    void expiredRevokedTokenStillTriggersFamilyRevocation() {
        var login = auth.login(new LoginRequest(user.getEmail(), "test-password"));
        var a = stored.get(jwt.hashRefreshToken(login.rawRefreshToken()));
        a.setRevoked(true);
        a.setExpiresAt(Instant.now().minusSeconds(1));
        assertThatThrownBy(() -> auth.refresh(login.rawRefreshToken())).isInstanceOf(AuthFailure.class);
        verify(tokens).revokeFamily(a.getFamilyId());
    }

    @Test
    void cleanupUsesRetentionCutoffAndRejectsNegativeRetention() {
        Instant before = Instant.now().minusSeconds(7 * 86400L);
        new RefreshTokenCleanup(tokens, 7).cleanup();
        var cutoff = ArgumentCaptor.forClass(Instant.class);
        verify(tokens).deleteRetainedRevokedTokens(cutoff.capture());
        assertThat(cutoff.getValue()).isBetween(before, Instant.now().minusSeconds(7 * 86400L));
        assertThatThrownBy(() -> new RefreshTokenCleanup(tokens, -1)).isInstanceOf(IllegalArgumentException.class);
    }
}
