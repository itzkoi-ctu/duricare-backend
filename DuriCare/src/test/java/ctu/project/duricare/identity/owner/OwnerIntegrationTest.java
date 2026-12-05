package ctu.project.duricare.identity.owner;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;

import jakarta.persistence.EntityManagerFactory;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.context.annotation.Scope;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.repository.FarmRepository;
import ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter;
import ctu.project.duricare.identity.controller.AuthController;
import ctu.project.duricare.identity.dto.LoginRequest;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.exception.AuthFailure;
import ctu.project.duricare.identity.exception.AuthorizationExceptionHandler;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.owner.controller.AdminOwnerController;
import ctu.project.duricare.identity.owner.dto.OwnerDtos;
import ctu.project.duricare.identity.owner.exception.OwnerExceptionHandler;
import ctu.project.duricare.identity.owner.repository.OwnerAccountAuditRepository;
import ctu.project.duricare.identity.owner.repository.OwnerSchemaCheck;
import ctu.project.duricare.identity.owner.service.IOwnerService;
import ctu.project.duricare.identity.owner.service.OwnerService;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.AuthCookies;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.identity.security.SecurityConfig;
import ctu.project.duricare.identity.service.AuthService;
import ctu.project.duricare.testing.HistoricalJpaFixture;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.from;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

@SpringJUnitConfig(OwnerIntegrationTest.Config.class)
@WebAppConfiguration
@TestPropertySource(properties = {"jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "cors.allowed-origins=http://localhost:5199", "auth.csrf-cookie-secure=false",
        "auth.refresh-cookie-secure=false"})
