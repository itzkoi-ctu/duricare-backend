package ctu.project.duricare.knowledge.governance;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

import ctu.project.duricare.testing.TestDatabaseGuard;

/**
 * Deliberate synthetic schema construction, separate from guarded application startup.
 */
public final class GovernanceHttpFixture {
    public static void createModel(String schema) throws Exception {
        if (!schema.matches("test_gov002_[abc]_" + "[a-f0-9]{32}")) {
            throw new IllegalArgumentException("Unsafe fixture schema");
        }
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            s.execute("CREATE SCHEMA " + schema);
        }
        var factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD")));
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setPackagesToScan("ctu.project.duricare");
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "create", "hibernate.default_schema", schema,
                "hibernate.physical_naming_strategy",
                "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
        try {
            factory.afterPropertiesSet();
        } finally {
            factory.destroy();
        }
        try (var db = TestDatabaseGuard.connection(); var s = db.createStatement()) {
            s.execute("DROP TABLE " + schema + ".knowledge_review_decision," + schema + ".knowledge_review_assignment");
            for (var file : List.of("expert-phase1a.sql", "knowledge-phase1b1.sql", "knowledge-gov002.sql",
                    "knowledge-gov002.sql", "owner-expand.sql")) {
                String text = new String(Objects
                        .requireNonNull(GovernanceHttpFixture.class.getResourceAsStream("/db/" + file)).readAllBytes(),
                        StandardCharsets.UTF_8).replace("__SCHEMA__", schema);
                try {
                    s.execute(text);
                } catch (Exception e) {
                    s.execute("ROLLBACK");
                    throw e;
                }
            }
        }
    }
}
