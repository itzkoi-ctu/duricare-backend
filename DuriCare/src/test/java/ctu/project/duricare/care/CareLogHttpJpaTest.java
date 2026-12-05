package ctu.project.duricare.care;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceContext;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.http.MediaType;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import ctu.project.duricare.care.controller.CareLogController;
import ctu.project.duricare.care.dto.CareLogRequest;
import ctu.project.duricare.care.entity.CareLog;
import ctu.project.duricare.care.repository.CareLogRepository;
import ctu.project.duricare.care.service.CareLogService;
import ctu.project.duricare.care.service.ICareLogService;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Tree;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.farm.service.FarmZoneScopeLookupAdapter;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.AuthorizationExceptionHandler;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real controller/method security, Spring transaction proxy and PostgreSQL; no Boot/provider startup. */
@IsolatedDatabaseTest
@SpringJUnitConfig(CareLogHttpJpaTest.Config.class)
@WebAppConfiguration
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class CareLogHttpJpaTest {
    private static final String SCHEMA = "test_arch_care_" + UUID.randomUUID().toString().replace("-", "");
    private static final Instant AT = Instant.parse("2026-12-01T02:00:00Z");

    @Configuration
    @EnableWebMvc
    @EnableMethodSecurity
    @EnableTransactionManagement
    @EnableJpaRepositories(basePackageClasses = {CareLogRepository.class, ZoneRepository.class})
    @Import({CareLogController.class, CareLogService.class, CurrentUserContext.class,
            AuthorizationExceptionHandler.class, FarmZoneScopeLookupAdapter.class})
    static class Config {
        @Bean
        DataSource dataSource() throws Exception {
            TestDatabaseGuard.validateConfigured();
            try (var connection = TestDatabaseGuard.connection(); var sql = connection.createStatement()) {
                sql.execute("CREATE SCHEMA " + SCHEMA);
            }
            return new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                    System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        }

        @Bean
        LocalContainerEntityManagerFactoryBean entityManagerFactory(DataSource dataSource) {
            var factory = new LocalContainerEntityManagerFactoryBean();
            factory.setDataSource(dataSource);
            factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
            factory.setPackagesToScan("ctu.project.duricare.alerting.entity", "ctu.project.duricare.care.entity",
                    "ctu.project.duricare.farm.entity", "ctu.project.duricare.telemetry.entity");
            factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create", "hibernate.default_schema", SCHEMA,
                    "hibernate.physical_naming_strategy",
                    "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
            return factory;
        }

        @Bean
        PlatformTransactionManager transactionManager(EntityManagerFactory factory) {
            return new JpaTransactionManager(factory);
        }
    }

    @Autowired
    private WebApplicationContext context;
    @Autowired
    private CurrentUserContext users;
    @Autowired
    private ICareLogService service;
    @Autowired
    private CareLogRepository logs;
    @Autowired
    private PlatformTransactionManager transactions;
    @Autowired
    private EntityManagerFactory factory;
    @PersistenceContext
    private EntityManager entities;

    private MockMvc mvc;
    private Long ownFarm;
    private Long ownZone;
    private Long secondZone;
    private Long foreignZone;
    private Long ownTree;
    private Long secondTree;
    private Long foreignTree;
    private Long ownLog;
    private Long foreignLog;

    @BeforeEach
    void prepare() {
        mvc = MockMvcBuilders.webAppContextSetup(context).build();
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            entities.createQuery("delete from CareLog").executeUpdate();
            entities.createQuery("delete from Tree").executeUpdate();
            entities.createQuery("delete from Zone").executeUpdate();
            entities.createQuery("delete from Farm").executeUpdate();
            Farm farm = Farm.builder().name("TEST-own").build();
            entities.persist(farm);
            ownFarm = farm.getId();
            Farm other = Farm.builder().name("TEST-foreign").build();
            entities.persist(other);
            Zone first = zone(farm, "TEST-OWN");
            Zone second = zone(farm, "TEST-SECOND");
            Zone foreign = zone(other, "TEST-OTHER");
            ownZone = first.getId();
            secondZone = second.getId();
            foreignZone = foreign.getId();
            ownTree = tree(first).getId();
            secondTree = tree(second).getId();
            foreignTree = tree(foreign).getId();
            ownLog = log(first, AT, "TEST-owned").getId();
            log(first, AT.plusSeconds(60), "TEST-newest");
            foreignLog = log(foreign, AT.plusSeconds(120), "TEST-private").getId();
        });
    }

    private Zone zone(Farm farm, String code) {
        Zone zone = Zone.builder().farm(farm).code(code).name(code).build();
        entities.persist(zone);
        return zone;
    }

    private Tree tree(Zone zone) {
        Tree tree = new Tree();
        tree.setZone(zone);
        entities.persist(tree);
        return tree;
    }

    private CareLog log(Zone zone, Instant time, String note) {
        CareLog log = new CareLog();
        log.setZone(zone);
        log.setActionType("WATER");
        log.setNote(note);
        log.setPerformBy("TEST-operator");
        log.setPerformedAt(time);
        entities.persist(log);
        return log;
    }

    private CurrentUserContext.Scope actor(Role role) {
        return users.withIdentity(new CurrentUserContext.Identity("TEST@example.invalid", role,
                role == Role.OWNER ? ownFarm : null, false));
    }

    private String body(Long zone, Long tree) {
        return "{\"zoneId\":" + zone + ",\"treeId\":" + tree
                + ",\"actionType\":\"FERTILIZE\",\"note\":\"TEST-updated\","
                + "\"performBy\":\"TEST-operator\",\"performedAt\":\"2026-12-01T02:00:00Z\"}";
    }

    @Test
    void adminCrudKeepsStatusBodyAndPhysicalPersistence() throws Exception {
        try (var scope = actor(Role.ADMIN)) {
            mvc.perform(post("/api/care-logs").contentType(MediaType.APPLICATION_JSON).content(body(ownZone, ownTree)))
                    .andExpect(status().isCreated()).andExpect(jsonPath("$.zoneCode").value("TEST-OWN"))
                    .andExpect(jsonPath("$.treeId").value(ownTree))
                    .andExpect(jsonPath("$.performedAt").value(AT.toString()));
            mvc.perform(put("/api/care-logs/" + ownLog).contentType(MediaType.APPLICATION_JSON)
                    .content(body(ownZone, ownTree))).andExpect(status().isOk())
                    .andExpect(jsonPath("$.note").value("TEST-updated"));
            mvc.perform(get("/api/care-logs/" + ownLog)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.actionType").value("FERTILIZE"));
            mvc.perform(delete("/api/care-logs/" + ownLog)).andExpect(status().isNoContent());
            mvc.perform(get("/api/care-logs/" + ownLog)).andExpect(status().isNotFound());
            assertThat(logs.existsById(ownLog)).isFalse();
        }
    }

    @Test
    void ownerListFiltersAtRepositoryAndPreservesNewestFirst() throws Exception {
        try (var scope = actor(Role.OWNER)) {
            mvc.perform(get("/api/care-logs")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2))
                    .andExpect(jsonPath("$[0].note").value("TEST-newest"))
                    .andExpect(jsonPath("$[1].note").value("TEST-owned"));
            mvc.perform(get("/api/care-logs").param("zoneCode", "TEST-OWN")).andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(2));
        }
    }

    @Test
    void ownerCanCreateAndReadOwnTreeLog() throws Exception {
        try (var scope = actor(Role.OWNER)) {
            mvc.perform(post("/api/care-logs").contentType(MediaType.APPLICATION_JSON).content(body(ownZone, ownTree)))
                    .andExpect(status().isCreated());
            mvc.perform(get("/api/care-logs/" + ownLog)).andExpect(status().isOk());
            assertThat(logs.count()).isEqualTo(4);
        }
    }

    @Test
    void foreignFarmReadUpdateDeleteRemainForbiddenWithoutWrite() throws Exception {
        try (var scope = actor(Role.OWNER)) {
            mvc.perform(get("/api/care-logs/" + foreignLog)).andExpect(status().isForbidden());
            mvc.perform(put("/api/care-logs/" + foreignLog).contentType(MediaType.APPLICATION_JSON)
                    .content(body(ownZone, ownTree))).andExpect(status().isForbidden());
            mvc.perform(delete("/api/care-logs/" + foreignLog)).andExpect(status().isForbidden());
            mvc.perform(get("/api/care-logs").param("zoneCode", "TEST-OTHER")).andExpect(status().isForbidden());
            assertThat(logs.count()).isEqualTo(3);
        }
    }

    @Test
    void ownerCannotCreateOrMoveLogIntoForeignZone() throws Exception {
        try (var scope = actor(Role.OWNER)) {
            mvc.perform(post("/api/care-logs").contentType(MediaType.APPLICATION_JSON)
                    .content(body(foreignZone, foreignTree))).andExpect(status().isForbidden());
            mvc.perform(put("/api/care-logs/" + ownLog).contentType(MediaType.APPLICATION_JSON)
                    .content(body(foreignZone, foreignTree))).andExpect(status().isForbidden());
            assertThat(service.getById(ownLog).zoneId()).isEqualTo(ownZone);
            assertThat(logs.count()).isEqualTo(3);
        }
    }

    @Test
    void mismatchedSameFarmTreeRejectsAndRollsBackUpdate() throws Exception {
        try (var scope = actor(Role.OWNER)) {
            mvc.perform(put("/api/care-logs/" + ownLog).contentType(MediaType.APPLICATION_JSON)
                    .content(body(ownZone, secondTree))).andExpect(status().isBadRequest());
            assertThat(service.getById(ownLog).note()).isEqualTo("TEST-owned");
            assertThat(logs.count()).isEqualTo(3);
        }
    }

    @Test
    void foreignTreeRejectsWithoutCreatingLog() throws Exception {
        try (var scope = actor(Role.OWNER)) {
            mvc.perform(
                    post("/api/care-logs").contentType(MediaType.APPLICATION_JSON).content(body(ownZone, foreignTree)))
                    .andExpect(status().isForbidden());
            assertThat(logs.count()).isEqualTo(3);
        }
    }

    @Test
    void expertIsDeniedEveryControllerMethod() throws Exception {
        try (var scope = actor(Role.EXPERT)) {
            mvc.perform(get("/api/care-logs")).andExpect(status().isForbidden());
            mvc.perform(get("/api/care-logs/" + ownLog)).andExpect(status().isForbidden());
            mvc.perform(post("/api/care-logs").contentType(MediaType.APPLICATION_JSON).content(body(ownZone, ownTree)))
                    .andExpect(status().isForbidden());
            mvc.perform(put("/api/care-logs/" + ownLog).contentType(MediaType.APPLICATION_JSON)
                    .content(body(ownZone, ownTree))).andExpect(status().isForbidden());
            mvc.perform(delete("/api/care-logs/" + ownLog)).andExpect(status().isForbidden());
            assertThat(logs.count()).isEqualTo(3);
        }
    }

    @Test
    void directServiceCallerStillEnforcesScope() {
        try (var scope = actor(Role.OWNER)) {
            assertThatThrownBy(() -> service.getById(foreignLog)).isInstanceOf(ForbiddenException.class);
            assertThatThrownBy(() -> service.delete(foreignLog)).isInstanceOf(ForbiddenException.class);
            assertThatThrownBy(
                    () -> service.update(foreignLog, new CareLogRequest(ownZone, ownTree, "WATER", "TEST", "TEST", AT)))
                    .isInstanceOf(ForbiddenException.class);
            assertThat(logs.count()).isEqualTo(3);
        }
    }

    @Test
    void unknownZoneAndLogRemainNotFound() throws Exception {
        try (var scope = actor(Role.ADMIN)) {
            mvc.perform(get("/api/care-logs/9223372036854775807")).andExpect(status().isNotFound());
            mvc.perform(
                    post("/api/care-logs").contentType(MediaType.APPLICATION_JSON).content(body(Long.MAX_VALUE, null)))
                    .andExpect(status().isNotFound());
            assertThat(logs.count()).isEqualTo(3);
        }
    }

    @Test
    void nullTreeAndServerTimestampKeepExistingBehavior() {
        try (var scope = actor(Role.OWNER)) {
            Instant before = Instant.now();
            var result = service.create(new CareLogRequest(secondZone, null, "WATER", "TEST", "TEST", null));
            assertThat(result.treeId()).isNull();
            assertThat(result.performedAt()).isBetween(before, Instant.now());
            assertThat(result.zoneCode()).isEqualTo("TEST-SECOND");
        }
    }

    @Test
    void mappingAndTransactionProxyRemainAvailable() {
        assertThat(AopUtils.isAopProxy(service)).isTrue();
        assertThat(factory.getMetamodel().getEntities()).hasSize(7);
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            Number count = (Number) entities.createNativeQuery("select count(*) from " + SCHEMA + ".care_log")
                    .getSingleResult();
            assertThat(count.longValue()).isEqualTo(3);
            assertThat(entities.createNativeQuery("select performed_at, perform_by from " + SCHEMA + ".care_log")
                    .getResultList()).hasSize(3);
        });
    }

    @AfterAll
    void closeOwnedSchema() throws Exception {
        factory.close();
        assertThat(SCHEMA).matches("test_arch_care_[a-f0-9]{32}");
        try (var connection = TestDatabaseGuard.connection(); var sql = connection.createStatement()) {
            sql.execute("DROP SCHEMA " + SCHEMA + " CASCADE");
        }
    }
}
