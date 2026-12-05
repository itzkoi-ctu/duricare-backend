package ctu.project.duricare.identity;

import java.time.Instant;
import java.util.Base64;
import java.util.Date;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.identity.entity.IdentityEntityTestAccess;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.security.JwtService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.from;

class JwtServiceTest {
    static final String SECRET = Base64.getEncoder().encodeToString(new byte[32]);

    static JwtService service() {
        return new JwtService(SECRET, 15, 30, false, new MockEnvironment());
    }

    static User admin() {
        User user = new User();
        user.setEmail("admin@test.invalid");
        user.setRole(Role.ADMIN);
        return user;
    }

    @Test
    void accessClaimsAndOwnerScope() {
        var service = service();
        var claims = service.validateAccessToken(service.generateAccessToken(admin()));
        assertThat(claims.getSubject()).isEqualTo("admin@test.invalid");
        assertThat(claims.get("role")).isEqualTo("ADMIN");
        assertThat(claims.getExpiration().toInstant()).isBetween(Instant.now().plusSeconds(898),
                Instant.now().plusSeconds(901));
        User owner = admin();
        owner.setRole(Role.OWNER);
        Farm farm = new Farm();
        farm.setId(7L);
        owner.setFarm(farm);
        assertThat(
                service.validateAccessToken(service.generateAccessToken(owner)).get("farmId", Number.class).longValue())
                .isEqualTo(7L);
        owner.setFarm(null);
        assertThatThrownBy(() -> service.generateAccessToken(owner)).isInstanceOf(IllegalArgumentException.class);
        var disabled = admin();
        disabled.setEnabled(false);
        assertThatThrownBy(() -> service.generateAccessToken(disabled)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsExpiredTamperedWrongKeyAndMissingExpiry() {
        var service = service();
        var key = Keys.hmacShaKeyFor(new byte[32]);
        String expired = Jwts.builder().issuer("duricare").subject("a@test.invalid").claim("role", "ADMIN")
                .expiration(Date.from(Instant.now().minusSeconds(1))).signWith(key, Jwts.SIG.HS256).compact();
        assertThatThrownBy(() -> service.validateAccessToken(expired)).isInstanceOf(JwtException.class);
        String noExpiry = Jwts.builder().issuer("duricare").subject("a@test.invalid").claim("role", "ADMIN")
                .signWith(key).compact();
        assertThatThrownBy(() -> service.validateAccessToken(noExpiry)).isInstanceOf(JwtException.class);
        String valid = service.generateAccessToken(admin());
        String[] parts = valid.split("\\.");
        String changed = parts[0] + "."
                + Base64.getUrlEncoder().withoutPadding().encodeToString("{\"sub\":\"attacker\"}".getBytes()) + "."
                + parts[2];
        assertThatThrownBy(() -> service.validateAccessToken(changed)).isInstanceOf(JwtException.class);
        byte[] other = new byte[32];
        other[0] = 1;
        var wrongKey = new JwtService(Base64.getEncoder().encodeToString(other), 15, 30, false, new MockEnvironment());
        assertThatThrownBy(() -> wrongKey.validateAccessToken(valid)).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> service.validateAccessToken("not-a-jwt")).isInstanceOf(JwtException.class);
    }

    @Test
    void refreshIsOpaqueRandomAndOnlyHashIsPersisted() {
        var service = service();
        String first = service.generateRefreshToken();
        assertThat(first).hasSize(43).doesNotContain(".").isNotEqualTo(service.generateRefreshToken());
        assertThat(Base64.getUrlDecoder().decode(first)).hasSize(32);
        var record = service.createRefreshTokenRecord(admin(), first);
        assertThat(record.getTokenHash()).matches("[0-9a-f]{64}").isEqualTo(service.hashRefreshToken(first))
                .isNotEqualTo(first);
        assertThat(record.getExpiresAt()).isBetween(Instant.now().plusSeconds(30 * 86400L - 2),
                Instant.now().plusSeconds(30 * 86400L + 1));
        IdentityEntityTestAccess.validateHash(record);
        record.setTokenHash(first);
        assertThatThrownBy(() -> IdentityEntityTestAccess.validateHash(record))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void missingSecretFailsExceptExplicitLocalAndWeakKeysFail() {
        assertThatThrownBy(() -> new JwtService("", 15, 30, true, new MockEnvironment()))
                .isInstanceOf(IllegalStateException.class);
        MockEnvironment local = new MockEnvironment();
        local.setActiveProfiles("local");
        var first = new JwtService("", 15, 30, true, local);
        var second = new JwtService("", 15, 30, true, local);
        String token = first.generateAccessToken(admin());
        assertThatThrownBy(() -> second.validateAccessToken(token)).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> new JwtService(Base64.getEncoder().encodeToString(new byte[8]), 15, 30, false, local))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
