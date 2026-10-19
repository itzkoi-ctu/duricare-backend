package ctu.project.DuriCare.auth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.*;

@SpringJUnitConfig(SecurityConfigTest.TestConfig.class)
@WebAppConfiguration
@TestPropertySource(properties = {"jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "cors.allowed-origins=http://localhost:5173", "auth.csrf-cookie-secure=false"})
class SecurityConfigTest {
    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @Import({SecurityConfig.class, JwtService.class, StubController.class})
    static class TestConfig {
        @org.springframework.context.annotation.Bean
        UserRepository users() {
            return org.mockito.Mockito.mock(UserRepository.class);
        }
    }

    @RestController
    static class StubController {
        @RequestMapping("/api/overview")
        String overview(java.security.Principal principal) {
            return principal.getName();
        }

        @PostMapping("/api/agent/ask")
        String ask() {
            return "ok";
        }

        @GetMapping("/api/auth/csrf")
        String probe() {
            return "public";
        }

        @PostMapping({"/api/auth/refresh", "/api/auth/logout"})
        String refresh() {
            return "ok";
        }
    }

    @Autowired
    WebApplicationContext context;
    @Autowired
    JwtService jwt;
    MockMvc mvc;

    @BeforeEach
    void setup() {
        var users = context.getBean(UserRepository.class);
        org.mockito.Mockito.reset(users);
        org.mockito.Mockito.when(users.findByEmail("admin@test.invalid")).thenReturn(java.util.Optional.of(JwtServiceTest.admin()));
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
    }

    @Test
    void protectedApiReturns401AndValidBearerPassesWithoutSession() throws Exception {
        mvc.perform(get("/api/overview")).andExpect(status().isUnauthorized()).andExpect(content().json("{\"error\":\"unauthorized\"}"));
        mvc.perform(get("/api/overview").header("Authorization", "Bearer invalid")).andExpect(status().isUnauthorized());
        var result = mvc.perform(get("/api/overview").header("Authorization", "Bearer " + jwt.generateAccessToken(JwtServiceTest.admin())))
                .andExpect(status().isOk()).andExpect(content().string("admin@test.invalid")).andReturn();
        assertThat(result.getRequest().getSession(false)).isNull();
        mvc.perform(post("/api/agent/ask")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/agent/ask").header("Authorization", "Bearer " + jwt.generateAccessToken(JwtServiceTest.admin())))
                .andExpect(status().isOk());
        mvc.perform(get("/api/auth/csrf")).andExpect(status().isOk());
        mvc.perform(get("/api/auth/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void refreshAndLogoutNeedCsrfEvenWithValidBearer() throws Exception {
        mvc.perform(post("/api/auth/refresh")).andExpect(status().isForbidden());
        mvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + jwt.generateAccessToken(JwtServiceTest.admin())))
                .andExpect(status().isForbidden());
    }

    @Test
    void realCsrfCookieAndHeaderWorkWithoutHttpSession() throws Exception {
        var rejected = mvc.perform(post("/api/auth/refresh")).andExpect(status().isForbidden()).andReturn();
        var cookie = rejected.getResponse().getCookie("XSRF-TOKEN");
        assertThat(cookie).isNotNull();
        assertThat(cookie.isHttpOnly()).isFalse();
        mvc.perform(post("/api/auth/refresh").cookie(cookie).header("X-XSRF-TOKEN", cookie.getValue()))
                .andExpect(status().isOk());
        mvc.perform(post("/api/auth/refresh").cookie(cookie).header("X-XSRF-TOKEN", "invalid"))
                .andExpect(status().isForbidden());
        assertThat(rejected.getRequest().getSession(false)).isNull();
    }

    @Test
    void credentialedCorsOnlyAllowsExplicitOriginsAndRejectsWildcardConfig() throws Exception {
        mvc.perform(options("/api/alerts/16/resolve").header("Origin", "http://localhost:5173")
                        .header("Access-Control-Request-Method", "PATCH").header("Access-Control-Request-Headers", "authorization,content-type"))
                .andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"))
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
        mvc.perform(options("/api/overview").header("Origin", "https://untrusted.invalid").header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden());
        assertThatThrownBy(() -> new SecurityConfig().corsConfigurationSource("*")).isInstanceOf(IllegalArgumentException.class);
    }
}
