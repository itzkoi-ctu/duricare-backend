package ctu.project.duricare.farm.layout.config;

import java.util.Locale;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/** Runs before SQL initializers or entity-manager creation; no datasource access. */
@Configuration(proxyBeanMethods = false)
public class FarmVisualStartupSafety {
    @Bean
    public static BeanFactoryPostProcessor farmVisualAutomaticDdlSafety(Environment env) {
        return factory -> {
            boolean enabled = env.getProperty("farm-visual.enabled", Boolean.class,
                    env.getProperty("FARM_VIS_ENABLED", Boolean.class, false));
            if (!"never".equals(normal(env.getProperty("spring.sql.init.mode", "never")))) {
                reject();
            }
            if (!enabled) {
                return;
            }
            String h = normal(env.getProperty("spring.jpa.hibernate.ddl-auto", "validate"));
            if (!h.equals("none") && !h.equals("validate")) {
                reject();
            }
            for (String prefix : new String[]{"jakarta.persistence", "javax.persistence"}) {
                for (String target : new String[]{"database", "scripts"}) {
                    String configured = env.getProperty(
                            "spring.jpa.properties." + prefix + ".schema-generation." + target + ".action", "none");
                    if (!"none".equals(normal(configured))) {
                        reject();
                    }
                }
            }
        };
    }
    private static String normal(String s) {
        return s.trim().toLowerCase(Locale.ROOT);
    }
    private static void reject() {
        throw new IllegalStateException("FARM_VIS_AUTOMATIC_DDL_FORBIDDEN");
    }
}