@IsolatedDatabaseTest
@DirtiesContext
class OwnerIntegrationTest {
    static final String SCHEMA = "test_knowledge_" + UUID.randomUUID().toString().replace("-", "");
    static final JsonMapper JSON = JsonMapper.builder().build();
    static final String PASSWORD = "TEST-owner-password-123";
    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = {UserRepository.class, FarmRepository.class,
            OwnerAccountAuditRepository.class})
    @Import({SecurityConfig.class, JwtService.class, AuthService.class, AuthController.class, AuthCookies.class,
            CurrentUserContext.class, FarmZoneScopeLookupAdapter.class, AuthorizationExceptionHandler.class,
            AdminOwnerController.class, OwnerService.class, OwnerExceptionHandler.class, OwnerSchemaCheck.class})
    static class Config {
        @Bean
        DataSource dataSource() throws Exception {
            try (var c = TestDatabaseGuard.connection(); var s = c.createStatement()) {
                s.execute("create schema " + SCHEMA);
            }
            HistoricalJpaFixture.model(SCHEMA, true);
            return new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                    System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        }
        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource ds) {
            var f = new LocalContainerEntityManagerFactoryBean();
            f.setDataSource(ds);
            f.setPackagesToScan("ctu.project.duricare");
            f.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            f.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate", "hibernate.default_schema", SCHEMA,
                    "hibernate.physical_naming_strategy",
                    "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
            return f;
        }
        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory f) {
            return new JpaTransactionManager(f);
        }
        @Bean
        JdbcTemplate jdbcTemplate(DataSource ds) {
            return new JdbcTemplate(ds);
        }
        @Bean
        @Primary
        LocalValidatorFactoryBean validator() {
            return new LocalValidatorFactoryBean();
        }
        @Bean
        static BeanFactoryPostProcessor schemaProperty() {
            return factory -> {
                ((ConfigurableEnvironment) factory.getBean(Environment.class)).getPropertySources()
                        .addFirst(new MapPropertySource("owner-test",
                                Map.of("spring.jpa.properties.hibernate.default_schema", SCHEMA)));
            };
        }
    }
    @Autowired
    WebApplicationContext web;
    @Autowired
    UserRepository users;
    @Autowired
    FarmRepository farms;
    @Autowired
    IOwnerService service;
    @Autowired
    CurrentUserContext current;
    @Autowired
    JwtService jwt;
    @Autowired
    AuthService auth;
    @Autowired
    PasswordEncoder passwords;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PlatformTransactionManager tx;
    MockMvc mvc;
    User admin, owner, expert;
    Farm farm, other;

    @BeforeEach
    void fixtures() {
        mvc = MockMvcBuilders.webAppContextSetup(web).apply(springSecurity()).build();
        farm = farms.saveAndFlush(Farm.builder().name("TEST-OWNER-" + UUID.randomUUID()).build());
        other = farms.saveAndFlush(Farm.builder().name("TEST-OTHER-" + UUID.randomUUID()).build());
        admin = account(Role.ADMIN, null);
        owner = account(Role.OWNER, farm);
        expert = account(Role.EXPERT, null);
    }
    User account(Role role, Farm farm) {
        var u = new User();
        u.setEmail("test-" + UUID.randomUUID() + "@example.invalid");
        u.setRole(role);
        u.setFarm(farm);
        u.setPasswordHash(passwords.encode(PASSWORD));
        return users.saveAndFlush(u);
    }
    CurrentUserContext.Scope as(User u) {
        return current.withIdentity(new CurrentUserContext.Identity(u.getEmail(), u.getRole(), u.getFarmId(), false));
    }
    String bearer(User u) {
        return jwt.generateAccessToken(u);
    }
    MvcResult request(String method, String path, Object body, String token) throws Exception {
        var b = MockMvcRequestBuilders.request(HttpMethod.valueOf(method), path);
        if (token != null) {
            b.header("Authorization", "Bearer " + token);
        }
        if (body != null) {
            b.contentType("application/json").content(JSON.writeValueAsString(body));
        }
        return mvc.perform(b).andReturn();
    }
    int status(MvcResult r) {
        return r.getResponse().getStatus();
    }
    OwnerDtos.OwnerResponse change(User u, long version, boolean enabled) {
        try (var ignored = as(admin)) {
            return service.status(u.getId(), new OwnerDtos.StatusRequest(version, enabled, " TEST status reason "));
        }
    }
    long events(Long id) {
        return jdbc.queryForObject("select count(*) from " + SCHEMA + ".owner_account_audit where owner_user_id=?",
                Long.class, id);
    }
    @AfterAll
    static void cleanup() throws Exception {
        try (var c = TestDatabaseGuard.connection(); var s = c.createStatement()) {
            s.execute("drop schema " + SCHEMA + " cascade");
        }
    }

    @Test
    void createNormalizesAndHashesAndWritesSingleAudit() throws Exception {
        String email = " Test-" + UUID.randomUUID() + "@EXAMPLE.INVALID ";
        var r = request("POST", "/api/admin/owners",
                Map.of("email", email, "initialPassword", PASSWORD, "farmId", farm.getId()), bearer(admin));
        assertThat(status(r)).isEqualTo(201);
        var node = JSON.readTree(r.getResponse().getContentAsString());
        User saved = users.findByEmail(email.strip().toLowerCase(Locale.ROOT)).orElseThrow();
        assertThat(saved.getRole()).isEqualTo(Role.OWNER);
        assertThat(saved.getFarmId()).isEqualTo(farm.getId());
        assertThat(passwords.matches(PASSWORD, saved.getPasswordHash())).isTrue();
        assertThat(events(saved.getId())).isOne();
        assertThat(node.get("version").asLong()).isZero();
        assertThat(r.getResponse().getContentAsString()).doesNotContain(PASSWORD, "passwordHash", "initialPassword");
    }
    @Test
    void duplicateEmailIncludingOtherRolesIsConflict() throws Exception {
        var r = request("POST", "/api/admin/owners", Map.of("email", admin.getEmail().toUpperCase(Locale.ROOT),
                "initialPassword", PASSWORD, "farmId", farm.getId()), bearer(admin));
        assertThat(status(r)).isEqualTo(409);
    }
    @ParameterizedTest
    @ValueSource(strings = {"short", "xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx",
            "ä½ ä½ ä½ ä½ ä½ ä½ ä½ ä½ ä½ ä½ ä½ ä½ ä½ ä½ ä½ ä½ ä½ ä½ ä½ ä½ ä½ ä½ ä½ ä½ ä½ "})
    void passwordPolicyRejectsLengthOrBcryptBytesWithoutLeaking(String password) throws Exception {
        var r = request("POST", "/api/admin/owners",
                Map.of("email", "new@example.invalid", "initialPassword", password, "farmId", farm.getId()),
                bearer(admin));
        assertThat(status(r)).isEqualTo(400);
        assertThat(r.getResponse().getContentAsString()).doesNotContain(password);
    }
    @Test
    void roleAndEnabledMassAssignmentCannotEscalate() throws Exception {
        var r = request(
                "POST", "/api/admin/owners", Map.of("email", "test-" + UUID.randomUUID() + "@example.invalid",
                        "initialPassword", PASSWORD, "farmId", farm.getId(), "role", "ADMIN", "enabled", false),
                bearer(admin));
        assertThat(status(r)).isIn(400, 201);
        if (status(r) == 201) {
            var n = JSON.readTree(r.getResponse().getContentAsString());
            assertThat(n.get("role").asText()).isEqualTo("OWNER");
            assertThat(n.get("enabled").asBoolean()).isTrue();
        }
    }
    @ParameterizedTest
    @ValueSource(strings = {"GET /api/admin/owners", "POST /api/admin/owners", "GET /api/admin/owners/1",
            "POST /api/admin/owners/1/status", "GET /api/admin/owners/1/events"})
    void everyEndpointRejectsAnonymousAndNonAdmin(String spec) throws Exception {
        var parts = spec.split(" ");
        for (String token : new String[]{null, bearer(owner), bearer(expert)}) {
            var r = request(parts[0], parts[1], parts[0].equals("POST") ? Map.of() : null, token);
            assertThat(status(r)).isEqualTo(token == null ? 401 : 403);
        }
    }
    @Test
    void serviceAuthorizationAlsoRejectsOwnersAndExperts() {
        for (var u : List.of(owner, expert)) {
            try (var ignored = as(u)) {
                assertThatThrownBy(() -> service.list(0, 20, null, null)).isInstanceOf(ForbiddenException.class);
                assertThatThrownBy(() -> service.get(owner.getId())).isInstanceOf(ForbiddenException.class);
                assertThatThrownBy(() -> service.events(owner.getId(), 0, 20)).isInstanceOf(ForbiddenException.class);
                assertThatThrownBy(
                        () -> service.status(owner.getId(), new OwnerDtos.StatusRequest(0L, false, "reason")))
                        .isInstanceOf(ForbiddenException.class);
                assertThatThrownBy(() -> service
                        .create(new OwnerDtos.CreateRequest("new@example.invalid", PASSWORD, farm.getId())))
                        .isInstanceOf(ForbiddenException.class);
            }
        }
    }
    @Test
    void listFiltersAndPaginatesOnlyOwners() {
        User another = account(Role.OWNER, other);
        change(another, 0, false);
        try (var ignored = as(admin)) {
            var p = service.list(0, 1, farm.getId(), true);
            assertThat(p.totalElements()).isOne();
            assertThat(p.content()).extracting(OwnerDtos.OwnerResponse::id).containsExactly(owner.getId());
            assertThat(service.list(1, 1, farm.getId(), true).content()).isEmpty();
            assertThat(service.list(0, 20, other.getId(), false).content()).extracting(OwnerDtos.OwnerResponse::id)
                    .containsExactly(another.getId());
        }
    }
    @ParameterizedTest
    @ValueSource(strings = {"?page=-1", "?size=0", "?size=101", "?farmId=0", "?farmId=bad", "?enabled=maybe"})
    void listRejectsInvalidQuery(String query) throws Exception {
        assertThat(status(request("GET", "/api/admin/owners" + query, null, bearer(admin)))).isEqualTo(400);
    }
    @Test
    void wrongRoleTargetsAreNotOwnerAccounts() throws Exception {
        for (User u : List.of(admin, expert)) {
            for (String suffix : new String[]{"", "/events", "/status"}) {
                var r = request(suffix.equals("/status") ? "POST" : "GET", "/api/admin/owners/" + u.getId() + suffix,
                        suffix.equals("/status") ? Map.of("version", 0, "enabled", false, "reason", "reason") : null,
                        bearer(admin));
                assertThat(status(r)).isEqualTo(404);
            }
        }
    }
    @Test
    void statusRequiresVersionBooleanAndNonblankReason() throws Exception {
        for (var body : List.of(Map.of("version", 0, "reason", "valid"), Map.of("enabled", false, "reason", "valid"),
                Map.of("version", -1, "enabled", false, "reason", "valid"),
                Map.of("version", 0, "enabled", false, "reason", "   "),
                Map.of("version", 0, "enabled", false, "reason", "x".repeat(4001)))) {
            assertThat(status(request("POST", "/api/admin/owners/" + owner.getId() + "/status", body, bearer(admin))))
                    .isEqualTo(400);
        }
    }
    @Test
    void noOpAndStaleVersionHaveNoExtraAudit() {
        try (var ignored = as(admin)) {
            assertThat(service.status(owner.getId(), new OwnerDtos.StatusRequest(0L, true, "reason")).version())
                    .isZero();
        }
        assertThat(events(owner.getId())).isZero();
        change(owner, 0, false);
        try (var ignored = as(admin)) {
            assertThatThrownBy(() -> service.status(owner.getId(), new OwnerDtos.StatusRequest(0L, true, "reason")))
                    .isInstanceOf(ResponseStatusException.class);
        }
        assertThat(events(owner.getId())).isOne();
    }
    @Test
    void disableEnableNeverRevivesOldAccessOrRefresh() throws Exception {
        var login = auth.login(new LoginRequest(owner.getEmail(), PASSWORD));
        String old = login.response().accessToken();
        assertThat(status(request("GET", "/api/auth/me", null, old))).isEqualTo(200);
        assertThat(change(owner, 0, false).version()).isEqualTo(1);
        assertThat(status(request("GET", "/api/auth/me", null, old))).isEqualTo(401);
        assertThatThrownBy(() -> auth.login(new LoginRequest(owner.getEmail(), PASSWORD)))
                .isInstanceOf(AuthFailure.class);
        assertThatThrownBy(() -> auth.refresh(login.rawRefreshToken())).isInstanceOf(AuthFailure.class);
        assertThat(change(owner, 1, true).version()).isEqualTo(2);
        assertThat(status(request("GET", "/api/auth/me", null, old))).isEqualTo(401);
        assertThatThrownBy(() -> auth.refresh(login.rawRefreshToken())).isInstanceOf(AuthFailure.class);
        var fresh = auth.login(new LoginRequest(owner.getEmail(), PASSWORD));
        assertThat(status(request("GET", "/api/auth/me", null, fresh.response().accessToken()))).isEqualTo(200);
        assertThat(events(owner.getId())).isEqualTo(2);
    }
    String customJwt(Object epoch, boolean include) {
        var b = Jwts.builder().issuer("duricare").subject(owner.getEmail()).claim("role", "OWNER")
                .claim("farmId", farm.getId()).expiration(Date.from(Instant.now().plusSeconds(600)));
        if (include) {
            b.claim("ownerAuthVersion", epoch);
        }
        return b.signWith(Keys.hmacShaKeyFor(new byte[32]), Jwts.SIG.HS256).compact();
    }
    @Test
    void legacyJwtIsAcceptedOnlyAtVersionZero() throws Exception {
        String token = customJwt(null, false);
        assertThat(status(request("GET", "/api/auth/me", null, token))).isEqualTo(200);
        change(owner, 0, false);
        change(owner, 1, true);
        assertThat(status(request("GET", "/api/auth/me", null, token))).isEqualTo(401);
    }
    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "0.5", "9223372036854775808"})
    void malformedEpochIsRejected(String raw) throws Exception {
        Object value = raw.equals("0") ? "0" : JSON.readValue(raw, Object.class);
        assertThat(status(request("GET", "/api/auth/me", null, customJwt(value, true)))).isEqualTo(401);
    }
    @Test
    void auditFailureRollsBackAccountEpochAndTokenRevocation() {
        var login = auth.login(new LoginRequest(owner.getEmail(), PASSWORD));
        jdbc.execute("alter table " + SCHEMA
                + ".owner_account_audit add constraint test_fail_audit check(action<>'DISABLE')");
        try {
            assertThatThrownBy(() -> change(owner, 0, false)).isInstanceOf(RuntimeException.class);
        } finally {
            jdbc.execute("alter table " + SCHEMA + ".owner_account_audit drop constraint test_fail_audit");
        }
        var fresh = users.findByEmail(owner.getEmail()).orElseThrow();
        assertThat(fresh.isEnabled()).isTrue();
        assertThat(fresh.getOwnerAuthVersion()).isZero();
        assertThat(auth.refresh(login.rawRefreshToken())).isNotNull();
        assertThat(events(owner.getId())).isZero();
    }
    @Test
    void concurrentStatusHasOneWinnerAndOneConflict() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var gate = new CountDownLatch(1);
        try {
            List<Future<Boolean>> futures = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                futures.add(pool.submit(() -> {
                    gate.await();
                    try {
                        change(owner, 0, false);
                        return true;
                    } catch (ResponseStatusException e) {
                        assertThat(e.getStatusCode().value()).isEqualTo(409);
                        return false;
                    }
                }));
            }
            gate.countDown();
            assertThat(List.of(futures.get(0).get(15, TimeUnit.SECONDS), futures.get(1).get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
            assertThat(events(owner.getId())).isOne();
        } finally {
            pool.shutdownNow();
        }
    }
    @Test
    void concurrentCreateHasOneWinnerOneDatabaseConflict() throws Exception {
        String email = "test-duplicate-" + UUID.randomUUID() + "@example.invalid";
        var pool = Executors.newFixedThreadPool(2);
        var gate = new CountDownLatch(1);
        try {
            List<Future<Boolean>> fs = new ArrayList<>();
            for (int i = 0; i < 2; i++) {
                fs.add(pool.submit(() -> {
                    gate.await();
                    try (var ignored = as(admin)) {
                        try {
                            service.create(new OwnerDtos.CreateRequest(email, PASSWORD, farm.getId()));
                            return true;
                        } catch (DataIntegrityViolationException | ResponseStatusException e) {
                            return false;
                        }
                    }
                }));
            }
            gate.countDown();
            assertThat(List.of(fs.get(0).get(15, TimeUnit.SECONDS), fs.get(1).get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
            assertThat(events(users.findByEmail(email).orElseThrow().getId())).isOne();
        } finally {
            pool.shutdownNow();
        }
    }
    @Test
    void loginHoldingUserLockSerializesWithDisable() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try {
            var login = pool.submit(() -> new TransactionTemplate(tx).execute(s -> {
                users.findByIdForUpdate(owner.getId()).orElseThrow();
                locked.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    throw new RuntimeException(e);
                }
                return auth.login(new LoginRequest(owner.getEmail(), PASSWORD));
            }));
            assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();
            var disabled = pool.submit(() -> change(owner, 0, false));
            Thread.sleep(150);
            assertThat(disabled.isDone()).isFalse();
            release.countDown();
            var result = login.get(15, TimeUnit.SECONDS);
            disabled.get(15, TimeUnit.SECONDS);
            change(owner, 1, true);
            assertThatThrownBy(() -> auth.refresh(result.rawRefreshToken())).isInstanceOf(AuthFailure.class);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }
    @Test
    void auditIsAppendOnlyAndEventsAreScoped() throws Exception {
        change(owner, 0, false);
        try (var ignored = as(admin)) {
            var p = service.events(owner.getId(), 0, 20);
            assertThat(p.content()).hasSize(1);
            assertThat(p.content().get(0).actorUserId()).isEqualTo(admin.getId());
            assertThat(p.content().get(0).reason()).isEqualTo("TEST status reason");
        }
        assertThatThrownBy(() -> jdbc.update(
                "update " + SCHEMA + ".owner_account_audit set reason='changed' where owner_user_id=?", owner.getId()))
                .isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> jdbc.update("delete from " + SCHEMA + ".owner_account_audit where owner_user_id=?",
                owner.getId())).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> jdbc.execute("truncate " + SCHEMA + ".owner_account_audit"))
                .isInstanceOf(RuntimeException.class);
    }
    @Test
    void missingFarmAndInvalidEmailCannotCreateAnOwner() throws Exception {
        var missing = request("POST", "/api/admin/owners",
                Map.of("email", "test-" + UUID.randomUUID() + "@example.invalid", "initialPassword", PASSWORD, "farmId",
                        Long.MAX_VALUE),
                bearer(admin));
        assertThat(status(missing)).isEqualTo(404);
        for (String email : List.of("bad", " ", "x".repeat(255) + "@example.invalid")) {
            assertThat(status(request("POST", "/api/admin/owners",
                    Map.of("email", email, "initialPassword", PASSWORD, "farmId", farm.getId()), bearer(admin))))
                    .isEqualTo(400);
        }
    }
    @Test
    void reasonBoundariesAndHistoryPagingRemainExact() throws Exception {
        String reason = "x".repeat(4000);
        assertThat(status(request("POST", "/api/admin/owners/" + owner.getId() + "/status",
                Map.of("version", 0, "enabled", false, "reason", reason), bearer(admin)))).isEqualTo(200);
        change(owner, 1, true);
        try (var ignored = as(admin)) {
            var p = service.events(owner.getId(), 0, 1);
            assertThat(p.totalElements()).isEqualTo(2);
            assertThat(p.content().get(0).action()).isEqualTo("ENABLE");
            assertThat(service.events(owner.getId(), 1, 1).content().get(0).reason()).isEqualTo(reason);
        }
    }
    @Test
    void exhaustedVersionDoesNotOverflowOrWriteAudit() {
        jdbc.update("update " + SCHEMA + ".app_user set owner_auth_version=? where id=?", Long.MAX_VALUE,
                owner.getId());
        assertThatThrownBy(() -> change(owner, Long.MAX_VALUE, false)).isInstanceOf(ResponseStatusException.class);
        assertThat(events(owner.getId())).isZero();
        assertThat(users.findByEmail(owner.getEmail()).orElseThrow().isEnabled()).isTrue();
    }
    @Test
    void refreshHoldingUserLockCannotEscapeDisable() throws Exception {
        var first = auth.login(new LoginRequest(owner.getEmail(), PASSWORD));
        var pool = Executors.newFixedThreadPool(2);
        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try {
            var refreshing = pool.submit(() -> new TransactionTemplate(tx).execute(s -> {
                users.findByIdForUpdate(owner.getId()).orElseThrow();
                locked.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    throw new RuntimeException(e);
                }
                return auth.refresh(first.rawRefreshToken());
            }));
            assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();
            var disabled = pool.submit(() -> change(owner, 0, false));
            assertThat(waitingOnDatabaseLock()).isTrue();
            release.countDown();
            var rotated = refreshing.get(15, TimeUnit.SECONDS);
            disabled.get(15, TimeUnit.SECONDS);
            change(owner, 1, true);
            assertThatThrownBy(() -> auth.refresh(rotated.rawRefreshToken())).isInstanceOf(AuthFailure.class);
            assertThat(status(request("GET", "/api/auth/me", null, rotated.response().accessToken()))).isEqualTo(401);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }
    @Test
    void disableHoldingUserLockMakesWaitingLoginFail() throws Exception {
        var pool = Executors.newFixedThreadPool(2);
        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try {
            var disabling = pool.submit(() -> new TransactionTemplate(tx).execute(s -> {
                change(owner, 0, false);
                locked.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    throw new RuntimeException(e);
                }
                return true;
            }));
            assertThat(locked.await(5, TimeUnit.SECONDS)).isTrue();
            var logging = pool.submit(() -> auth.login(new LoginRequest(owner.getEmail(), PASSWORD)));
            assertThat(waitingOnDatabaseLock()).isTrue();
            release.countDown();
            disabling.get(15, TimeUnit.SECONDS);
            assertThatThrownBy(() -> logging.get(15, TimeUnit.SECONDS)).hasCauseInstanceOf(AuthFailure.class);
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }
    boolean waitingOnDatabaseLock() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(4);
        while (System.nanoTime() < deadline) {
            if (jdbc.queryForObject(
                    "select count(*) from pg_catalog.pg_stat_activity where datname=current_database() and usename=current_user and wait_event_type='Lock'",
                    Integer.class) > 0) {
                return true;
            }
            Thread.sleep(20);
        }
        return false;
    }
}
