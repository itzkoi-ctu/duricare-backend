package ctu.project.duricare.farm.setup.repository;

import java.sql.SQLException;
import java.util.Set;
import java.util.function.Supplier;
import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import ctu.project.duricare.farm.setup.exception.FarmSetupFailure;

/** Uses the application's JPA transaction manager, never an independent JDBC transaction. */
@Component
public final class FarmSetupDatabase {
    public final JdbcTemplate jdbc;
    public final String appSchema;
    public final String receiptSchema;
    private final PlatformTransactionManager manager;
    @Autowired
    public FarmSetupDatabase(DataSource source, PlatformTransactionManager manager,
            @Value("${spring.jpa.properties.hibernate.default_schema:public}") String appSchema) {
        this(source, manager, appSchema, "duricare_setup");
    }
    public FarmSetupDatabase(DataSource source, PlatformTransactionManager manager, String appSchema,
            String receiptSchema) {
        if (!valid(appSchema) || !valid(receiptSchema)) {
            throw new IllegalArgumentException("FARM_SETUP_SCHEMA_INVALID");
        }
        this.jdbc = new JdbcTemplate(source);
        this.manager = manager;
        this.appSchema = appSchema;
        this.receiptSchema = receiptSchema;
    }
    private static boolean valid(String schema) {
        return schema != null && schema.matches("[a-z_][a-z0-9_]{0,62}");
    }
    public String receipts() {
        return receiptSchema + ".admin_setup_operation";
    }
    public String app(String table) {
        if (!Set.of("app_user", "farm").contains(table)) {
            throw new IllegalArgumentException("FARM_SETUP_TABLE_INVALID");
        }
        return appSchema + "." + table;
    }
    public <T> T transaction(boolean readOnly, Supplier<T> work) {
        var tx = new TransactionTemplate(manager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRED);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        tx.setReadOnly(readOnly);
        tx.setTimeout(10);
        try {
            return tx.execute(status -> {
                jdbc.execute("SET LOCAL lock_timeout='2s'");
                jdbc.execute("SET LOCAL statement_timeout='5s'");
                jdbc.execute("SET LOCAL idle_in_transaction_session_timeout='10s'");
                return work.get();
            });
        } catch (DataAccessException | TransactionException error) {
            for (Throwable c = error; c != null; c = c.getCause()) {
                if (c instanceof SQLException sql) {
                    if ("55P03".equals(sql.getSQLState())) {
                        throw new FarmSetupFailure(503, "FS_OPERATION_BUSY");
                    }
                    if (sql.getSQLState() != null
                            && Set.of("42P01", "42703", "42883", "3F000", "42501").contains(sql.getSQLState())) {
                        throw new FarmSetupFailure(503, "FS_SCHEMA_NOT_READY");
                    }
                    if ("23505".equals(sql.getSQLState()) && sql.getMessage() != null
                            && sql.getMessage().contains("uk_app_user_email")) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already exists");
                    }
                }
            }
            // Includes deferred JPA flush/commit failures. Never expose cause/body/SQL values.
            throw new FarmSetupFailure(503, "FS_STORE_UNAVAILABLE");
        }
    }
}
