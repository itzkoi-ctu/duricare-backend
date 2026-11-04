package ctu.project.DuriCare.knowledge.governance;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.DependsOn;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * Authenticating read-only catalog guard. Never execute an untrusted verifier.
 */
@Component
@DependsOn("entityManagerFactory")
public class PublicationSchema implements InitializingBean {
    private final JdbcTemplate jdbc;
    private final String schema, hash, workerHash;
    private final boolean enabled;

    public PublicationSchema(JdbcTemplate jdbc, @Value("${spring.jpa.properties.hibernate.default_schema:public}") String schema,
                             @Value("${knowledge.publication.api-enabled:false}") boolean enabled) {
        this.jdbc = jdbc;
        this.schema = schema;
        this.enabled = enabled;
        try (var in = new ClassPathResource("db/knowledge-publication-foundation.sql").getInputStream()) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n").replace("__SCHEMA__", schema);
            var match = Pattern.compile(Pattern.quote("$publication_catalog$") + "(.*?)" + Pattern.quote("$publication_catalog$"), Pattern.DOTALL).matcher(text);
            if (!match.find()) throw new IllegalStateException("Missing publication catalog contract");
            hash = HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(match.group(1).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot load publication catalog contract", failure);
        }
        try (var in = new ClassPathResource("db/knowledge-publication-worker.sql").getInputStream()) {
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n").replace("__SCHEMA__", schema);
            var match = Pattern.compile(Pattern.quote("$worker_catalog$") + "(.*?)" + Pattern.quote("$worker_catalog$"), Pattern.DOTALL).matcher(text);
            if (!match.find()) throw new IllegalStateException("Missing worker catalog contract");
            workerHash = HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(match.group(1).getBytes(StandardCharsets.UTF_8)));
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot load worker catalog contract", failure);
        }
    }

    @Override
    public void afterPropertiesSet() {
        if (enabled) requireReady();
    }

    public void requireReady() {
        requireCatalog(false);
    }

    public void requireWorkerReady() {
        requireCatalog(true);
    }

    private void requireCatalog(boolean workerOnly) {
        if (!schema.matches("[a-z_][a-z0-9_]{0,62}")) throw unavailable();
        try {
            Boolean trusted = jdbc.queryForObject("SELECT count(*)=1 AND coalesce(bool_and(NOT p.prosecdef AND p.prokind='f' AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof AND p.provolatile='v' AND p.proparallel='u' AND p.prolang=(SELECT oid FROM pg_language WHERE lanname='plpgsql') AND p.pronargs=0 AND p.prorettype='text'::regtype AND p.proconfig=ARRAY['search_path=pg_catalog']::text[] AND p.proowner=(SELECT relowner FROM pg_class WHERE oid=to_regclass(?)) AND md5(replace(p.prosrc,chr(13)||chr(10),chr(10))) IN (?,?) AND has_function_privilege(current_user,p.oid,'EXECUTE')),false) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname=? AND p.proname='kp_schema_problem'", Boolean.class, schema + ".knowledge_source", workerOnly ? workerHash : hash, workerHash, schema);
            if (!Boolean.TRUE.equals(trusted)) throw unavailable();
            String actualHash = jdbc.queryForObject("SELECT md5(replace(p.prosrc,chr(13)||chr(10),chr(10))) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname=? AND p.proname='kp_schema_problem'", String.class, schema);
            if (!actualHash.equals(hash) && !actualHash.equals(workerHash)) throw unavailable();
            // Do not execute a database function. Compare its authenticated pinned
            // contract through equivalent read-only catalog/privacy queries instead.
            PublicationCatalogReadiness.require(jdbc, schema, actualHash.equals(workerHash));
        } catch (org.springframework.dao.DataAccessException failure) {
            throw unavailable();
        }
    }

    private static PublicationException unavailable() {
        return new PublicationException(503, "publication_schema_not_ready");
    }
}
