package ctu.project.duricare.knowledge.publication.repository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.regex.Pattern;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.DependsOn;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import ctu.project.duricare.knowledge.catalog.repository.PublicationCatalogReadiness;
import ctu.project.duricare.knowledge.publication.exception.PublicationException;

/**
 * Authenticating read-only catalog guard. Never execute an untrusted verifier.
 */
@Component
@DependsOn("entityManagerFactory")
public class PublicationSchema implements InitializingBean {
    private final JdbcTemplate jdbc;
    private final String schema, hash, workerHash;
    private final boolean enabled;

    public PublicationSchema(JdbcTemplate jdbc,
            @Value("${spring.jpa.properties.hibernate.default_schema:public}") String schema,
            @Value("${knowledge.publication.api-enabled:false}") boolean enabled) {
        this.jdbc = jdbc;
        this.schema = schema;
        this.enabled = enabled;
        try (var in = new ClassPathResource("db/knowledge-publication-foundation.sql").getInputStream()) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n")
                    .replace("__SCHEMA__", schema);
            var match = Pattern
                    .compile(Pattern.quote("$publication_catalog$") + "(.*?)" + Pattern.quote("$publication_catalog$"),
                            Pattern.DOTALL)
                    .matcher(text);
            if (!match.find()) {
                throw new IllegalStateException("Missing publication catalog contract");
            }
            hash = HexFormat.of().formatHex(
                    MessageDigest.getInstance("MD5").digest(match.group(1).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot load publication catalog contract", failure);
        }
        try (var in = new ClassPathResource("db/knowledge-publication-worker.sql").getInputStream()) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n")
                    .replace("__SCHEMA__", schema);
            var match = Pattern.compile(Pattern.quote("$worker_catalog$") + "(.*?)" + Pattern.quote("$worker_catalog$"),
                    Pattern.DOTALL).matcher(text);
            if (!match.find()) {
                throw new IllegalStateException("Missing worker catalog contract");
            }
            workerHash = HexFormat.of().formatHex(
                    MessageDigest.getInstance("MD5").digest(match.group(1).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot load worker catalog contract", failure);
        }
    }

    @Override
    public void afterPropertiesSet() {
        if (enabled) {
            requireReady();
        }
    }

    public void requireReady() {
        requireCatalog(false);
    }

    public void requireWorkerReady() {
        requireCatalog(true);
    }

    private void requireCatalog(boolean workerOnly) {
        if (!schema.matches("[a-z_][a-z0-9_]{0,62}")) {
            throw unavailable();
        }
        try {
            PublicationCatalogReadiness.require(jdbc, schema, workerOnly, hash, workerHash);
        } catch (DataAccessException failure) {
            throw unavailable();
        }
    }

    private static PublicationException unavailable() {
        return new PublicationException(503, "publication_schema_not_ready");
    }
}
