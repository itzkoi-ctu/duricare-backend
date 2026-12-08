package ctu.project.duricare.care.planning;

import java.net.CookieManager;
import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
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
import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.ai.config.CareAiSettings;
import ctu.project.duricare.care.planning.ai.controller.CareAiController;
import ctu.project.duricare.care.planning.ai.controller.CareAiExceptionHandler;
import ctu.project.duricare.care.planning.ai.service.CareAiContextCollector;
import ctu.project.duricare.care.planning.ai.service.CareAiKnowledgePort;
import ctu.project.duricare.care.planning.ai.service.CareAiProposalService;
import ctu.project.duricare.care.planning.config.CarePlanSettings;
import ctu.project.duricare.care.planning.controller.CarePlanController;
import ctu.project.duricare.care.planning.controller.CarePlanExceptionHandler;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CareRuleService;
import ctu.project.duricare.care.planning.service.ICarePlanService;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.AuthorizationExceptionHandler;
import ctu.project.duricare.identity.security.CurrentUserContext;

import static org.assertj.core.api.Assertions.assertThat;

/** Actual loopback HTTP, Spring method security and PostgreSQL. Auth identity injection is an explicit fake. */
class CareAiHttpTest extends CarePlanDatabaseFixture {
    private AnnotationConfigWebApplicationContext context;
    private WebServer web;
    private String url;
    private CareAiProposalService ai;
    private final HttpClient http = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @EnableMethodSecurity
    static class Fixture {
        @Bean
        SecurityFilterChain filters(HttpSecurity security, CurrentUserContext users) throws Exception {

            Filter actor = (request, response, chain) -> {
                String role = ((HttpServletRequest) request).getHeader("X-TEST-ROLE");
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
        start(false);
    }

    private void start(boolean enabled) {
        var rules = new CareRuleService(repository, refs -> false, clock);
        ai = new CareAiProposalService(repository, users, new CareAiSettings(enabled), new CarePlanSettings(true, false),
                new DataSourceTransactionManager(jdbc.getDataSource()),
                new CareAiContextCollector(repository, rules, clock), new CareAiKnowledgePort() {
                    public JsonNode retrieve(String stage, JsonNode refs) {
                        throw new AssertionError("NO_PROVIDER");
                    }
                    public <V> V admit(JsonNode refs, Supplier<V> action) {
                        throw new AssertionError("NO_PROVIDER");
                    }
                }, (farm, now) -> obj(), (input, cancelled) -> {
                    throw new AssertionError("NO_MODEL");
                }, clock);
        context = new AnnotationConfigWebApplicationContext();
        context.register(Fixture.class);
        context.addBeanFactoryPostProcessor(factory -> {
            factory.registerSingleton("aiService", ai);
            factory.registerSingleton("fixtureUsers", users);
        });
        context.register(CareAiController.class, CareAiExceptionHandler.class, CarePlanExceptionHandler.class,
                AuthorizationExceptionHandler.class, TestCsrfController.class);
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
        if (ai != null) {
            ai.close();
        }
    }

    @Test
    void anonymousAndExpertCannotObserveFlagOrMissingSchema() throws Exception {
        String path = "/ai-proposals/11111111-1111-4111-8111-111111111111?farmId=4&zoneId=12";
        assertThat(get(path, null).statusCode()).isEqualTo(401);
        assertThat(get(path, "EXPERT").statusCode()).isEqualTo(403);
        assertThat(get(path.replace("farmId=4&zoneId=12", "farmId=5&zoneId=13"), "OWNER").statusCode()).isEqualTo(403);
        var own = get(path, "OWNER");
        assertThat(own.statusCode()).isEqualTo(503);
        assertThat(own.body()).contains("CCPA_DISABLED").doesNotContain("SELECT", "password", "jdbc:");
        assertThat(own.headers().firstValue("Cache-Control")).contains("no-store");
    }

    @Test
    void csrfProtectedPostDoesNotAdmitJob() throws Exception {
        var request = HttpRequest.newBuilder(URI.create(url + "/ai-proposals")).header("X-TEST-ROLE", "OWNER")
                .header("Content-Type", "application/json").POST(HttpRequest.BodyPublishers.ofString("{}")).build();
        assertThat(http.send(request, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(403);
        assertThat(count("ccp_operation")).isZero();
    }

    @Test
    void csrfAuthorizedOversizedBodyIsBoundedAndSafe400() throws Exception {
        var csrfRequest = HttpRequest.newBuilder(URI.create(url.replace("/api/v2/care", "/test/csrf")))
                .header("X-TEST-ROLE", "OWNER").GET().build();
        var csrf = CareCommandCodec.JSON.readTree(http.send(csrfRequest, HttpResponse.BodyHandlers.ofString()).body());
        var request = HttpRequest.newBuilder(URI.create(url + "/ai-proposals")).header("X-TEST-ROLE", "OWNER")
                .header("Content-Type", "application/json")
                .header(csrf.get("header").asString(), csrf.get("token").asString())
                .POST(HttpRequest.BodyPublishers.ofString("x".repeat(262145))).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(response.body()).contains("CCPA_INVALID_REQUEST");
    }


    @Test
    void outsideCycleReturnsSpecific422OverHttpWithoutAdmittingAJob() throws Exception {
        stop();
        jdbc.execute("SET duricare.care_ai_migration='CCPA-EXPAND-1';SET duricare.care_ai_runtime_role='"
                + System.getenv("IOTLAB_TEST_DB_USERNAME") + "';"
                + Files.readString(Path.of("src/main/resources/db/crop-care-ai-plan-001.sql")));
        try (var owner = owner()) {
            setupCycle();
        }
        start(true);
        var input = CareAiTestData.request(
                jdbc.queryForObject("SELECT snapshot_hash FROM ccp_profile_revision", String.class), cycleVersion());
        input.put("windowStart", "2026-12-30").put("windowEnd", "2027-01-01");
        input.set("requestedKinds", CareCommandCodec.JSON.createArrayNode().add("INSPECT"));
        var tokenRequest = HttpRequest.newBuilder(URI.create(url.replace("/api/v2/care", "/test/csrf")))
                .header("X-TEST-ROLE", "OWNER").GET().build();
        var csrf = CareCommandCodec.JSON.readTree(
                http.send(tokenRequest, HttpResponse.BodyHandlers.ofString()).body());
        var request = HttpRequest.newBuilder(URI.create(url + "/ai-proposals")).header("X-TEST-ROLE", "OWNER")
                .header("Content-Type", "application/json")
                .header(csrf.get("header").asString(), csrf.get("token").asString())
                .POST(HttpRequest.BodyPublishers.ofString(input.toString())).build();
        var response = http.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(422);
        assertThat(response.body()).contains("CCPA_WINDOW_OUTSIDE_CYCLE")
                .doesNotContain("SELECT", "jdbc:", "password");
        assertThat(count("ccp_ai_job")).isZero();
        assertThat(count("ccp_ai_attempt")).isZero();
    }

    private HttpResponse<String> get(String path, String role) throws Exception {
        var request = HttpRequest.newBuilder(URI.create(url + path));
        if (role != null) {
            request.header("X-TEST-ROLE", role);
        }
        return http.send(request.GET().build(), HttpResponse.BodyHandlers.ofString());
    }
}
