package ctu.project.duricare.notification;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;

import jakarta.servlet.DispatcherType;

import com.sun.net.httpserver.HttpServer;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.MapPropertySource;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.filter.DelegatingFilterProxy;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.AuthorizationExceptionHandler;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.identity.security.SecurityConfig;
import ctu.project.duricare.identity.security.ZoneScopeLookup;
import ctu.project.duricare.notification.client.TelegramBotClient;
import ctu.project.duricare.notification.client.TelegramNotificationSender;
import ctu.project.duricare.notification.config.NotificationConfiguration;
import ctu.project.duricare.notification.controller.NotificationController;
import ctu.project.duricare.notification.controller.TelegramWebhookController;
import ctu.project.duricare.notification.dto.ZoneNotification;
import ctu.project.duricare.notification.exception.NotificationExceptionHandler;
import ctu.project.duricare.notification.service.NotificationSender;
import ctu.project.duricare.notification.worker.NotificationDeliveryWorker;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Real loopback HTTP on both sides, real Security/JWT and PostgreSQL. No production application scanning. */
class NotificationHttpIntegrationTest extends NotificationDatabaseFixture {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String SECRET = "TEST_ONLY_WEBHOOK_SECRET_1234567890";
    private AnnotationConfigWebApplicationContext webContext;
    private WebServer web;
    private HttpServer provider;
    private String baseUrl;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build();
    private final List<JsonNode> sent = new CopyOnWriteArrayList<>();
    private final AtomicInteger mode = new AtomicInteger();
    private final AtomicInteger acknowledgments = new AtomicInteger();

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import({SecurityConfig.class, JwtService.class, CurrentUserContext.class, NotificationConfiguration.class,
            NotificationController.class, TelegramWebhookController.class, NotificationExceptionHandler.class,
            AuthorizationExceptionHandler.class, TelegramNotificationSender.class})
    static class Fixture {
        @Bean(destroyMethod = "close")
        DataSource dataSource() {
            TestDatabaseGuard.validateConfigured();
            var config = new HikariConfig();
            config.setJdbcUrl(System.getenv("IOTLAB_TEST_DB_URL"));
            config.setUsername(System.getenv("IOTLAB_TEST_DB_USERNAME"));
            config.setPassword(System.getenv("IOTLAB_TEST_DB_PASSWORD"));
            config.setMaximumPoolSize(1);
            config.setMinimumIdle(0);
            config.setConnectionTimeout(1000);
            return new HikariDataSource(config);
        }

        @Bean
        JdbcTemplate jdbcTemplate(DataSource ds) {
            return new JdbcTemplate(ds);
        }
        @Bean
        PlatformTransactionManager transactionManager(DataSource ds) {
            return new DataSourceTransactionManager(ds);
        }
        @Bean
        ZoneScopeLookup zoneScope() {
            return mock(ZoneScopeLookup.class);
        }

        @Bean
        UserRepository users(JdbcTemplate jdbc, @Value("${test.schema}") String schema) {
            var users = mock(UserRepository.class);
            when(users.findByEmail(anyString())).thenAnswer(
                    call -> jdbc.query("SELECT * FROM " + schema + ".app_user WHERE email=?", (row, number) -> {
                        User user = new User();
                        user.setId(row.getLong("id"));
                        user.setEmail(row.getString("email"));
                        user.setRole(Role.valueOf(row.getString("role")));
                        user.setEnabled(row.getBoolean("enabled"));
                        user.setOwnerAuthVersion(row.getLong("owner_auth_version"));
                        Long farmId = row.getObject("farm_id", Long.class);
                        if (farmId != null) {
                            Farm farm = new Farm();
                            farm.setId(farmId);
                            user.setFarm(farm);
                        }
                        return user;
                    }, call.<String>getArgument(0)).stream().findFirst());
            return users;
        }
    }

