package ctu.project.duricare.farm.setup.config;

import java.util.Locale;
import java.util.Set;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/** Metadata-only startup guard. Keyless operation is allowed without the receipt expansion. */
@Configuration(proxyBeanMethods = false)
public class FarmSetupStartupSafety {
    @Bean
    public static BeanFactoryPostProcessor farmSetupAutomaticDdlSafety(Environment env) {
        return factory -> {
            String ddl = env.getProperty("spring.jpa.hibernate.ddl-auto", "validate").strip().toLowerCase(Locale.ROOT);
            if (!Set.of("none", "validate").contains(ddl)
                    || !"never".equalsIgnoreCase(env.getProperty("spring.sql.init.mode", "never").strip())) {
                reject();
            }
            String direct = env.getProperty("spring.jpa.properties.hibernate.hbm2ddl.auto", ddl).strip()
                    .toLowerCase(Locale.ROOT);
            if (!Set.of("none", "validate").contains(direct)) {
                reject();
            }
            for (String prefix : new String[]{"jakarta.persistence", "javax.persistence"}) {
                for (String target : new String[]{"database", "scripts"}) {
                    String value = env.getProperty(
                            "spring.jpa.properties." + prefix + ".schema-generation." + target + ".action", "none");
                    if (!"none".equalsIgnoreCase(value.strip())) {
                        reject();
                    }
                }
            }
        };
    }
    private static void reject() {
        throw new IllegalStateException("FARM_SETUP_AUTOMATIC_DDL_FORBIDDEN");
    }
}
