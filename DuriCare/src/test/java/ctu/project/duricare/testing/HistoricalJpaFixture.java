package ctu.project.duricare.testing;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.Map;

import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;

/**
 * Test-only historical model construction, before the application starts in validate mode.
 * No Spring flag/mock can enable production automatic DDL. Never reads the normal datasource.
 */
public final class HistoricalJpaFixture {
    private HistoricalJpaFixture() {
    }

    public static void model(String schema, boolean create) {
        TestDatabaseGuard.validateConfigured();
        if (!schema.matches("test_(?:be001_hibernate|gov001_hibernate|expert|knowledge|iotlab)_[a-f0-9]{32}")) {
            throw new IllegalArgumentException("Unsafe historical fixture schema");
        }
        var factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD")));
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setPackagesToScan("ctu.project.duricare");
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", create ? "create" : "update",
                "hibernate.default_schema", schema, "hibernate.physical_naming_strategy",
                "org.hibernate.boot.model.naming.CamelCaseToUnderscoresNamingStrategy"));
        try {
            factory.afterPropertiesSet();
        } finally {
            factory.destroy();
        }
        // Current model now includes OWNER audit/epoch fields. Explicit fixture expansion supplies
        // the constraints/triggers omitted by Hibernate's historical model construction above.
        try (var connection = TestDatabaseGuard.connection(); var statement = connection.createStatement()) {
            var resource = HistoricalJpaFixture.class.getResourceAsStream("/db/owner-expand.sql");
            if (resource == null) {
                throw new IllegalStateException("Missing OWNER fixture expansion");
            }
            try (resource) {
                statement.execute(
                        new String(resource.readAllBytes(), StandardCharsets.UTF_8).replace("__SCHEMA__", schema));
            }
        } catch (SQLException | IOException failure) {
            throw new IllegalStateException("OWNER historical fixture expansion failed", failure);
        }
    }
}
