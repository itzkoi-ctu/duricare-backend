package ctu.project.duricare.knowledge.governance.repository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import ctu.project.duricare.knowledge.catalog.repository.OriginCatalogBridge;
import ctu.project.duricare.knowledge.catalog.repository.OriginSchema;
import ctu.project.duricare.knowledge.governance.exception.GovernanceException;

/**
 * Read-only readiness. Never install/repair schema or execute a modified catalog function.
 */
@Repository
public class GovernanceSchemaCheck {
    private final JdbcTemplate jdbc;
    private final String schema;
    private final String expectedBodyHash;

    public GovernanceSchemaCheck(JdbcTemplate jdbc,
            @Value("${spring.jpa.properties.hibernate.default_schema:public}") String schema) {
        this.jdbc = jdbc;
        this.schema = schema;
        this.expectedBodyHash = bodyHash(schema);
    }

    private static String bodyHash(String schema) {
        try (var input = new ClassPathResource("db/knowledge-phase1b1.sql").getInputStream()) {
            String sql = new String(input.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n")
                    .replace("__SCHEMA__", schema);
            var body = Pattern.compile("\\$catalog_body\\$(.*?)\\$catalog_body\\$", Pattern.DOTALL).matcher(sql);
            if (!body.find()) {
                throw new IllegalStateException("Missing governance catalog contract");
            }
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("MD5").digest(body.group(1).getBytes(StandardCharsets.UTF_8)));
        } catch (IOException | NoSuchAlgorithmException failure) {
            throw new IllegalStateException("Cannot load governance catalog contract");
        }
    }

    public void requireReady() {
        if (!schema.matches("[a-z_][a-z0-9_]{0,62}")) {
            throw unavailable();
        }
        try {
            boolean expanded = OriginCatalogBridge.expanded(jdbc, schema);
            if (expanded) {
                OriginSchema.require(jdbc, schema);
            }
            String verifier = expanded ? "korg_schema_problem" : "kg_schema_problem";
            String bodyHash = expanded ? OriginCatalogBridge.bodyHash(schema, verifier) : expectedBodyHash;
            // Verify the verifier before execution; source comes from the same reviewed SQL resource.
            Boolean trusted = jdbc.queryForObject(
                    """
                    SELECT count(*)=1 AND coalesce(bool_and(
                      p.pronargs=1 AND p.proargtypes[0]='text'::regtype AND p.prorettype='text'::regtype
                      AND p.prokind='f' AND NOT p.prosecdef AND NOT p.proisstrict AND NOT p.proretset
                      AND NOT p.proleakproof AND p.provolatile='v' AND p.proparallel='u' AND l.lanname='plpgsql'
                      AND p.proowner=(SELECT c.relowner FROM pg_catalog.pg_class c JOIN pg_catalog.pg_namespace n ON n.oid=c.relnamespace
                        WHERE n.nspname=? AND c.relname='expert_profile' AND c.relkind='r')
                      AND p.proconfig=ARRAY['search_path=pg_catalog']::text[]
                      AND md5(replace(p.prosrc,E'\\r\\n',E'\\n')) IN (?,?)
                      AND has_function_privilege(current_user,p.oid,'EXECUTE')),false)
                    FROM pg_catalog.pg_proc p JOIN pg_catalog.pg_namespace n ON n.oid=p.pronamespace
                    JOIN pg_catalog.pg_language l ON l.oid=p.prolang
                    WHERE n.nspname=? AND p.proname=?
                    """,
                    Boolean.class, schema, bodyHash,
                    expanded ? OriginCatalogBridge.compatibleBodyHash(schema, verifier) : bodyHash, schema, verifier);
            if (!Boolean.TRUE.equals(trusted)) {
                throw unavailable();
            }
            Boolean ready = jdbc.queryForObject("SELECT " + schema + "." + verifier + "('ready') IS NULL",
                    Boolean.class);
            if (!Boolean.TRUE.equals(ready)) {
                throw unavailable();
            }
        } catch (DataAccessException failure) {
            throw unavailable();
        }
    }

    private static GovernanceException unavailable() {
        return new GovernanceException(503, "schema_not_ready");
    }
}
