package duricare.acceptance.ki002;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import jakarta.persistence.EntityManager;

import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.expert.entity.ExpertProfile;
import ctu.project.duricare.identity.expert.entity.VerificationStatus;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.knowledge.importing.config.ImportTopology;
import ctu.project.duricare.knowledge.importing.service.ImportPolicy;

import static duricare.acceptance.ki002.FixtureSupport.connection;
import static duricare.acceptance.ki002.FixtureSupport.env;
import static duricare.acceptance.ki002.FixtureSupport.guard;
import static duricare.acceptance.ki002.FixtureSupport.historicalHashes;
import static duricare.acceptance.ki002.FixtureSupport.inventory;
import static duricare.acceptance.ki002.FixtureSupport.schema;
import static duricare.acceptance.ki002.FixtureSupport.sqlResource;
import static duricare.acceptance.ki002.FixtureSupport.write;

/** Deliberate model creation only for a new owned disposable schema, never startup DDL. */
public final class FixtureModel {
    public static void main(String[] args) throws Exception {
        guard();
        if (args.length != 1) {
            throw new IllegalArgumentException("model|expand|inventory");
        }
        switch (args[0]) {
            case "model" -> model();
            case "expand" -> {
                sqlResource("knowledge-import-precheck.sql");
                var before = inventory();
                var historical = historicalHashes();
                sqlResource("knowledge-import-expand.sql");
                sqlResource("knowledge-import-postcheck.sql");
                var after = historicalHashes();
                write("expansion", Map.of("before", before, "after", inventory(), "historicalBefore", historical,
                        "historicalAfter", after, "historicalPreserved", historical.equals(after)));
                if (!historical.equals(after)) {
                    throw new IllegalStateException("Historical fixture changed during expansion");
                }
            }
            case "inventory" -> write("inventory", inventory());
            default -> throw new IllegalArgumentException("Unknown fixture command");
        }
    }
    private static void model() throws Exception {
        try (var c = connection();
                var s = c.createStatement();
                var r = s.executeQuery(
                        "SELECT rolsuper,rolbypassrls,rolcreaterole,rolcreatedb FROM pg_roles WHERE rolname=current_user")) {
            if (!r.next() || r.getBoolean(1) || r.getBoolean(2) || r.getBoolean(3) || r.getBoolean(4)) {
                throw new IllegalStateException("Unprivileged fixture owner required");
            }
        }
        try (var c = connection(); var s = c.createStatement()) {
            s.execute("CREATE SCHEMA " + schema());
        }
        var factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(new DriverManagerDataSource(env("DB_URL"), env("DB_USERNAME"), env("DB_PASSWORD")));
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setPackagesToScan("ctu.project.duricare");
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create", "hibernate.default_schema", schema(),
                "hibernate.physical_naming_strategy",
                "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
        try {
            factory.afterPropertiesSet();
            try (var c = connection(); var s = c.createStatement()) {
                s.execute("DROP TABLE " + schema() + ".knowledge_review_decision," + schema()
                        + ".knowledge_review_assignment");
            }
            for (String file : List.of("expert-phase1a.sql", "knowledge-phase1b1.sql", "knowledge-gov002.sql",
                    "knowledge-gov002.sql")) {
                sqlResource(file);
            }
            seed(Objects.requireNonNull(factory.getObject()).createEntityManager());
        } finally {
            factory.destroy();
        }
        var proof = new ImportTopology(1L, "DIRECT", "TEST-KI002-NETWORK-NONE", "knowledge_import_test", schema(),
                ImportPolicy.sha(env("DB_URL")), ImportPolicy.sha(env("DB_USERNAME")), Instant.now().toString(),
                "TEST-operator", "HUMAN-local-acceptance-20261111", "TEST-network-none-companion-proof",
                "loopback-fixture");
        write("topology", proof);
        write("model", Map.of("inventory", inventory(), "runtimeSuperuser", false, "bypassRls", false, "createRole",
                false, "createDb", false, "scope", "SYNTHETIC_DISPOSABLE_MODEL_ONLY"));
    }
    private static void seed(EntityManager em) throws Exception {
        var identities = new LinkedHashMap<String, Object>();
        var jwt = new JwtService(env("JWT_SECRET"), 60, 1, false, new StandardEnvironment());
        try {
            em.getTransaction().begin();
            var farm = new Farm();
            farm.setName("TEST-KI002-FARM");
            em.persist(farm);
            User admin = user(em, "admin", Role.ADMIN, null);
            identities.put("admin", identity(admin, jwt));
            for (String name : List.of("expert-a", "expert-b", "pending", "suspended")) {
                User u = user(em, name, Role.EXPERT, null);
                var profile = new ExpertProfile();
                profile.setUser(u);
                profile.setFullName("TEST-" + name);
                profile.setSpecialties("TEST-only");
                if (!name.equals("pending")) {
                    profile.setVerificationStatus(VerificationStatus.VERIFIED);
                    profile.setVerifiedBy(admin);
                    profile.setVerifiedAt(Instant.now());
                }
                if (name.equals("suspended")) {
                    profile.setVerificationStatus(VerificationStatus.SUSPENDED);
                    profile.setSuspendedBy(admin);
                    profile.setSuspendedAt(Instant.now());
                    profile.setSuspensionReason("TEST-fixture");
                }
                em.persist(profile);
                identities.put(name, identity(u, jwt));
            }
            User owner = user(em, "owner", Role.OWNER, farm);
            identities.put("owner", identity(owner, jwt));
            User disabled = user(em, "disabled", Role.ADMIN, null);
            identities.put("disabled", identity(disabled, jwt));
            disabled.setEnabled(false);
            em.getTransaction().commit();
            write("identities-private", identities);
        } finally {
            if (em.getTransaction().isActive()) {
                em.getTransaction().rollback();
            }
            em.close();
        }
    }
    private static User user(EntityManager em, String name, Role role, Farm farm) {
        User u = new User();
        u.setEmail("test-ki002-" + name + "@example.invalid");
        u.setPasswordHash("TEST-NO-PASSWORD-LOGIN");
        u.setRole(role);
        u.setFarm(farm);
        em.persist(u);
        em.flush();
        return u;
    }
    private static Map<String, Object> identity(User u, JwtService jwt) {
        return Map.of("userId", u.getId(), "email", u.getEmail(), "role", u.getRole().name(), "token",
                jwt.generateAccessToken(u));
    }
}
