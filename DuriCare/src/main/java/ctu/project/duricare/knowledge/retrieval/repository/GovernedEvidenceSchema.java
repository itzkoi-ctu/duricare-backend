package ctu.project.duricare.knowledge.retrieval.repository;

import java.util.Objects;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import ctu.project.duricare.knowledge.catalog.repository.PublicationCatalogReadiness;

/**
 * Read-only evidence-column prerequisite; expansion SQL is never executed here.
 */
@Component
public class GovernedEvidenceSchema {
    private final JdbcTemplate jdbc;
    private final String schema;

    public GovernedEvidenceSchema(JdbcTemplate jdbc,
            @Value("${spring.jpa.properties.hibernate.default_schema:public}") String schema) {
        if (!schema.matches("[a-z_][a-z0-9_]{0,62}")) {
            throw new IllegalArgumentException("Invalid schema");
        }
        this.jdbc = jdbc;
        this.schema = schema;
    }

    public void requireReady() {
        Long columns = jdbc.queryForObject(
                "SELECT count(*) FROM pg_attribute a JOIN pg_class c ON c.oid=a.attrelid JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relname IN ('agent_message','alert') AND a.attname='knowledge_evidence' AND a.atttypid='jsonb'::regtype AND NOT a.attnotnull AND NOT a.atthasdef AND NOT a.attisdropped",
                Long.class, schema);
        if (!Objects.equals(columns, 2L)) {
            throw new IllegalStateException("GOVERNED_EVIDENCE_SCHEMA_NOT_READY");
        }
        if (!PublicationCatalogReadiness.tablesPrivate(jdbc, schema, "'agent_message','alert'")) {
            throw new IllegalStateException("GOVERNED_EVIDENCE_PRIVACY_NOT_READY");
        }
    }
}
