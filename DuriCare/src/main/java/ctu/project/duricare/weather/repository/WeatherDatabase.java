package ctu.project.duricare.weather.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.function.Supplier;
import javax.sql.DataSource;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import ctu.project.duricare.weather.exception.WeatherFailure;

/** All identifiers are fixed/validated; external I/O is never inside these transactions. */
public final class WeatherDatabase {
    public final JdbcTemplate jdbc;
    public final String schema;
    private final TransactionTemplate transactions;
    public WeatherDatabase(DataSource dataSource, String schema) {
        this(dataSource, schema, new JdbcTransactionManager(dataSource));
    }

    /** Use the application manager so JPA callers retain the same transaction and receipt context. */
    /** Use the application manager so JPA callers retain the same transaction and receipt context. */
    public WeatherDatabase(DataSource dataSource, String schema, PlatformTransactionManager manager) {
        if (schema == null || !schema.matches("[a-z_][a-z0-9_]{0,62}")) {
            throw new WeatherFailure(503, "weather_schema_not_ready");
        }
        this.schema = schema;
        this.jdbc = new JdbcTemplate(dataSource);
        this.transactions = new TransactionTemplate(manager);
        transactions.setTimeout(15);
    }
    public String table(String name) {
        if (!name.matches("(?:wx_[a-z_]+|farm|app_user|zone|alert|agent_message|agent_conversation)")) {
            throw new IllegalArgumentException("Untrusted weather table");
        }
        return schema + "." + name;
    }
    public <T> T tx(Supplier<T> work) {
        return transactions.execute(status -> {
            jdbc.execute("SET LOCAL search_path=pg_catalog");
            jdbc.execute("SET LOCAL lock_timeout='2s'");
            jdbc.execute("SET LOCAL statement_timeout='2s'");
            return work.get();
        });
    }
    public void control() {
        if (jdbc.queryForObject(
                "SELECT count(*) FROM (SELECT id FROM " + table("wx_worker_slot") + " WHERE id=0 FOR UPDATE) s",
                Integer.class) != 1) {
            throw WeatherFailure.unavailable();
        }
    }
    public Instant now() {
        return jdbc.queryForObject("SELECT clock_timestamp()", Timestamp.class).toInstant();
    }
}
