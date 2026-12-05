package ctu.project.duricare.knowledge.catalog.repository;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Savepoint;
import java.sql.Statement;
import java.util.function.Function;

import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

/** Keeps catalog deparsing independent of caller visibility without committing caller work. */
public final class PublicationCatalogContext {
    private PublicationCatalogContext() {
    }

    public static <T> T read(JdbcTemplate jdbc, Function<JdbcTemplate, T> action) {
        return jdbc.execute((ConnectionCallback<T>) connection -> {
            boolean ownTransaction = connection.getAutoCommit();
            if (ownTransaction) {
                connection.setAutoCommit(false);
            }
            Savepoint savepoint = ownTransaction ? null : connection.setSavepoint();
            Throwable failure = null;
            try {
                try (var statement = connection
                        .prepareStatement("SELECT pg_catalog.set_config('search_path','pg_catalog',true)")) {
                    DataSourceUtils.applyTimeout(statement, jdbc.getDataSource(), jdbc.getQueryTimeout());
                    statement.execute();
                }
                var scoped = new JdbcTemplate(new SingleConnectionDataSource(connection, true)) {
                    @Override
                    protected void applyStatementSettings(Statement statement) throws SQLException {
                        super.applyStatementSettings(statement);
                        // Spring binds the caller's deadline to the original datasource,
                        // not to this close-suppressed view of the same connection.
                        DataSourceUtils.applyTimeout(statement, jdbc.getDataSource(), jdbc.getQueryTimeout());
                    }
                };
                scoped.setQueryTimeout(jdbc.getQueryTimeout());
                scoped.setFetchSize(jdbc.getFetchSize());
                scoped.setMaxRows(jdbc.getMaxRows());
                return action.apply(scoped);
            } catch (SQLException | RuntimeException | Error problem) {
                failure = problem;
                throw problem;
            } finally {
                try {
                    if (ownTransaction) {
                        // The callback only reads metadata. Roll back its local GUC as well.
                        connection.rollback();
                        connection.setAutoCommit(true);
                    } else {
                        // Also clears a failed SQL statement without touching earlier caller writes.
                        connection.rollback(savepoint);
                        connection.releaseSavepoint(savepoint);
                    }
                } catch (SQLException cleanup) {
                    abort(connection, cleanup);
                    if (failure != null) {
                        failure.addSuppressed(cleanup);
                    } else {
                        throw cleanup;
                    }
                }
            }
        });
    }

    private static void abort(Connection connection, SQLException cleanup) {
        try {
            // Do not return a connection whose transaction/context could not be restored.
            connection.abort(Runnable::run);
        } catch (SQLException abortFailure) {
            cleanup.addSuppressed(abortFailure);
        }
    }
}
