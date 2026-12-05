package ctu.project.duricare.identity.controller;

import java.security.Principal;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.identity.dto.AccessTokenResponse;
import ctu.project.duricare.identity.dto.LoginRequest;
import ctu.project.duricare.identity.dto.LoginResponse;
import ctu.project.duricare.identity.dto.UserSummary;
import ctu.project.duricare.identity.exception.AuthFailure;
import ctu.project.duricare.identity.security.AuthCookies;
import ctu.project.duricare.identity.service.AuthService;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthService auth;
    private final AuthCookies cookies;

    public AuthController(AuthService auth, AuthCookies cookies) {
        this.auth = auth;
        this.cookies = cookies;
    }

    public record CsrfResponse(String token, String headerName) {
    }

    public record ErrorResponse(String message) {
    }

    /**
     * Materialize Spring's deferred CSRF token, without creating an HttpSession.
     * The body also supports a frontend on another host that cannot read backend cookies.
     */
    @GetMapping("/csrf")
    public ResponseEntity<CsrfResponse> csrf(CsrfToken csrf) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(new CsrfResponse(csrf.getToken(), csrf.getHeaderName()));
    }

    @PostMapping("/login")
    public ResponseEntity<LoginResponse> login(@Valid @RequestBody LoginRequest request, CsrfToken csrf,
            HttpServletResponse response) {
        AuthService.LoginResult result = auth.login(request);
        csrf.getToken(); // Login alone also issues XSRF-TOKEN if the browser has no CSRF cookie yet.
        // Append directly: a ResponseEntity Set-Cookie header would replace Spring's CSRF cookie.
        response.addHeader(HttpHeaders.SET_COOKIE,
                cookies.issue(result.rawRefreshToken(), result.expiresAt()).toString());
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(result.response());
    }

    @PostMapping("/refresh")
    public ResponseEntity<AccessTokenResponse> refresh(
            @CookieValue(name = AuthCookies.REFRESH_COOKIE, required = false) String token,
            HttpServletResponse response) {
        AuthService.RefreshResult result = auth.refresh(token);
        response.addHeader(HttpHeaders.SET_COOKIE,
                cookies.issue(result.rawRefreshToken(), result.expiresAt()).toString());
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(result.response());
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(Principal principal,
            @CookieValue(name = AuthCookies.REFRESH_COOKIE, required = false) String token) {
        auth.logout(principal.getName(), token);
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookies.clear().toString()).build();
    }

    @GetMapping("/me")
    public ResponseEntity<UserSummary> me(Principal principal) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(auth.me(principal.getName()));
    }

    @ExceptionHandler(AuthFailure.class)
    public ResponseEntity<ErrorResponse> failure(AuthFailure failure) {
        return ResponseEntity.status(401).header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(new ErrorResponse(failure.getMessage()));
    }
}
