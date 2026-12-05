package ctu.project.duricare.identity.service;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;

import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.identity.dto.AccessTokenResponse;
import ctu.project.duricare.identity.dto.LoginRequest;
import ctu.project.duricare.identity.dto.LoginResponse;
import ctu.project.duricare.identity.dto.UserSummary;
import ctu.project.duricare.identity.entity.RefreshToken;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.AuthFailure;
import ctu.project.duricare.identity.repository.RefreshTokenRepository;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.JwtService;

@Service
@Slf4j
public class AuthService {
    private static final String LOGIN_FAILURE = "Sai email hoặc mật khẩu";
    private final UserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final PasswordEncoder passwords;
    private final JwtService jwt;
    private final String dummyPasswordHash;

    public AuthService(UserRepository users, RefreshTokenRepository refreshTokens, PasswordEncoder passwords,
            JwtService jwt) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.passwords = passwords;
        this.jwt = jwt;
        // Match BCrypt even for unknown emails, without storing or logging submitted passwords.
        this.dummyPasswordHash = passwords.encode(jwt.generateRefreshToken());
    }

    public record LoginResult(LoginResponse response, String rawRefreshToken, Instant expiresAt) {
        @Override
        public String toString() {
            return "LoginResult[tokens redacted]";
        }
    }

    public record RefreshResult(AccessTokenResponse response, String rawRefreshToken, Instant expiresAt) {
        @Override
        public String toString() {
            return "RefreshResult[tokens redacted]";
        }
    }

    @Transactional
    public LoginResult login(LoginRequest request) {
        // Share the user lock with refresh/logout and OWNER status changes. A completed disable
        // cannot be followed by a login persisting an unrevoked session from stale account state.
        String email = normalize(request.email());
        User user = users.findIdByEmail(email).flatMap(users::findByIdForUpdate).orElse(null);
        if (user != null && !email.equals(user.getEmail())) {
            user = null;
        }
        boolean matches = false;
        if (request.password().getBytes(StandardCharsets.UTF_8).length <= 72) {
            try {
                matches = passwords.matches(request.password(),
                        user == null ? dummyPasswordHash : user.getPasswordHash());
            } catch (IllegalArgumentException ignored) {
                /* Corrupt hash or unsupported credential: generic failure. */ }
        }
        if (user == null || !matches || !user.isEnabled()) {
            throw new AuthFailure(LOGIN_FAILURE);
        }
        String raw = jwt.generateRefreshToken();
        RefreshToken record = jwt.createRefreshTokenRecord(user, raw);
        refreshTokens.save(record);
        return new LoginResult(new LoginResponse(jwt.generateAccessToken(user), UserSummary.from(user)), raw,
                record.getExpiresAt());
    }

    // Commit family revocation before the controller translates AuthFailure into generic HTTP 401.
    @Transactional(noRollbackFor = AuthFailure.class)
    public RefreshResult refresh(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new AuthFailure("Phiên đăng nhập không hợp lệ");
        }
        String hash = jwt.hashRefreshToken(rawToken);
        Long userId = refreshTokens.findUserIdByTokenHash(hash)
                .orElseThrow(() -> new AuthFailure("Phiên đăng nhập không hợp lệ"));
        // All rotations/reuse responses for this user are serialized, including different family rows.
        User user = users.findByIdForUpdate(userId).orElseThrow(() -> new AuthFailure("Phiên đăng nhập không hợp lệ"));
        RefreshToken record = refreshTokens.findByTokenHash(hash)
                .orElseThrow(() -> new AuthFailure("Phiên đăng nhập không hợp lệ"));
        if (record.isRevoked()) {
            UUID familyId = record.getFamilyId();
            refreshTokens.revokeFamily(familyId);
            log.warn("Refresh token reuse detected userId={} familyId={}; revoked entire family", userId, familyId);
            throw new AuthFailure("Phiên đăng nhập không hợp lệ");
        }
        if (!record.getExpiresAt().isAfter(Instant.now()) || !user.isEnabled()) {
            throw new AuthFailure("Phiên đăng nhập không hợp lệ");
        }
        String access = jwt.generateAccessToken(user);
        String replacement = jwt.generateRefreshToken();
        RefreshToken next = jwt.createRefreshTokenRecord(user, replacement);
        next.setFamilyId(record.getFamilyId());
        // Keep the login session's absolute expiry; rotation does not silently extend it forever.
        next.setExpiresAt(record.getExpiresAt());
        record.setRevoked(true);
        refreshTokens.save(record);
        refreshTokens.save(next);
        return new RefreshResult(new AccessTokenResponse(access), replacement, next.getExpiresAt());
    }

    @Transactional
    public void logout(String email, String rawToken) {
        User current = enabledUser(email);
        User user = users.findByIdForUpdate(current.getId()).filter(User::isEnabled)
                .orElseThrow(() -> new AuthFailure("Phiên đăng nhập không hợp lệ"));
        if (rawToken != null && !rawToken.isBlank()) {
            refreshTokens.findByTokenHashAndUser_Id(jwt.hashRefreshToken(rawToken), user.getId()).ifPresent(record -> {
                // Also covers an in-flight rotation that completed before this logout acquired the lock.
                refreshTokens.revokeFamily(record.getFamilyId());
            });
        }
    }

    @Transactional(readOnly = true)
    public UserSummary me(String email) {
        return UserSummary.from(enabledUser(email));
    }

    private User enabledUser(String email) {
        return users.findByEmail(normalize(email)).filter(User::isEnabled)
                .orElseThrow(() -> new AuthFailure("Phiên đăng nhập không hợp lệ"));
    }

    private static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }
}
