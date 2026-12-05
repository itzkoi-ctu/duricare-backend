package ctu.project.duricare.knowledge.publication.config;

import java.util.HashMap;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

/**
 * Reject initialization overrides before SQL initialization or EntityManagerFactory creation.
 */
public class PublicationStartupEnvironment implements EnvironmentPostProcessor, Ordered {
    @Override
    public int getOrder() {
        return ConfigDataEnvironmentPostProcessor.ORDER + 1;
    }

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment env, SpringApplication app) {
        var properties = new HashMap<String, Object>();
        properties.put("hibernate.hbm2ddl.auto", env.getProperty("spring.jpa.properties.hibernate.hbm2ddl.auto",
                env.getProperty("spring.jpa.hibernate.ddl-auto", "validate")));
        for (String prefix : new String[]{"jakarta.persistence", "javax.persistence"}) {
            for (String target : new String[]{"database", "scripts"}) {
                String key = prefix + ".schema-generation." + target + ".action";
                String action = env.getProperty("spring.jpa.properties." + key);
                if (action != null) {
                    properties.put(key, action);
                }
            }
        }
        new PublicationSchemaGenerationSafety(env.getProperty("spring.sql.init.mode", "never")).customize(properties);
        if (env.getProperty("knowledge.publication.activation-enabled", Boolean.class, false)
                && !env.getProperty("knowledge.governed-retrieval.enabled", Boolean.class, false)) {
            throw new IllegalStateException("PUBLICATION_GATE_UNAVAILABLE: activation requires governed reader");
        }
        if (env.getProperty("knowledge.publication.worker-enabled", Boolean.class, false)
                && !env.getProperty("knowledge.publication.api-enabled", Boolean.class, false)) {
            throw new IllegalStateException("PUBLICATION_WORKER_REQUIRES_API");
        }
    }
}
