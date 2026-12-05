package ctu.project.duricare.identity.security;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Date;
import java.util.HexFormat;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.SecretKey;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.JwtParser;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Service;

import ctu.project.duricare.identity.entity.RefreshToken;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;

@Service
public class JwtService {
    private static final Logger log = LoggerFactory.getLogger(JwtService.class);
    private final SecureRandom random = new SecureRandom();
    private final SecretKey key;
    private final JwtParser parser;
    private final long accessMinutes;
    private final long refreshDays;

    public JwtService(@Value("${jwt.secret:}") String secret,
            @Value("${jwt.access-token-minutes:15}") long accessMinutes,
            @Value("${jwt.refresh-token-days:30}") long refreshDays,
            @Value("${jwt.allow-ephemeral-key:false}") boolean allowEphemeralKey, Environment environment) {
        if (accessMinutes <= 0 || refreshDays <= 0) {
            throw new IllegalArgumentException("Token lifetimes must be positive");
        }
        byte[] bytes;
        if (secret == null || secret.isBlank()) {
            if (!allowEphemeralKey || !environment.acceptsProfiles(Profiles.of("local"))) {
                throw new IllegalStateException("JWT_SECRET is required outside the explicit local profile");
            }
            bytes = new byte[32];
            random.nextBytes(bytes);
            log.warn(
                    "Using ephemeral local JWT signing key; tokens expire on restart. Production must set JWT_SECRET.");
        } else {
            bytes = Decoders.BASE64.decode(secret);
            if (bytes.length < 32) {
                throw new IllegalArgumentException("JWT_SECRET must be Base64 encoding at least 32 random bytes");
            }
        }
        this.key = Keys.hmacShaKeyFor(bytes);
        this.accessMinutes = accessMinutes;
        this.refreshDays = refreshDays;
        this.parser = Jwts.parser().verifyWith(key).requireIssuer("duricare").sig().clear().add(Jwts.SIG.HS256).and()
                .build();
    }

    public String generateAccessToken(User user) {
        if (!user.isEnabled() || user.getEmail() == null || user.getEmail().isBlank() || user.getRole() == null) {
            throw new IllegalArgumentException("Access tokens require an enabled user with email and role");
        }
        validateScope(user.getRole(), user.getFarmId());
        Instant now = Instant.now();
        var builder = Jwts.builder().issuer("duricare").subject(user.getEmail()).id(UUID.randomUUID().toString())
                .claim("role", user.getRole().name()).claim("farmId", user.getFarmId()).issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(accessMinutes, ChronoUnit.MINUTES)));
        if (user.getRole() == Role.OWNER) {
            if (user.getOwnerAuthVersion() < 0) {
                throw new IllegalArgumentException("Invalid OWNER session version");
            }
            builder.claim("ownerAuthVersion", user.getOwnerAuthVersion());
        }
        return builder.signWith(key, Jwts.SIG.HS256).compact();
    }

    public Claims validateAccessToken(String token) {
        Claims claims = parser.parseSignedClaims(token).getPayload();
        if (claims.getSubject() == null || claims.getSubject().isBlank() || claims.getExpiration() == null) {
            throw new JwtException("Access token requires subject and expiry");
        }
        try {
            Role role = Role.valueOf(claims.get("role", String.class));
            Number farmId = claims.get("farmId", Number.class);
            validateScope(role, farmId == null ? null : farmId.longValue());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new JwtException("Invalid access token scope", e);
        }
        return claims;
    }

    private static void validateScope(Role role, Long farmId) {
        if (role == null || (role != Role.OWNER && farmId != null)
                || (role == Role.OWNER && (farmId == null || farmId <= 0))) {
            throw new IllegalArgumentException("Invalid user farm scope");
        }
    }

    /**
     * Opaque 256-bit random token; never persist or log this raw value.
     */
    public String generateRefreshToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public Instant refreshTokenExpiresAt() {
        return Instant.now().plus(refreshDays, ChronoUnit.DAYS);
    }

    public String hashRefreshToken(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalArgumentException("Refresh token is required");
        }
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    /** Domain-separated weather cursor capability; never exposes the key or signs JWT bytes. */
    public byte[] signWeatherCursor(byte[] payload) {
        if (payload == null || payload.length > 1024) {
            throw new IllegalArgumentException("Weather cursor too large");
        }
        try {
            var mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            mac.update("DURICARE-WEATHER-CURSOR-2\n".getBytes(StandardCharsets.UTF_8));
            return mac.doFinal(payload);
        } catch (GeneralSecurityException impossible) {
            throw new IllegalStateException("Weather cursor signing unavailable");
        }
    }

    public boolean verifyWeatherCursor(byte[] payload, byte[] signature) {
        return signature != null && signature.length == 32
                && MessageDigest.isEqual(signWeatherCursor(payload), signature);
    }

    /**
     * Builds the persistence record without ever assigning raw token data to an entity.
     */
    public RefreshToken createRefreshTokenRecord(User user, String rawToken) {
        RefreshToken token = new RefreshToken();
        token.setUser(user);
        token.setTokenHash(hashRefreshToken(rawToken));
        token.setExpiresAt(refreshTokenExpiresAt());
        return token;
    }
}
