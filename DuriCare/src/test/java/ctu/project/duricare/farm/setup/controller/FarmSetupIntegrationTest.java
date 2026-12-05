package ctu.project.duricare.farm.setup.controller;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.sql.DataSource;

import jakarta.persistence.EntityManagerFactory;
import jakarta.validation.Validator;

import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mockito;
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
import org.springframework.dao.DataAccessException;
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
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.farm.controller.FarmController;
import ctu.project.duricare.farm.dto.FarmRequest;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.repository.FarmRepository;
import ctu.project.duricare.farm.service.FarmService;
import ctu.project.duricare.farm.service.IFarmService;
import ctu.project.duricare.farm.setup.config.FarmSetupStartupSafety;
import ctu.project.duricare.farm.setup.exception.FarmSetupFailure;
import ctu.project.duricare.farm.setup.repository.FarmSetupCatalog;
import ctu.project.duricare.farm.setup.repository.FarmSetupDatabase;
import ctu.project.duricare.farm.setup.service.FarmSetupRules;
import ctu.project.duricare.farm.setup.service.FarmSetupService;
import ctu.project.duricare.farm.setup.service.IFarmSetupService;
import ctu.project.duricare.identity.controller.AuthController;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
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
import ctu.project.duricare.platform.exception.ResourceNotFoundException;
import ctu.project.duricare.testing.HistoricalJpaFixture;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;
import ctu.project.duricare.weather.service.WeatherService;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.in;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

@SpringJUnitConfig(FarmSetupIntegrationTest.Config.class)
@WebAppConfiguration
@TestPropertySource(properties = {"jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
        "cors.allowed-origins=http://localhost:5199", "auth.csrf-cookie-secure=false",
        "auth.refresh-cookie-secure=false"})
