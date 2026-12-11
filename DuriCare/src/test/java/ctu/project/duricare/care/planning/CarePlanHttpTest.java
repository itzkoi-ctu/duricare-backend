package ctu.project.duricare.care.planning;

import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.SecurityContextHolderFilter;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.filter.DelegatingFilterProxy;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import ctu.project.duricare.care.planning.controller.CarePlanController;
import ctu.project.duricare.care.planning.controller.CarePlanExceptionHandler;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.ICarePlanService;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.AuthorizationExceptionHandler;
import ctu.project.duricare.identity.security.CurrentUserContext;

import static org.assertj.core.api.Assertions.assertThat;

/** Actual loopback HTTP, Spring method security and PostgreSQL. Auth identity injection is an explicit fake. */
class CarePlanHttpTest extends CarePlanDatabaseFixture {
    private AnnotationConfigWebApplicationContext context;
    private WebServer web;
    private String url;
    private final HttpClient http = HttpClient.newBuilder().cookieHandler(new java.net.CookieManager()).build();

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @EnableMethodSecurity
    static class Fixture {
        @Bean
        SecurityFilterChain filters(HttpSecurity security, CurrentUserContext users) throws Exception {

            Filter actor = (request, response, chain) -> {
                String role = ((jakarta.servlet.http.HttpServletRequest) request).getHeader("X-TEST-ROLE");
                if (role == null) {
                    chain.doFilter(request, response);
                    return;
                }
                String email = role.equals("OWNER")
                        ? "owner@test.invalid"
                        : role.equals("EXPERT") ? "expert@test.invalid" : "admin@test.invalid";
                try (var ignored = users.withIdentity(new CurrentUserContext.Identity(email, Role.valueOf(role),
                        role.equals("OWNER") ? 4L : null, false))) {
                    chain.doFilter(request, response);
                }
            };

            return security.addFilterAfter(actor, SecurityContextHolderFilter.class)
                    .authorizeHttpRequests(a -> a.anyRequest().authenticated())
                    .exceptionHandling(e -> e.authenticationEntryPoint((q, r, f) -> r.setStatus(401))).build();
        }
    }

    @RestController
    static class TestCsrfController {
        @GetMapping("/test/csrf")
        public Map<String, String> token(CsrfToken token) {
            return Map.of("token", token.getToken(), "header", token.getHeaderName());
        }
    }

    @BeforeEach
    void start() {
        context = new AnnotationConfigWebApplicationContext();
        context.register(Fixture.class);
        context.addBeanFactoryPostProcessor(factory -> {
            factory.registerSingleton("carePlanService", service);
            factory.registerSingleton("fixtureUsers", users);
        });
        context.register(CarePlanController.class, CarePlanExceptionHandler.class, AuthorizationExceptionHandler.class,
                TestCsrfController.class);
        var factory = new TomcatServletWebServerFactory();
        factory.setPort(0);
        factory.setAddress(InetAddress.getLoopbackAddress());
        web = factory.getWebServer(servlet -> {
            context.setServletContext(servlet);
            context.refresh();
            servlet.addFilter("security", new DelegatingFilterProxy("springSecurityFilterChain", context))
                    .addMappingForUrlPatterns(EnumSet.of(DispatcherType.REQUEST), true, "/*");
            var dispatcher = servlet.addServlet("dispatcher", new DispatcherServlet(context));
            dispatcher.addMapping("/");
            dispatcher.setLoadOnStartup(1);
        });
        web.start();
        url = "http://localhost:" + web.getPort() + "/api/v2/care";
    }

    @AfterEach
    void stop() {
        if (web != null) {
            web.stop();
        }
        if (context != null) {
            context.close();
        }
    }

    @Test
    void anonymousEveryReadDeniedAndExpertHasNoOperationalAccess() throws Exception {
        for (String path : List.of("/capabilities?farmId=4", "/zones/12/context?farmId=4", "/plans?farmId=4&zoneId=12",
                "/tasks?farmId=4&zoneId=12&from=2026-12-01&to=2026-12-30", "/rules?farmId=4&zoneId=12",
                "/zones/12/reminder-preference?farmId=4")) {
            assertThat(get(path, null).statusCode()).isEqualTo(401);
            assertThat(get(path, "EXPERT").statusCode()).isEqualTo(403);
        }
    }

