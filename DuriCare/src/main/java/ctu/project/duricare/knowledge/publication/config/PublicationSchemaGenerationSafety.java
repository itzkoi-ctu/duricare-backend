package ctu.project.duricare.knowledge.publication.config;

import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.hibernate.autoconfigure.HibernatePropertiesCustomizer;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import ctu.project.duricare.telemetry.source.config.SourceSchemaGenerationSafety;

@Component
@Order(Ordered.LOWEST_PRECEDENCE)
public class PublicationSchemaGenerationSafety implements HibernatePropertiesCustomizer {
    private final String sqlInit;

    public PublicationSchemaGenerationSafety(@Value("${spring.sql.init.mode:never}") String sqlInit) {
        this.sqlInit = sqlInit;
    }

    @Override
    public void customize(Map<String, Object> properties) {
        // Includes Jakarta/legacy JPA database AND script generation. Flags cannot authorize DDL.
        new SourceSchemaGenerationSafety().customize(properties);
        if (!"never".equalsIgnoreCase(sqlInit.strip())) {
            throw new IllegalStateException("PUBLICATION_AUTOMATIC_SQL_INIT_FORBIDDEN");
        }
    }
}
