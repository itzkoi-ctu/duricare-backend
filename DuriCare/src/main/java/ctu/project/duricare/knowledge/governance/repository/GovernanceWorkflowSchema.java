package ctu.project.duricare.knowledge.governance.repository;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import ctu.project.duricare.knowledge.catalog.repository.OriginCatalogBridge;
import ctu.project.duricare.knowledge.catalog.repository.OriginSchema;
import ctu.project.duricare.knowledge.governance.exception.GovernanceException;

@Component
public class GovernanceWorkflowSchema {
    private final JdbcTemplate jdbc;
    private final String schema;
    private final String hash;

    public GovernanceWorkflowSchema(JdbcTemplate jdbc,
            @Value("${spring.jpa.properties.hibernate.default_schema:public}") String schema) {
        this.jdbc = jdbc;
        this.schema = schema;
        try (var in = new ClassPathResource("db/knowledge-gov002.sql").getInputStream()) {
            var text = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n").replace("__SCHEMA__",
                    schema);
            var match = Pattern
                    .compile(Pattern.quote("$kg2_body$") + "(.*?)" + Pattern.quote("$kg2_body$"), Pattern.DOTALL)
                    .matcher(text);
            if (!match.find()) {
                throw new IllegalStateException("Missing GOV002 verifier");
            }
            hash = HexFormat.of().formatHex(
                    MessageDigest.getInstance("MD5").digest(match.group(1).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Cannot load GOV002 schema contract", e);
        }
    }

    public void requireReady() {
        if (!schema.matches("[a-z_][a-z0-9_]{0,62}")) {
            throw new GovernanceException(503, "schema_not_ready");
        }
        try {
            boolean expanded = OriginCatalogBridge.expanded(jdbc, schema);
            if (expanded) {
                OriginSchema.require(jdbc, schema);
            }
            String verifier = expanded ? "korg2_schema_problem" : "kg2_schema_problem";
            String expected = expanded ? OriginCatalogBridge.bodyHash(schema, verifier) : hash;
            Boolean trusted = jdbc.queryForObject(
                    "SELECT count(*)=1 AND coalesce(bool_and(NOT p.prosecdef AND p.prokind='f' AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof AND p.provolatile='v' AND p.prolang=(SELECT oid FROM pg_language WHERE lanname='plpgsql') AND p.pronargs=0 AND p.prorettype='text'::regtype AND p.proconfig=ARRAY['search_path=pg_catalog']::text[] AND p.proowner=(SELECT relowner FROM pg_class WHERE oid=to_regclass(?)) AND md5(replace(p.prosrc,E'\r\n',E'\n')) IN (?,?)),false) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname=? AND p.proname=?",
                    Boolean.class, schema + ".knowledge_source", expected,
                    expanded ? OriginCatalogBridge.compatibleBodyHash(schema, verifier) : expected, schema, verifier);
            if (!Boolean.TRUE.equals(trusted) || !Boolean.TRUE
                    .equals(jdbc.queryForObject("SELECT " + schema + "." + verifier + "() IS NULL", Boolean.class))) {
                throw new GovernanceException(503, "schema_not_ready");
            }
        } catch (DataAccessException e) {
            throw new GovernanceException(503, "schema_not_ready");
        }
    }
}
