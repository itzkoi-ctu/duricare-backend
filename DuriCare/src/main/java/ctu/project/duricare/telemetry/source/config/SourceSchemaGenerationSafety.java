package ctu.project.duricare.telemetry.source.config;

import java.util.Locale;
import java.util.Map;

import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * Runs before the EntityManagerFactory; identity feature flags never authorize DDL.
 */
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class SourceSchemaGenerationSafety implements HibernatePropertiesCustomizer {
    @Override
    public void customize(Map<String, Object> properties) {
        String action = value(properties.getOrDefault("hibernate.hbm2ddl.auto", "validate"));
        if (!action.equals("validate") && !action.equals("none")) {
            reject();
        }
        for (String prefix : new String[]{"jakarta.persistence", "javax.persistence"}) {
            for (String target : new String[]{"database", "scripts"}) {
                Object configured = properties.get(prefix + ".schema-generation." + target + ".action");
                if (configured != null && !value(configured).equals("none")) {
                    reject();
                }
            }
        }
        properties.put("hibernate.hbm2ddl.auto", action);
    }

    private static String value(Object action) {
        return action == null ? "" : action.toString().trim().toLowerCase(Locale.ROOT);
    }

    private static void reject() {
        throw new IllegalStateException("SOURCE_AUTOMATIC_DDL_FORBIDDEN: use reviewed explicit SQL; "
                + "Hibernate schema action must be validate or none");
    }
}
