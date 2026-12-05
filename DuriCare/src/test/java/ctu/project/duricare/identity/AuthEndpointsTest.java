package ctu.project.duricare.identity;

import java.time.Instant;
import java.util.Optional;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.identity.controller.AuthController;
import ctu.project.duricare.identity.dto.LoginRequest;
import ctu.project.duricare.identity.entity.RefreshToken;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.AuthFailure;
import ctu.project.duricare.identity.repository.RefreshTokenRepository;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.AuthCookies;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.identity.security.SecurityConfig;
import ctu.project.duricare.identity.service.AuthService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.isNotNull;
import static org.mockito.Mockito.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.startsWith;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringJUnitConfig(AuthEndpointsTest.Config.class)
@WebAppConfiguration
@TestPropertySource(properties = {"jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "cors.allowed-origins=http://localhost:5173", "auth.csrf-cookie-secure=false",
        "auth.refresh-cookie-secure=false", "auth.cookie-same-site=Lax"})
class AuthEndpointsTest {
    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, JwtService.class, AuthService.class, AuthController.class, AuthCookies.class})
    static class Config {
        @Bean
        UserRepository users() {
            return mock(UserRepository.class);
        }

        @Bean
        RefreshTokenRepository tokens() {
            return mock(RefreshTokenRepository.class);
        }
    }

    @Autowired
    WebApplicationContext context;
    @Autowired
    UserRepository users;
    @Autowired
    RefreshTokenRepository tokens;
    @Autowired
    PasswordEncoder passwords;
    @Autowired
    JwtService jwt;
    @Autowired
    AuthService auth;
    MockMvc mvc;
    User admin;
    final JsonMapper json = JsonMapper.builder().build();

    @BeforeEach
    void setup() {
        reset(users, tokens);
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        admin = JwtServiceTest.admin();
        admin.setId(1L);
        admin.setPasswordHash(passwords.encode("test-password"));
        when(users.findByEmail(admin.getEmail())).thenReturn(Optional.of(admin));
        when(users.findIdByEmail(admin.getEmail())).thenReturn(Optional.of(admin.getId()));
        when(users.findByIdForUpdate(1L)).thenReturn(Optional.of(admin));
    }

    @Test
    void loginRefreshLogoutUsesRealCsrfCookieAndHashOnlyPersistence() throws Exception {
        var bootstrap = mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk())
                .andExpect(jsonPath("$.headerName").value("X-XSRF-TOKEN")).andReturn();
        Cookie csrf = bootstrap.getResponse().getCookie("XSRF-TOKEN");
        assertThat(csrf).isNotNull();
        assertThat(csrf.isHttpOnly()).isFalse();
        assertThat(csrf.getPath()).isEqualTo("/");
        assertThat(bootstrap.getRequest().getSession(false)).isNull();
        var login = mvc
                .perform(post("/api/auth/login").contentType("application/json")
                        .content("{\"email\":\"ADMIN@test.invalid\",\"password\":\"test-password\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.role").value("ADMIN"))
                .andExpect(content().json(
                        "{\"user\":{\"id\":1,\"email\":\"admin@test.invalid\",\"role\":\"ADMIN\",\"farmId\":null}}"))
                .andReturn();
        assertThat(login.getResponse().getCookie("XSRF-TOKEN")).isNotNull();
        assertThat(login.getResponse().getHeaders("Set-Cookie")).anyMatch(value -> value.startsWith("XSRF-TOKEN="))
                .anyMatch(value -> value.startsWith("refreshToken="));
        Cookie refresh = login.getResponse().getCookie("refreshToken");
        assertThat(refresh.isHttpOnly()).isTrue();
        assertThat(refresh.getPath()).isEqualTo("/api/auth");
        assertThat(refresh.getMaxAge()).isBetween(2591998, 2592000);
        assertThat(login.getResponse().getContentAsString()).doesNotContain("passwordHash", refresh.getValue());
        String access = json.readTree(login.getResponse().getContentAsString()).get("accessToken").asText();
        var saved = ArgumentCaptor.forClass(RefreshToken.class);
        verify(tokens).save(saved.capture());
        RefreshToken record = saved.getValue();
        assertThat(record.getTokenHash()).isEqualTo(jwt.hashRefreshToken(refresh.getValue())).hasSize(64);
        when(tokens.findByTokenHash(record.getTokenHash())).thenReturn(Optional.of(record));
        when(tokens.findUserIdByTokenHash(record.getTokenHash())).thenReturn(Optional.of(1L));
        var refreshed = mvc.perform(post("/api/auth/refresh").cookie(csrf, refresh)
                .header("X-XSRF-TOKEN", csrf.getValue()).header("Authorization", "Bearer expired-or-invalid"))
                .andExpect(status().isOk()).andReturn();
        String newAccess = json.readTree(refreshed.getResponse().getContentAsString()).get("accessToken").asText();
        assertThat(json.readTree(refreshed.getResponse().getContentAsString()).propertyNames())
                .containsExactly("accessToken");
        assertThat(newAccess).isNotEqualTo(access);
        Cookie rotated = refreshed.getResponse().getCookie("refreshToken");
        assertThat(rotated).isNotNull();
        assertThat(rotated.getValue()).isNotEqualTo(refresh.getValue());
        assertThat(record.isRevoked()).isTrue();
        verify(tokens, times(3)).save(saved.capture()); // Initial token, old revocation, new token.
        RefreshToken next = saved.getAllValues().get(saved.getAllValues().size() - 1);
        assertThat(next.getFamilyId()).isEqualTo(record.getFamilyId());
        assertThat(next.getExpiresAt()).isEqualTo(record.getExpiresAt());
        when(tokens.findByTokenHashAndUser_Id(next.getTokenHash(), 1L)).thenReturn(Optional.of(next));
        when(tokens.revokeFamily(record.getFamilyId())).thenAnswer(invocation -> {
            record.setRevoked(true);
            next.setRevoked(true);
            return 2;
        });
        mvc.perform(post("/api/auth/refresh").cookie(csrf, refresh)).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/logout").cookie(csrf, refresh).header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + newAccess)).andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(admin.getEmail()))
                .andExpect(jsonPath("$.id").value(admin.getId()));
        var logout = mvc.perform(post("/api/auth/logout").cookie(csrf, rotated).header("X-XSRF-TOKEN", csrf.getValue())
                .header("Authorization", "Bearer " + newAccess)).andExpect(status().isNoContent()).andReturn();
        assertThat(logout.getResponse().getCookie("refreshToken").getMaxAge()).isZero();
        assertThat(record.isRevoked()).isTrue();
        mvc.perform(post("/api/auth/refresh").cookie(csrf, refresh).header("X-XSRF-TOKEN", csrf.getValue()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void genericLoginFailuresAndDisabledUser() throws Exception {
        for (String email : new String[]{admin.getEmail(), "unknown@test.invalid"}) {
            mvc.perform(post("/api/auth/login").contentType("application/json")
                    .content("{\"email\":\"" + email + "\",\"password\":\"wrong\"}"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.message").value("Sai email hoặc mật khẩu"));
        }
        admin.setEnabled(false);
        assertThatThrownBy(() -> auth.login(new LoginRequest(admin.getEmail(), "test-password")))
                .isInstanceOf(AuthFailure.class);
        assertThatThrownBy(() -> auth.me(admin.getEmail())).isInstanceOf(AuthFailure.class);
        verify(tokens, never()).save(any());
    }

    @Test
    void refreshRejectsMissingUnknownExpiredRevokedAndDisabledUsers() {
        assertThatThrownBy(() -> auth.refresh(null)).isInstanceOf(AuthFailure.class);
        assertThatThrownBy(() -> auth.refresh("unknown")).isInstanceOf(AuthFailure.class);
        var token = jwt.createRefreshTokenRecord(admin, "test-opaque-token");
        when(tokens.findUserIdByTokenHash(token.getTokenHash())).thenReturn(Optional.of(1L));
        when(tokens.findByTokenHash(token.getTokenHash())).thenReturn(Optional.of(token));
        token.setExpiresAt(Instant.now().minusSeconds(1));
        assertThatThrownBy(() -> auth.refresh("test-opaque-token")).isInstanceOf(AuthFailure.class);
        token.setExpiresAt(Instant.now().plusSeconds(60));
        token.setRevoked(true);
        assertThatThrownBy(() -> auth.refresh("test-opaque-token")).isInstanceOf(AuthFailure.class);
        token.setRevoked(false);
        admin.setEnabled(false);
        assertThatThrownBy(() -> auth.refresh("test-opaque-token")).isInstanceOf(AuthFailure.class);
    }

    @Test
    void logoutCannotRevokeAnotherUsersTokenAndCookiesAreSecureByDefault() {
        when(tokens.findByTokenHashAndUser_Id(jwt.hashRefreshToken("foreign-token"), 1L)).thenReturn(Optional.empty());
        auth.logout(admin.getEmail(), "foreign-token");
        verify(tokens, never()).save(any());
        verify(tokens, never()).findByTokenHash(any());
        var cookie = new AuthCookies(true, "None").issue("test", Instant.now().plusSeconds(60));
        assertThat(cookie.isSecure()).isTrue();
        assertThat(cookie.isHttpOnly()).isTrue();
        assertThat(cookie.getSameSite()).isEqualTo("None");
        assertThatThrownBy(() -> new AuthCookies(false, "None")).isInstanceOf(IllegalArgumentException.class);
    }
}