@IsolatedDatabaseTest
@DirtiesContext
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class FarmSetupIntegrationTest {
    static final String APP = "test_knowledge_" + UUID.randomUUID().toString().replace("-", "");
    static final String RECEIPTS = "test_fs_" + UUID.randomUUID().toString().replace("-", "");
    static final String RUNTIME = "test_fs_role_" + UUID.randomUUID().toString().replace("-", "");
    static final String PASSWORD = "TEST-farm-setup-password-123";
    static final JsonMapper JSON = JsonMapper.builder().build();
    @Configuration
    @EnableWebSecurity
    @EnableWebMvc
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = {ctu.project.duricare.farm.repository.ZoneRepository.class,
            UserRepository.class, FarmRepository.class, OwnerAccountAuditRepository.class})
    @Import({SecurityConfig.class, JwtService.class, AuthService.class, AuthController.class, AuthCookies.class,
            CurrentUserContext.class, ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter.class,
            AuthorizationExceptionHandler.class, AdminOwnerController.class, OwnerService.class,
            OwnerExceptionHandler.class, OwnerSchemaCheck.class, FarmController.class, FarmService.class,
            FarmSetupService.class, FarmSetupController.class, FarmSetupCatalog.class, FarmSetupInputAdvice.class,
            FarmSetupExceptionHandler.class, FarmSetupFarmExceptionHandler.class, FarmSetupStartupSafety.class})
    static class Config {
        @Bean
        DataSource dataSource() throws Exception {
            adminSql("CREATE SCHEMA " + APP);
            HistoricalJpaFixture.model(APP, true);
            adminSql("CREATE ROLE " + RUNTIME + " NOLOGIN NOCREATEROLE NOBYPASSRLS;GRANT USAGE ON SCHEMA " + APP
                    + " TO " + RUNTIME + ";GRANT SELECT,INSERT,UPDATE,DELETE ON ALL TABLES IN SCHEMA " + APP + " TO "
                    + RUNTIME + ";GRANT USAGE ON ALL SEQUENCES IN SCHEMA " + APP + " TO " + RUNTIME +
                    // Legacy OWNER catalog intentionally requires zero audit policies. Model its
                    // existing owner-writer contract only in this synthetic application schema.
                    // The same role does NOT own the new receipt schema/table or bypass its RLS.
                    ";ALTER TABLE " + APP + ".app_user OWNER TO " + RUNTIME + ";ALTER TABLE " + APP
                    + ".owner_account_audit OWNER TO " + RUNTIME + ";ALTER FUNCTION " + APP
                    + ".owner_audit_immutable() OWNER TO " + RUNTIME + ";" + expansion(RECEIPTS));
            var pool = new HikariDataSource();
            pool.setJdbcUrl(System.getenv("IOTLAB_TEST_DB_URL"));
            pool.setUsername(System.getenv("IOTLAB_TEST_DB_USERNAME"));
            pool.setPassword(System.getenv("IOTLAB_TEST_DB_PASSWORD"));
            pool.setMaximumPoolSize(4);
            pool.setMinimumIdle(1);
            pool.setConnectionTimeout(1500);
            pool.setPoolName("TEST-FarmSetup");
            pool.setConnectionInitSql("SET ROLE " + RUNTIME);
            return pool;
        }
        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource ds) {
            var f = new LocalContainerEntityManagerFactoryBean();
            f.setDataSource(ds);
            f.setPackagesToScan("ctu.project.duricare");
            f.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            f.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate", "hibernate.default_schema", APP,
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
        FarmSetupDatabase setupDatabase(DataSource ds, PlatformTransactionManager tx) {
            return new FarmSetupDatabase(ds, tx, APP, RECEIPTS);
        }
        @Bean
        static BeanFactoryPostProcessor schemaProperty() {
            return factory -> {
                ((ConfigurableEnvironment) factory.getBean(Environment.class)).getPropertySources()
                        .addFirst(new MapPropertySource("farm-setup-test",
                                Map.of("spring.jpa.properties.hibernate.default_schema", APP)));
            };
        }
    }
    @Autowired
    WebApplicationContext web;
    @Autowired
    IFarmSetupService setup;
    @Autowired
    FarmSetupDatabase db;
    @Autowired
    FarmSetupCatalog catalog;
    @Autowired
    IFarmService farmService;
    @Autowired
    IOwnerService owners;
    @Autowired
    IOwnerService ownerService;
    @Autowired
    CurrentUserContext current;
    @Autowired
    UserRepository users;
    @Autowired
    FarmRepository farms;
    @Autowired
    JwtService jwt;
    @Autowired
    PasswordEncoder passwords;
    @Autowired
    Validator validator;
    @Autowired
    JdbcTemplate jdbc;
    @Autowired
    PlatformTransactionManager tx;
    MockMvc mvc;
    User admin, owner, expert;
    Farm farm, other;
    static void adminSql(String sql) throws Exception {
        try (var c = TestDatabaseGuard.connection(); var s = c.createStatement()) {
            s.execute(sql);
        }
    }
    static String expansion(String schema) throws Exception {
        try (var in = FarmSetupIntegrationTest.class.getResourceAsStream("/db/farm-setup-expand.sql")) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("__SETUP_SCHEMA__", schema)
                    .replace("__RUNTIME_ROLE__", RUNTIME);
        }
    }
    @BeforeEach
    void fixtures() {
        mvc = MockMvcBuilders.webAppContextSetup(web).apply(springSecurity()).build();
        farm = farms.saveAndFlush(Farm.builder().name("TEST-FS-" + UUID.randomUUID()).build());
        other = farms.saveAndFlush(Farm.builder().name("TEST-OTHER-" + UUID.randomUUID()).build());
        admin = account(Role.ADMIN, null);
        owner = account(Role.OWNER, farm);
        expert = account(Role.EXPERT, null);
        db.transaction(true, () -> {
            catalog.requireReady();
            return null;
        });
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
    FarmRequest draft() {
        return new FarmRequest("TEST-new-farm", null, null, null, null);
    }
    OwnerDtos.CreateRequest ownerDraft(long farm) {
        return new OwnerDtos.CreateRequest("test-" + UUID.randomUUID() + "@example.invalid", PASSWORD, farm);
    }
    long count(String table) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM " + (table.equals("admin_setup_operation") ? RECEIPTS : APP) + "." + table,
                Long.class);
    }
    List<Long> effects() {
        return List.of(count("farm"), count("app_user"), count("owner_account_audit"), count("admin_setup_operation"));
    }
    JsonNode json(MvcResult r) {
        return JSON.readTree(r.getResponse().getContentAsByteArray());
    }
    MvcResult request(String method, String path, byte[] body, User user, String key) throws Exception {
        var b = MockMvcRequestBuilders.request(HttpMethod.valueOf(method), path);
        if (user != null) {
            b.header("Authorization", "Bearer " + jwt.generateAccessToken(user));
        }
        if (key != null) {
            b.header("Idempotency-Key", key);
        }
        if (body != null) {
            b.contentType("application/json").content(body);
        }
        return mvc.perform(b).andReturn();
    }
    MvcResult post(String path, Object body, User user, String key) throws Exception {
        return request("POST", path, JSON.writeValueAsBytes(body), user, key);
    }
    static void code(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOfSatisfying(FarmSetupFailure.class,
                e -> assertThat(e.code()).isEqualTo(code));
    }
    static Stream<Arguments> boundaryRequests() throws Exception {
        var list = new ArrayList<Arguments>();
        var root = JSON.readTree(Files.readAllBytes(Path.of("src/test/resources/farm-setup-examples.json")));
        for (var row : root.path("textBoundaryFixtures")) {
            for (String path : List.of("KEYED_POST_FARM", "KEYLESS_POST_FARM", "FULL_PUT_FARM")) {
                list.add(Arguments.of(row.path("case").asString() + ":" + path, row, path));
            }
        }
        return list.stream();
    }
    @ParameterizedTest(name = "{0}")
    @MethodSource("boundaryRequests")
    void approvedF1WireBoundaryHasActualZeroEffects(String name, JsonNode fixture, String path) throws Exception {
        byte[] wire = fixture.has("wireBodyHex")
                ? HexFormat.of().parseHex(fixture.path("wireBodyHex").asString())
                : fixture.path("wireBody").asString().getBytes(StandardCharsets.UTF_8);
        var before = effects();
        var original = farmService.getById(farm.getId());
        var r = request(path.equals("FULL_PUT_FARM") ? "PUT" : "POST",
                path.equals("FULL_PUT_FARM") ? "/api/farms/" + farm.getId() : "/api/farms", wire, admin,
                path.equals("KEYED_POST_FARM") ? UUID.randomUUID().toString() : null);
        if (fixture.path("expectedHttp").asInt() == 400) {
            assertThat(r.getResponse().getStatus()).isEqualTo(400);
            assertThat(json(r).path("code").asString()).isEqualTo("FS_VALIDATION");
            assertThat(json(r).path("fieldErrors").get(0).path("field").asString())
                    .isEqualTo(fixture.path("expectedFieldErrors").get(0).path("field").asString());
            assertThat(json(r).path("fieldErrors").get(0).path("code").asString())
                    .isEqualTo(fixture.path("expectedFieldErrors").get(0).path("code").asString());
            assertThat(effects()).isEqualTo(before);
            assertThat(farmService.getById(farm.getId())).isEqualTo(original);
        } else {
            assertThat(r.getResponse().getStatus()).isEqualTo(path.equals("FULL_PUT_FARM") ? 200 : 201);
        }
    }
    @Test
    void adminCreatesReadsAndUpdatesEmptyFarmWithoutDevices() throws Exception {
        var before = List.of(count("zone"), count("sensor"), count("sensor_reading"));
        var r = post("/api/farms", Map.of("name", "  TEST blank profile  "), admin, null);
        assertThat(r.getResponse().getStatus()).isEqualTo(201);
        long id = json(r).path("id").asLong();
        assertThat(json(r).path("zoneIds").size()).isZero();
        assertThat(json(r).path("latitude").isNull()).isTrue();
        assertThat(request("GET", "/api/farms/" + id, null, admin, null).getResponse().getStatus()).isEqualTo(200);
        assertThat(
                request("PUT", "/api/farms/" + id, JSON.writeValueAsBytes(Map.of("name", "TEST edited")), admin, null)
                        .getResponse().getStatus())
                .isEqualTo(200);
        assertThat(List.of(count("zone"), count("sensor"), count("sensor_reading"))).isEqualTo(before);
    }
    @Test
    void createReplayLookupAndDifferentPayloadConflict() throws Exception {
        String key = UUID.randomUUID().toString();
        var before = effects();
        var body = Map.of("name", " TEST retained ");
        var a = post("/api/farms", body, admin, key);
        var b = post("/api/farms", Map.of("name", "TEST retained", "location", ""), admin, key);
        assertThat(a.getResponse().getStatus()).isEqualTo(201);
        assertThat(b.getResponse().getStatus()).isEqualTo(200);
        assertThat(a.getResponse().getHeader("Idempotency-Replayed")).isEqualTo("false");
        assertThat(b.getResponse().getHeader("Idempotency-Replayed")).isEqualTo("true");
        assertThat(json(a)).isEqualTo(json(b));
        assertThat(count("farm")).isEqualTo(before.get(0) + 1);
        assertThat(count("admin_setup_operation")).isEqualTo(before.get(3) + 1);
        var get = request("GET", "/api/admin/setup-operations/" + key, null, admin, null);
        assertThat(get.getResponse().getStatus()).isEqualTo(200);
        assertThat(json(get).path("resource")).isEqualTo(json(a));
        assertThat(get.getResponse().getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(post("/api/farms", Map.of("name", "Other request"), admin, key).getResponse().getStatus())
                .isEqualTo(409);
    }
    @Test
    void farmThenTwoOwnersAndPartialFailureRetainsFarm() throws Exception {
        var r = post("/api/farms", Map.of("name", "TEST retained for owners"), admin, UUID.randomUUID().toString());
        long id = json(r).path("id").asLong();
        var bad = post("/api/admin/owners",
                Map.of("email", admin.getEmail(), "initialPassword", PASSWORD, "farmId", id), admin,
                UUID.randomUUID().toString());
        assertThat(bad.getResponse().getStatus()).isEqualTo(409);
        assertThat(farmService.getById(id).zoneIds()).isEmpty();
        try (var ignored = as(admin)) {
            var a = setup.createOwner(UUID.randomUUID(), ownerDraft(id));
            var b = setup.createOwner(UUID.randomUUID(), ownerDraft(id));
            assertThat(a.receipt().farmId()).isEqualTo(id);
            assertThat(b.receipt().farmId()).isEqualTo(id);
            assertThat(a.receipt().resourceId()).isNotEqualTo(b.receipt().resourceId());
        }
    }
    @Test
    void ownerReplayChecksPasswordAndDoesNotReenableOrDuplicateAudit() {
        UUID key = UUID.randomUUID();
        var req = ownerDraft(farm.getId());
        try (var ignored = as(admin)) {
            var first = setup.createOwner(key, req);
            long id = first.receipt().resourceId();
            var before = effects();
            assertThat(setup.createOwner(key, req).replayed()).isTrue();
            assertThat(effects()).isEqualTo(before);
            code("FS_REPLAY_CREDENTIALS_MISMATCH", () -> setup.createOwner(key,
                    new OwnerDtos.CreateRequest(req.email(), PASSWORD + "-different", req.farmId())));
            owners.status(id, new OwnerDtos.StatusRequest(0L, false, "TEST disable"));
            assertThat(setup.createOwner(key, req).receipt()).isEqualTo(first.receipt());
            assertThat(owners.get(id).enabled()).isFalse();
            assertThat(setup.operation(key)).isEqualTo(first.receipt());
            String receipt = JSON.writeValueAsString(first.receipt());
            assertThat(receipt).doesNotContain(PASSWORD, "passwordHash", "initialPassword", "request_sha256");
        }
    }
    @Test
    void missingFarmAndCrossKindReuseAreNotNewCreations() {
        try (var ignored = as(admin)) {
            var before = effects();
            assertThatThrownBy(() -> setup.createOwner(UUID.randomUUID(), ownerDraft(Long.MAX_VALUE)))
                    .isInstanceOf(ResourceNotFoundException.class);
            assertThat(effects()).isEqualTo(before);
            UUID key = UUID.randomUUID();
            setup.createFarm(key, draft());
            var after = effects();
            code("FS_OPERATION_REUSED", () -> setup.createOwner(key, ownerDraft(farm.getId())));
            assertThat(effects()).isEqualTo(after);
        }
    }
    @Test
    void receiptIsActorPrivateButIndependentAdminsCanUseSameKey() throws Exception {
        var second = account(Role.ADMIN, null);
        String key = UUID.randomUUID().toString();
        post("/api/farms", Map.of("name", "TEST A"), admin, key);
        assertThat(request("GET", "/api/admin/setup-operations/" + key, null, second, null).getResponse().getStatus())
                .isEqualTo(404);
        assertThat(post("/api/farms", Map.of("name", "TEST B"), second, key).getResponse().getStatus()).isEqualTo(201);
    }
    @Test
    void anonymousOwnerExpertAndDisabledAdminCannotWriteOrReadReceipts() throws Exception {
        var before = effects();
        String key = UUID.randomUUID().toString();
        for (User user : Arrays.asList(null, owner, expert)) {
            int expected = user == null ? 401 : 403;
            assertThat(post("/api/farms", Map.of("name", "TEST forbidden"), user, key).getResponse().getStatus())
                    .isEqualTo(expected);
            assertThat(request("GET", "/api/admin/setup-operations/" + key, null, user, null).getResponse().getStatus())
                    .isEqualTo(expected);
            assertThat(request("PUT", "/api/farms/" + farm.getId(), "{}".getBytes(StandardCharsets.UTF_8), user, null)
                    .getResponse().getStatus()).isEqualTo(expected);
        }
        String oldToken = jwt.generateAccessToken(admin);
        admin.setEnabled(false);
        users.saveAndFlush(admin);
        assertThat(mvc.perform(MockMvcRequestBuilders.post("/api/farms").header("Authorization", "Bearer " + oldToken)
                .header("Idempotency-Key", key).contentType("application/json")
                .content("{\"name\":\"TEST forbidden\"}")).andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(effects()).isEqualTo(before);
    }
    @Test
    void unauthorizedMalformedBodyIsDeniedBeforeValidation() throws Exception {
        for (User user : Arrays.asList(null, owner, expert)) {
            assertThat(request("POST", "/api/farms", new byte[]{0}, user, "not-a-uuid").getResponse().getStatus())
                    .isEqualTo(user == null ? 401 : 403);
        }
    }
    @Test
    void ownerCannotUseAdminFarmReadsOrOverrideItsScope() throws Exception {
        assertThat(request("GET", "/api/farms/" + farm.getId(), null, owner, null).getResponse().getStatus())
                .isEqualTo(403);
        try (var ignored = as(owner)) {
            current.assertFarmAccess(farm.getId());
            assertThatThrownBy(() -> current.assertFarmAccess(other.getId())).isInstanceOf(ForbiddenException.class);
        }
    }
    @Test
    void currentDomainAdminIsRecheckedRatherThanTrustingStaleClaims() {
        try (var ignored = current
                .withIdentity(new CurrentUserContext.Identity(owner.getEmail(), Role.ADMIN, null, false))) {
            assertThatThrownBy(() -> setup.createFarm(UUID.randomUUID(), draft()))
                    .isInstanceOf(ForbiddenException.class);
        }
    }
    @Test
    void schemaAbsentFailsClosedAndKeylessStillWorks() {
        var missing = new FarmSetupDatabase(web.getBean(DataSource.class), tx, APP,
                "test_fs_missing_" + UUID.randomUUID().toString().replace("-", ""));
        var service = new FarmSetupService(missing, new FarmSetupCatalog(missing), current, farmService, ownerService,
                passwords, validator);
        try (var ignored = as(admin)) {
            var before = effects();
            code("FS_SCHEMA_NOT_READY", () -> service.createFarm(UUID.randomUUID(), draft()));
            assertThat(effects()).isEqualTo(before);
            assertThat(farmService.create(draft()).zoneIds()).isEmpty();
        }
    }
    @Test
    void deferredAuditCommitFailureRollsBackOwnerAuditAndReceipt() throws Exception {
        String function = APP + ".test_fs_deferred_fail";
        adminSql("CREATE FUNCTION " + function
                + "() RETURNS trigger LANGUAGE plpgsql AS 'BEGIN RAISE EXCEPTION ''TEST deferred failure''; END';CREATE CONSTRAINT TRIGGER test_fs_fail AFTER INSERT ON "
                + APP + ".owner_account_audit DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION " + function
                + "()");
        try (var ignored = as(admin)) {
            var before = effects();
            code("FS_STORE_UNAVAILABLE", () -> setup.createOwner(UUID.randomUUID(), ownerDraft(farm.getId())));
            assertThat(effects()).isEqualTo(before);
        } finally {
            adminSql("DROP TRIGGER test_fs_fail ON " + APP + ".owner_account_audit;DROP FUNCTION " + function + "()");
        }
    }
    @Test
    void callerRollbackAfterAllInsertsProvesSharedJpaJdbcTransaction() {
        try (var ignored = as(admin)) {
            var before = effects();
            var outer = new TransactionTemplate(tx);
            assertThatThrownBy(() -> outer.execute(status -> {
                setup.createOwner(UUID.randomUUID(), ownerDraft(farm.getId()));
                throw new IllegalStateException("TEST rollback after receipt insert");
            })).hasMessage("TEST rollback after receipt insert");
            assertThat(effects()).isEqualTo(before);
        }
    }
    @Test
    void concurrentSameKeyFromIndependentServiceInstancesCreatesOnce() throws Exception {
        UUID key = UUID.randomUUID();
        var before = effects();
        var peer = new FarmSetupService(db, catalog, current, farmService, ownerService, passwords, validator);
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var a = pool.submit(() -> {
                try (var ignored = as(admin)) {
                    start.await();
                    return setup.createFarm(key, draft());
                }
            });
            var b = pool.submit(() -> {
                try (var ignored = as(admin)) {
                    start.await();
                    return peer.createFarm(key, draft());
                }
            });
            start.countDown();
            var one = a.get(15, TimeUnit.SECONDS);
            var two = b.get(15, TimeUnit.SECONDS);
            assertThat(one.receipt()).isEqualTo(two.receipt());
            assertThat(List.of(one.replayed(), two.replayed())).containsExactlyInAnyOrder(false, true);
            assertThat(count("farm")).isEqualTo(before.get(0) + 1);
            assertThat(count("admin_setup_operation")).isEqualTo(before.get(3) + 1);
        } finally {
            pool.shutdownNow();
        }
    }
    @Test
    void lateCommit404IsNotRollbackProofAndRetryUsesFreshSnapshot() throws Exception {
        UUID key = UUID.randomUUID();
        var before = effects();
        var written = new CountDownLatch(1);
        var commit = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> {
                try (var ignored = as(admin)) {
                    var outer = new TransactionTemplate(tx);
                    outer.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
                    return outer.execute(status -> {
                        var r = setup.createFarm(key, draft());
                        written.countDown();
                        try {
                            if (!commit.await(5, TimeUnit.SECONDS)) {
                                throw new IllegalStateException("TEST commit gate timeout");
                            }
                        } catch (InterruptedException e) {
                            throw new IllegalStateException(e);
                        }
                        return r;
                    });
                }
            });
            assertThat(written.await(10, TimeUnit.SECONDS)).isTrue();
            try (var ignored = as(admin)) {
                code("FS_OPERATION_NOT_FOUND", () -> setup.operation(key));
            }
            var second = pool.submit(() -> {
                try (var ignored = as(admin)) {
                    return setup.createFarm(key, draft());
                }
            });
            Thread.sleep(100);
            commit.countDown();
            var one = first.get(15, TimeUnit.SECONDS);
            var two = second.get(15, TimeUnit.SECONDS);
            assertThat(two.replayed()).isTrue();
            assertThat(two.receipt()).isEqualTo(one.receipt());
            assertThat(count("farm")).isEqualTo(before.get(0) + 1);
        } finally {
            commit.countDown();
            pool.shutdownNow();
        }
    }
    @Test
    void operationLockTimeoutIsBoundedAndNeverCreates() throws Exception {
        UUID key = UUID.randomUUID();
        var before = effects();
        try (var c = TestDatabaseGuard.connection(); var s = c.createStatement(); var ignored = as(admin)) {
            c.setAutoCommit(false);
            s.execute("SELECT pg_advisory_xact_lock(" + FarmSetupRules.lock(admin.getId(), key) + ")");
            code("FS_OPERATION_BUSY", () -> setup.createFarm(key, draft()));
            assertThat(effects()).isEqualTo(before);
            c.rollback();
        }
    }
    @Test
    void exhaustedPoolReturnsSafeUnavailableWithoutAnyWrites() throws Exception {
        var before = effects();
        var held = new ArrayList<Connection>();
        var source = web.getBean(DataSource.class);
        try (var ignored = as(admin)) {
            for (int i = 0; i < 4; i++) {
                held.add(source.getConnection());
            }
            long started = System.nanoTime();
            code("FS_STORE_UNAVAILABLE", () -> setup.createFarm(UUID.randomUUID(), draft()));
            assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(5));
        } finally {
            for (var c : held) {
                c.close();
            }
        }
        assertThat(effects()).isEqualTo(before);
    }
    @Test
    void concurrentDifferentBodiesHaveOneWinnerAndNoLosingResource() throws Exception {
        UUID key = UUID.randomUUID();
        var before = effects();
        var pool = Executors.newFixedThreadPool(2);
        var start = new CountDownLatch(1);
        try {
            var a = pool.submit(() -> {
                try (var ignored = as(admin)) {
                    start.await();
                    try {
                        setup.createFarm(key, new FarmRequest("TEST A", null, null, null, null));
                        return "APPLIED";
                    } catch (FarmSetupFailure e) {
                        return e.code();
                    }
                }
            });
            var b = pool.submit(() -> {
                try (var ignored = as(admin)) {
                    start.await();
                    try {
                        setup.createFarm(key, new FarmRequest("TEST B", null, null, null, null));
                        return "APPLIED";
                    } catch (FarmSetupFailure e) {
                        return e.code();
                    }
                }
            });
            start.countDown();
            assertThat(List.of(a.get(15, TimeUnit.SECONDS), b.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("APPLIED", "FS_OPERATION_REUSED");
            assertThat(count("farm")).isEqualTo(before.get(0) + 1);
            assertThat(count("admin_setup_operation")).isEqualTo(before.get(3) + 1);
        } finally {
            pool.shutdownNow();
        }
    }
    @Test
    void actorShareLockSerializesDisableAndRejectsFutureCreates() throws Exception {
        var written = new CountDownLatch(1);
        var commit = new CountDownLatch(1);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> {
                try (var ignored = as(admin)) {
                    var outer = new TransactionTemplate(tx);
                    outer.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
                    return outer.execute(status -> {
                        var result = setup.createFarm(UUID.randomUUID(), draft());
                        written.countDown();
                        try {
                            if (!commit.await(5, TimeUnit.SECONDS)) {
                                throw new IllegalStateException("TEST gate timeout");
                            }
                        } catch (InterruptedException e) {
                            throw new IllegalStateException(e);
                        }
                        return result;
                    });
                }
            });
            assertThat(written.await(10, TimeUnit.SECONDS)).isTrue();
            var disable = pool.submit(() -> {
                adminSql("UPDATE " + APP + ".app_user SET enabled=false WHERE id=" + admin.getId());
                return true;
            });
            Thread.sleep(100);
            assertThat(disable.isDone()).isFalse();
            commit.countDown();
            first.get(15, TimeUnit.SECONDS);
            assertThat(disable.get(15, TimeUnit.SECONDS)).isTrue();
            try (var ignored = as(admin)) {
                assertThatThrownBy(() -> setup.createFarm(UUID.randomUUID(), draft()))
                        .isInstanceOf(ForbiddenException.class);
            }
        } finally {
            commit.countDown();
            pool.shutdownNow();
        }
    }
    @Test
    void privateRoleCannotMutateReceiptsOrCreateSchemaAndNoSessionLocksLeak() throws Exception {
        try (var ignored = as(admin)) {
            setup.createFarm(UUID.randomUUID(), draft());
        }
        for (String sql : List.of("UPDATE " + db.receipts() + " SET request_sha256=repeat('a',64)",
                "DELETE FROM " + db.receipts(), "TRUNCATE " + db.receipts(),
                "CREATE TABLE " + RECEIPTS + ".test_forbidden(id int)")) {
            assertThatThrownBy(() -> jdbc.execute(sql)).isInstanceOf(DataAccessException.class);
        }
        assertThat(jdbc.queryForObject("SELECT current_user", String.class)).isEqualTo(RUNTIME);
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM pg_locks WHERE locktype='advisory' AND pid=pg_backend_pid()", Long.class))
                .isZero();
    }
    @Test
    void catalogPrivilegeTriggerFunctionAndConstraintDriftIsRejected() throws Exception {
        String[][] probes = {
                {"GRANT UPDATE ON " + db.receipts() + " TO " + RUNTIME,
                        "REVOKE UPDATE ON " + db.receipts() + " FROM " + RUNTIME},
                {"GRANT SELECT ON " + db.receipts() + " TO PUBLIC",
                        "REVOKE SELECT ON " + db.receipts() + " FROM PUBLIC"},
                {"ALTER TABLE " + db.receipts() + " DISABLE TRIGGER fs_receipt_immutable",
                        "ALTER TABLE " + db.receipts() + " ENABLE TRIGGER fs_receipt_immutable"},
                {"ALTER TABLE " + db.receipts() + " ADD COLUMN test_extra text",
                        "ALTER TABLE " + db.receipts() + " DROP COLUMN test_extra"}};
        for (var probe : probes) {
            adminSql(probe[0]);
            try (var ignored = as(admin)) {
                var before = effects();
                code("FS_SCHEMA_NOT_READY", () -> setup.createFarm(UUID.randomUUID(), draft()));
                assertThat(effects()).isEqualTo(before);
            } finally {
                adminSql(probe[1]);
            }
        }
    }
    @Test
    void snapshotIsHistoricalAfterRenameAndDeletion() {
        try (var ignored = as(admin)) {
            UUID key = UUID.randomUUID();
            var first = setup.createFarm(key, draft());
            long id = first.receipt().resourceId();
            farmService.update(id, new FarmRequest("TEST renamed", null, null, null, null));
            assertThat(setup.operation(key)).isEqualTo(first.receipt());
            farmService.delete(id);
            assertThat(setup.createFarm(key, draft()).receipt()).isEqualTo(first.receipt());
            assertThatThrownBy(() -> farmService.getById(id)).isInstanceOf(ResourceNotFoundException.class);
        }
    }
    @Test
    void corsDoesNotBroadenOriginsOrRequireNewResponseHeaderExposure() throws Exception {
        var r = mvc
                .perform(options("/api/farms").header("Origin", "http://localhost:5199")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "Authorization,Content-Type,Idempotency-Key"))
                .andReturn();
        assertThat(r.getResponse().getStatus()).isEqualTo(200);
        assertThat(r.getResponse().getHeader("Access-Control-Allow-Origin")).isEqualTo("http://localhost:5199");
        assertThat(r.getResponse().getHeader("Access-Control-Expose-Headers")).isNull();
        assertThat(mvc.perform(options("/api/farms").header("Origin", "http://unapproved.invalid")
                .header("Access-Control-Request-Method", "POST")).andReturn().getResponse().getStatus()).isEqualTo(403);
    }
    @Test
    void missingCoordinatesNeverInvokeWeatherProvider() {
        var rest = Mockito.mock(RestTemplate.class);
        var weather = new WeatherService(rest);
        assertThat(weather.getForFarm(farm)).isNull();
        Mockito.verifyNoInteractions(rest);
    }
    @AfterAll
    void retainFixtureInventory() throws Exception {
        Path out = Path.of("target/farm-setup-fixture-inventory.json");
        Files.writeString(out,
                JSON.writeValueAsString(Map.of("applicationSchema", APP, "receiptSchema", RECEIPTS, "runtimeRole",
                        RUNTIME, "runtimeUser", jdbc.queryForObject("SELECT current_user", String.class),
                        "receiptCount", count("admin_setup_operation"), "fixturesRetained", true)),
                StandardCharsets.UTF_8);
    }
}