    @BeforeEach
    void startPrivateServers() throws Exception {
        provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/sendMessage", exchange -> {
            try {
                // With maxPoolSize1, this succeeds only if outbound HTTP holds no app DB connection.
                assertThat(webContext.getBean(JdbcTemplate.class).queryForObject("SELECT 1", Integer.class))
                        .isEqualTo(1);
                sent.add(JSON.readTree(exchange.getRequestBody().readAllBytes()));
                if (mode.get() == 2) {
                    Thread.sleep(350);
                }
                String body = mode.get() == 1
                        ? "{\"ok\":false}"
                        : "{\"ok\":true,\"result\":{\"message_id\":" + acknowledgments.incrementAndGet() + "}}";
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(mode.get() == 1 ? 503 : 200, bytes.length);
                exchange.getResponseBody().write(bytes);
            } catch (Exception failure) {
                try {
                    exchange.sendResponseHeaders(500, -1);
                } catch (Exception ignored) {
                }
            } finally {
                exchange.close();
            }
        });
        provider.start();
        webContext = new AnnotationConfigWebApplicationContext();
        webContext.getEnvironment().getPropertySources()
                .addFirst(new MapPropertySource("TEST-NOTIFICATION",
                        Map.of("test.schema", schema, "spring.jpa.properties.hibernate.default_schema", schema,
                                "jwt.secret", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=", "cors.allowed-origins",
                                "http://127.0.0.1:5199", "auth.csrf-cookie-secure", "false",
                                "notification.zone.enabled", "true", "notification.zone.bot-username", "TEST_bot",
                                "notification.zone.webhook-secret", SECRET, "notification.telegram.bot-token",
                                "TEST_NOT_A_TOKEN", "notification.telegram.chat-id", "TEST_LEGACY")));
        var factory = new TomcatServletWebServerFactory(0);
        factory.setAddress(InetAddress.getByName("127.0.0.1"));
        web = factory.getWebServer(servlet -> {
            webContext.setServletContext(servlet);
            webContext.register(Fixture.class);
            webContext.refresh();
            servlet.addServlet("dispatcher", new DispatcherServlet(webContext)).addMapping("/");
            servlet.addFilter("springSecurityFilterChain",
                    new DelegatingFilterProxy("springSecurityFilterChain", webContext))
                    .addMappingForUrlPatterns(EnumSet.of(DispatcherType.REQUEST), false, "/*");
        });
        web.start();
        baseUrl = "http://127.0.0.1:" + web.getPort();
        // Test-only loopback replacement; production code exposes no configurable provider host.
        ReflectionTestUtils.setField(webContext.getBean(TelegramBotClient.class), "endpoint",
                "http://127.0.0.1:" + provider.getAddress().getPort() + "/sendMessage");
    }

    @AfterEach
    void stopOnlyOwnedServers() {
        if (web != null) {
            web.stop();
        }
        if (webContext != null) {
            webContext.close();
        }
        if (provider != null) {
            provider.stop(0);
        }
    }

    private HttpResponse<String> request(String method, String path, String body, String email) throws Exception {
        var builder = HttpRequest.newBuilder(URI.create(baseUrl + path)).timeout(Duration.ofSeconds(8))
                .header("Content-Type", "application/json");
        if (email != null) {
            User user = webContext.getBean(UserRepository.class).findByEmail(email).orElseThrow();
            builder.header("Authorization", "Bearer " + webContext.getBean(JwtService.class).generateAccessToken(user));
        }
        return http.send(builder.method(method, HttpRequest.BodyPublishers.ofString(body)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private void connectOwner() throws Exception {
        var created = request("POST", "/api/notifications/telegram/link-intents", "{}", "owner-a@test.invalid");
        assertThat(created.statusCode()).isEqualTo(201);
        assertThat(created.headers().firstValue("cache-control")).contains("no-store");
        var json = JSON.readTree(created.body());
        String deep = json.path("deepLink").asString();
        byte[] body = message(1002, "/start " + deep.substring(deep.indexOf("dc_")), 600);
        var hook = HttpRequest.newBuilder(URI.create(baseUrl + "/api/notifications/telegram/webhook"))
                .timeout(Duration.ofSeconds(8)).header("Content-Type", "application/json")
                .header("X-Telegram-Bot-Api-Secret-Token", SECRET).POST(HttpRequest.BodyPublishers.ofByteArray(body));
        assertThat(http.send(hook.build(), HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
        var confirmed = request("POST",
                "/api/notifications/telegram/link-intents/" + json.path("intentId").asString() + "/confirm",
                "{\"expectedVersion\":\"1\",\"expectedBindingVersion\":\"0\"}", "owner-a@test.invalid");
        assertThat(confirmed.statusCode()).isEqualTo(200);
        var subscription = request("PUT", "/api/notifications/zones/101/subscription",
                "{\"expectedVersion\":\"0\",\"hardAlerts\":true,\"agenticAlerts\":false}", "owner-a@test.invalid");
        assertThat(subscription.statusCode()).isEqualTo(200);
    }

    private void committedAlert() {
        jdbc.update("INSERT INTO " + store.table("alert") + " VALUES(201,101,'HARD','TEST_PRIVATE_ALERT',?,false)",
                java.sql.Timestamp.from(Instant.now()));
        var template = webContext.getBean("notificationTransactions", TransactionTemplate.class);
        template.executeWithoutResult(t -> webContext.getBean(NotificationSender.class)
                .route(new ZoneNotification(201L, 101L, 10L, "HARD", "TEST legacy")));
    }

    @Test
    void completeHttpFlowDeliversOnlySelectedZoneAfterCommitWithoutHoldingPoolConnection() throws Exception {
        connectOwner();
        var forbidden = request("PUT", "/api/notifications/zones/102/subscription",
                "{\"expectedVersion\":\"0\",\"hardAlerts\":true,\"agenticAlerts\":true}", "owner-a@test.invalid");
        assertThat(forbidden.statusCode()).isEqualTo(403);
        committedAlert();
        webContext.getBean(NotificationDeliveryWorker.class).tick();
        var alerts = sent.stream().filter(n -> n.path("text").asString().contains("TEST_PRIVATE_ALERT")).toList();
        assertThat(alerts).hasSize(1);
        assertThat(alerts.get(0).path("chat_id").asString()).isEqualTo("1002");
        assertThat(jdbc.queryForObject("SELECT state FROM " + store.table("notification_delivery"), String.class))
                .isEqualTo("SENT");
        assertThat(webContext.getBeansOfType(NotificationSender.class)).hasSize(1);
    }

    @Test
    void realProviderFiveHundredBecomesUnknownAndDoesNotSendAgain() throws Exception {
        connectOwner();
        mode.set(1);
        int before = sent.size();
        committedAlert();
        var worker = webContext.getBean(NotificationDeliveryWorker.class);
        worker.tick();
        worker.tick();
        assertThat(sent).hasSize(before + 1);
        assertThat(jdbc.queryForObject("SELECT state FROM " + store.table("notification_delivery"), String.class))
                .isEqualTo("UNKNOWN");
    }

    @Test
    void realSocketReadTimeoutIsUnknownAndNeverRetriedAutomatically() throws Exception {
        connectOwner();
        mode.set(2);
        var transport = webContext.getBean(TelegramBotClient.class).transport();
        ((SimpleClientHttpRequestFactory) transport.getRequestFactory()).setReadTimeout(100);
        int before = sent.size();
        committedAlert();
        var worker = webContext.getBean(NotificationDeliveryWorker.class);
        worker.tick();
        worker.tick();
        assertThat(sent).hasSize(before + 1);
        assertThat(jdbc.queryForObject("SELECT state FROM " + store.table("notification_delivery"), String.class))
                .isEqualTo("UNKNOWN");
    }
}
