package ctu.project.duricare.telemetry.iotlab.sample.repository;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import javax.sql.DataSource;

import jakarta.persistence.EntityManagerFactory;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.stereotype.Component;

import ctu.project.duricare.telemetry.iotlab.sample.config.SampleSettings;
import ctu.project.duricare.telemetry.iotlab.sample.exception.SampleFailure;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.service.IdempotentReadingWriter;

/** Owns an independent pool, deliberately NOT a DataSource/transaction-manager bean. */
@Component
public final class SampleResources implements DisposableBean {
    private final HikariDataSource pool;
    final JdbcTemplate jdbc;
    final JdbcTransactionManager manager;
    final String schema, database, role;
    final SampleLegacyProof proof;
    private final IdempotentReadingWriter writer;
    private final SourceSchemaCheck sourceCheck;
    @Autowired
    public SampleResources(SampleSettings settings, Environment env, SourceSchemaCheck primarySchema,
            EntityManagerFactory factory) {
        schema = primarySchema.schema();
        if (!settings.enabled()) {
            pool = null;
            jdbc = null;
            manager = null;
            database = null;
            role = null;
            proof = null;
            writer = null;
            sourceCheck = null;
            return;
        }
        HikariDataSource allocated = null;
        try {
            String url = required(env, "IOTLAB_SAMPLE_JDBC_URL"), user = required(env, "IOTLAB_SAMPLE_USERNAME"),
                    password = required(env, "IOTLAB_SAMPLE_PASSWORD"), ca = required(env, "IOTLAB_SAMPLE_SSLROOTCERT");
            URI uri = URI.create(url.substring(url.startsWith("jdbc:") ? 5 : 0));
            if (!url.startsWith("jdbc:postgresql://") || !"postgresql".equals(uri.getScheme()) || uri.getHost() == null
                    || uri.getUserInfo() != null || uri.getFragment() != null || uri.getPath() == null
                    || !uri.getPath().matches("/[A-Za-z_][A-Za-z0-9_]*")
                    || uri.getQuery() != null && !uri.getQuery().equals("prepareThreshold=0")) {
                throw new IllegalArgumentException();
            }
            role = "duricare_sample_runtime";
            database = uri.getPath().substring(1);
            if (!user.equals(role) && !user.matches(role + "\\.[a-z0-9]+")) {
                throw new IllegalArgumentException();
            }
            Path cert = Path.of(ca);
            if (!cert.isAbsolute() || !Files.isRegularFile(cert) || !Files.isReadable(cert)) {
                throw new IllegalArgumentException();
            }
            proof = SampleLegacyProof.load(Path.of(required(env, "IOTLAB_SAMPLE_SOURCE_PROOF")),
                    required(env, "IOTLAB_SAMPLE_SOURCE_PROOF_SHA256"), schema, database);
            var config = new HikariConfig();
            config.setJdbcUrl(url);
            config.setUsername(user);
            config.setPassword(password);
            config.setMaximumPoolSize(2);
            config.setMinimumIdle(0);
            config.setConnectionTimeout(5000);
            config.setValidationTimeout(2000);
            config.setInitializationFailTimeout(-1);
            config.setAutoCommit(true);
            config.setReadOnly(false);
            config.setSchema(schema);
            config.setPoolName("iotlab-sample-private");
            config.addDataSourceProperty("sslmode", "verify-full");
            config.addDataSourceProperty("sslrootcert", cert.toString());
            config.addDataSourceProperty("prepareThreshold", "0");
            config.addDataSourceProperty("connectTimeout", "5");
            config.addDataSourceProperty("socketTimeout", "10");
            allocated = new HikariDataSource(config);
            pool = allocated;
            jdbc = new JdbcTemplate(pool);
            manager = new JdbcTransactionManager(pool);
            sourceCheck = new SourceSchemaCheck(jdbc, factory);
            writer = new IdempotentReadingWriter(jdbc, sourceCheck, new SourceIdentityProperties(true, false));
        } catch (RuntimeException failure) {
            if (allocated != null) {
                allocated.close();
            }
            throw new IllegalStateException("ITS_SAMPLE_CONFIGURATION_INVALID");
        }
    }
    /** Local fixture seam is package-private; production always enforces verified TLS and exact role. */
    SampleResources(HikariDataSource pool, String schema, String database, String role, SampleLegacyProof proof,
            IdempotentReadingWriter writer, SourceSchemaCheck sourceCheck) {
        this.pool = pool;
        this.schema = schema;
        this.database = database;
        this.role = role;
        this.proof = proof;
        this.jdbc = new JdbcTemplate(pool);
        this.manager = new JdbcTransactionManager(pool);
        this.writer = writer;
        this.sourceCheck = sourceCheck;
    }
    private static String required(Environment e, String key) {
        String s = e.getProperty(key);
        if (s == null || s.isBlank() || s.indexOf('\0') >= 0) {
            throw new IllegalArgumentException();
        }
        return s;
    }
    DataSource dataSource() {
        requireEnabled();
        return pool;
    }
    IdempotentReadingWriter writer() {
        requireEnabled();
        return writer;
    }
    void requireEnabled() {
        if (pool == null) {
            throw new SampleFailure(503, "ITS_DISABLED");
        }
    }
    void verifyConnection() {
        var actual = jdbc.queryForMap(
                "SELECT current_database() AS database,current_user AS role,r.rolcanlogin AND NOT r.rolsuper AND NOT r.rolbypassrls AND NOT r.rolcreaterole AND NOT r.rolcreatedb AND NOT r.rolreplication AND NOT r.rolinherit AS safe,NOT EXISTS(SELECT 1 FROM pg_auth_members m WHERE m.member=r.oid) AS no_memberships FROM pg_roles r WHERE r.rolname=current_user");
        if (!database.equals(actual.get("database")) || !role.equals(actual.get("role"))
                || !Boolean.TRUE.equals(actual.get("safe")) || !Boolean.TRUE.equals(actual.get("no_memberships"))) {
            throw new SampleFailure(503, "ITS_RUNTIME_NOT_READY");
        }
    }
    void requireReady() {
        sourceCheck.requireExpanded();
        if (!sourceCheck.legacyUniquePresent()) {
            throw new SampleFailure(503, "ITS_SCHEMA_NOT_READY");
        }
        proof.requireReady(jdbc, schema);
        if (Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT has_schema_privilege(?,'CREATE') OR EXISTS(SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relowner=(current_user::regrole)::oid)",
                Boolean.class, schema, schema))) {
            throw new SampleFailure(503, "ITS_SCHEMA_NOT_READY");
        }
        for (String table : List.of("app_user", "zone", "sensor", "source_provider", "source_node", "source_stream",
                "source_assignment", "iotlab_stream_mapping", "iotlab_mapping_progress", "sensor_reading")) {
            String name = schema + "." + table;
            boolean locks = !Set.of("source_assignment", "iotlab_mapping_progress", "sensor_reading").contains(table);
            var bad = jdbc.queryForObject(
                    "SELECT NOT has_table_privilege(?,'SELECT') OR has_table_privilege(?,'DELETE,TRUNCATE,TRIGGER,REFERENCES') OR (has_table_privilege(?,'INSERT')<>?) OR EXISTS(SELECT 1 FROM pg_attribute a WHERE a.attrelid=?::regclass AND a.attnum>0 AND NOT a.attisdropped AND has_column_privilege(a.attrelid,a.attnum,'UPDATE')<>(? AND a.attname='id'))",
                    Boolean.class, name, name, name, table.equals("sensor_reading"), name, locks);
            if (!Boolean.FALSE.equals(bad)) {
                throw new SampleFailure(503, "ITS_SCHEMA_NOT_READY");
            }
        }
        Boolean unrelated = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relkind IN('r','p','v','m') AND c.relname NOT IN('app_user','zone','sensor','source_provider','source_node','source_stream','source_assignment','iotlab_stream_mapping','iotlab_mapping_progress','sensor_reading') AND has_table_privilege(c.oid,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,TRIGGER,REFERENCES'))",
                Boolean.class, schema);
        if (!Boolean.FALSE.equals(unrelated)) {
            throw new SampleFailure(503, "ITS_SCHEMA_NOT_READY");
        }
        for (String old : List.of("duricare_source_ops", "duricare_setup")) {
            if (Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT CASE WHEN to_regnamespace(?) IS NULL THEN false ELSE has_schema_privilege(?,'USAGE,CREATE') END",
                    Boolean.class, old, old))) {
                throw new SampleFailure(503, "ITS_SCHEMA_NOT_READY");
            }
        }
    }
    public boolean allocated() {
        return pool != null;
    }
    @Override
    public void destroy() {
        if (pool != null) {
            pool.close();
        }
    }
}