    @Test
    void actualHttpReturnsScopedContextAndNoStore() throws Exception {
        var response = get("/zones/12/context?farmId=4", "OWNER");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        assertThat(response.body()).contains("TEST-CCP", "representativeTreeIsNotCensus");
        assertThat(get("/zones/13/context?farmId=5", "OWNER").statusCode()).isEqualTo(403);
    }

    @Test
    void planPreviewGetKeepsLegacyShapeAndScopesReplacementBeforeReturningIt() throws Exception {
        UUID plan;
        try (var ignored = owner()) {
            setupCycle();
            plan = UUID.fromString(draft("INSPECT", null).at("/result/planId").asString());
        }
        String path = "/plans/" + plan + "?farmId=4&zoneId=12";
        assertThat(get(path, null).statusCode()).isEqualTo(401);
        assertThat(get(path, "EXPERT").statusCode()).isEqualTo(403);
        var response = get(path, "OWNER");
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Cache-Control")).contains("no-store");
        var json = CareCommandCodec.JSON.readTree(response.body());
        assertThat(json.has("head") && json.has("revision") && json.has("tasks")).isTrue();
        assertThat(json.at("/prospectiveBudget/status").asString()).isEqualTo("NOT_APPLICABLE");
        assertThat(json.at("/prospectiveBudget/scope/actorId").asString()).isEqualTo("7");
        assertThat(get(path + "&replacingPlanId=" + UUID.randomUUID(), "OWNER").statusCode()).isEqualTo(404);
        assertThat(get(path + "&replacingPlanId=NOT-UUID", "OWNER").statusCode()).isEqualTo(400);
        assertThat(get(path.replace("farmId=4&zoneId=12", "farmId=5&zoneId=13"), "OWNER").statusCode())
                .isEqualTo(403);
        assertThat(get("/plans/" + plan + "?farmId=4", "OWNER").statusCode()).isEqualTo(200);
        assertThat(count("ccp_task")).isZero();
    }

    @Test
    void invalidDateAndIdentifiersGiveSafe400() throws Exception {
        assertThat(get("/zones/012/context?farmId=4", "OWNER").statusCode()).isEqualTo(400);
        assertThat(get("/tasks?farmId=4&zoneId=12&from=oops&to=2026-12-30", "OWNER").statusCode()).isEqualTo(400);
    }

    @Test
    void csrfWriteCannotBypassAcceptance() throws Exception {
        var request = HttpRequest.newBuilder(URI.create(url + "/operations")).header("X-TEST-ROLE", "OWNER")
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString("{}")).build();
        assertThat(http.send(request, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(403);
        assertThat(count("ccp_operation")).isZero();
    }

    @Test
    void csrfAuthorizedRealHttpCommandPersistsAndReplaysExactReceipt() throws Exception {
        var csrfRequest = HttpRequest.newBuilder(URI.create(url.replace("/api/v2/care", "/test/csrf")))
                .header("X-TEST-ROLE", "OWNER").GET().build();
        var csrf = CareCommandCodec.JSON.readTree(http.send(csrfRequest, HttpResponse.BodyHandlers.ofString()).body());
        var command = command("SET_REMINDER_PREFERENCE", obj().put("expectedVersion", "0").put("careReminders", true));
        var request = HttpRequest.newBuilder(URI.create(url + "/operations")).header("X-TEST-ROLE", "OWNER")
                .header("Content-Type", "application/json")
                .header(csrf.get("header").asString(), csrf.get("token").asString())
                .POST(HttpRequest.BodyPublishers.ofString(command.toString())).build();
        var first = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(first.statusCode()).isEqualTo(200);
        var second = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(second.statusCode()).isEqualTo(200);
        assertThat(CareCommandCodec.JSON.readTree(second.body()))
                .isEqualTo(CareCommandCodec.JSON.readTree(first.body()));
        assertThat(count("ccp_operation")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT enabled FROM ccp_reminder_subscription", Boolean.class)).isTrue();
    }

    private HttpResponse<String> get(String path, String role) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(url + path));
        if (role != null) {
            request.header("X-TEST-ROLE", role);
        }
        return http.send(request.GET().build(), HttpResponse.BodyHandlers.ofString());
    }
}
