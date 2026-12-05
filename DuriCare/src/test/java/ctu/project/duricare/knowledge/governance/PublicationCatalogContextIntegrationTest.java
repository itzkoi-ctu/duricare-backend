package ctu.project.duricare.knowledge.governance;

import java.sql.SQLException;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.StatementCallback;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.knowledge.catalog.repository.PublicationCatalogContext;
import ctu.project.duricare.knowledge.publication.exception.PublicationException;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@IsolatedDatabaseTest
class PublicationCatalogContextIntegrationTest {
    GovernanceMigrationTest fixture;
    HikariDataSource pool;
    JdbcTemplate jdbc;

    @BeforeEach
    void setup(TestInfo info) throws Exception {
        fixture = new GovernanceMigrationTest();
        fixture.fixture(info);
        fixture.migrate();
        fixture.run("knowledge-gov002.sql");
        fixture.run("knowledge-publication-foundation.sql");
        fixture.sql("CREATE TABLE " + fixture.schema + ".context_marker(id int primary key)");
        var config = new HikariConfig();
        config.setJdbcUrl(System.getenv("IOTLAB_TEST_DB_URL"));
        config.setUsername(System.getenv("IOTLAB_TEST_DB_USERNAME"));
        config.setPassword(System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        config.setMaximumPoolSize(1);
        config.setMinimumIdle(0);
        config.setConnectionInitSql("SET search_path TO " + fixture.schema + ",public");
        pool = new HikariDataSource(config);
        jdbc = new JdbcTemplate(pool);
    }

    @AfterEach
    void cleanup() throws Exception {
        if (pool != null) {
            pool.close();
        }
        if (fixture != null) {
            fixture.cleanup();
        }
    }

    PublicationSchema readiness() {
        return new PublicationSchema(jdbc, fixture.schema, false);
    }

    String path() {
        return jdbc.queryForObject("SELECT current_setting('search_path')", String.class);
    }

    TransactionTemplate transaction() {
        return new TransactionTemplate(new DataSourceTransactionManager(pool));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void exactVisibleFoundationOrWorkerCatalogPassesAndReusesRestoredPoolConnection(boolean worker) throws Exception {
        if (worker) {
            fixture.run("knowledge-publication-worker.sql");
        }
        String callerPath = path();
        int pid = jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class);
        String catalog = fixture.catalog(), rows = fixture.records();
        for (int i = 0; i < 3; i++) {
            if (worker) {
                readiness().requireWorkerReady();
            } else {
                readiness().requireReady();
            }
            assertThat(path()).isEqualTo(callerPath);
        }
        try (var connection = pool.getConnection()) {
            assertThat(connection.getAutoCommit()).isTrue();
        }
        assertThat(jdbc.queryForObject("SELECT pg_backend_pid()", Integer.class)).isEqualTo(pid);
        assertThat(fixture.catalog()).isEqualTo(catalog);
        assertThat(fixture.records()).isEqualTo(rows);
    }

    @Test
    void ownedContextRestoresAfterSqlFailureAndRetainsQuerySettings() {
        String callerPath = path();
        jdbc.setQueryTimeout(7);
        jdbc.setFetchSize(2);
        jdbc.setMaxRows(3);
        assertThatThrownBy(() -> PublicationCatalogContext.read(jdbc, scoped -> {
            assertThat(scoped.getQueryTimeout()).isEqualTo(7);
            assertThat(scoped.getFetchSize()).isEqualTo(2);
            assertThat(scoped.getMaxRows()).isEqualTo(3);
            assertThat(scoped.queryForObject("SELECT current_setting('search_path')", String.class))
                    .isEqualTo("pg_catalog");
            return scoped.queryForObject("SELECT 1/0", Integer.class);
        })).isInstanceOf(DataAccessException.class);
        assertThat(path()).isEqualTo(callerPath);
        assertThat(jdbc.queryForObject("SELECT 41+1", Integer.class)).isEqualTo(42);
    }

    @Test
    void ownedContextRejectsCatalogDriftAndRestoresConnection() throws Exception {
        String callerPath = path();
        fixture.sql("ALTER TABLE " + fixture.schema + ".knowledge_publication DISABLE TRIGGER kp_guard");
        assertThatThrownBy(() -> readiness().requireReady()).isInstanceOf(PublicationException.class)
                .hasMessageContaining("publication_schema_not_ready");
        assertThat(path()).isEqualTo(callerPath);
        assertThat(jdbc.queryForObject("SELECT 1", Integer.class)).isEqualTo(1);
    }

    @Test
    void callerTransactionKeepsEarlierWritesAndLocalPathAfterSuccessfulReadiness() {
        transaction().executeWithoutResult(status -> {
            jdbc.update("INSERT INTO " + fixture.schema + ".context_marker VALUES(1)");
            jdbc.execute("SET LOCAL search_path TO " + fixture.schema + ",public");
            String callerPath = path();
            readiness().requireReady();
            assertThat(path()).isEqualTo(callerPath);
            var connection = DataSourceUtils.getConnection(pool);
            try {
                assertThat(connection.getAutoCommit()).isFalse();
            } catch (SQLException failure) {
                throw new IllegalStateException(failure);
            } finally {
                DataSourceUtils.releaseConnection(connection, pool);
            }
            jdbc.update("INSERT INTO " + fixture.schema + ".context_marker VALUES(2)");
        });
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + fixture.schema + ".context_marker", Integer.class))
                .isEqualTo(2);
    }

    @Test
    void callerTransactionSurvivesCatalogSqlFailureWithoutLosingEarlierWrites() {
        transaction().executeWithoutResult(status -> {
            jdbc.update("INSERT INTO " + fixture.schema + ".context_marker VALUES(1)");
            String callerPath = path();
            assertThatThrownBy(() -> PublicationCatalogContext.read(jdbc,
                    scoped -> scoped.queryForObject("SELECT 1/0", Integer.class)))
                    .isInstanceOf(DataAccessException.class);
            assertThat(path()).isEqualTo(callerPath);
            jdbc.update("INSERT INTO " + fixture.schema + ".context_marker VALUES(2)");
        });
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + fixture.schema + ".context_marker", Integer.class))
                .isEqualTo(2);
    }

    @Test
    void callerTransactionSurvivesCatalogRejectionAndKeepsItsSavepoint() {
        transaction().executeWithoutResult(status -> {
            jdbc.update("INSERT INTO " + fixture.schema + ".context_marker VALUES(1)");
            var connection = DataSourceUtils.getConnection(pool);
            try {
                var callerSavepoint = connection.setSavepoint("caller_marker");
                jdbc.update("INSERT INTO " + fixture.schema + ".context_marker VALUES(2)");
                String callerPath = path();
                assertThatThrownBy(() -> PublicationCatalogContext.read(jdbc, scoped -> {
                    throw new PublicationException(503, "publication_schema_not_ready");
                })).isInstanceOf(PublicationException.class);
                assertThat(path()).isEqualTo(callerPath);
                connection.rollback(callerSavepoint);
                connection.releaseSavepoint(callerSavepoint);
            } catch (SQLException failure) {
                throw new IllegalStateException(failure);
            } finally {
                DataSourceUtils.releaseConnection(connection, pool);
            }
        });
        assertThat(jdbc.queryForObject("SELECT count(*) FROM " + fixture.schema + ".context_marker", Integer.class))
                .isEqualTo(1);
    }

    @Test
    void callerReadOnlyTransactionRetainsItsContext() {
        var transaction = transaction();
        transaction.setReadOnly(true);
        transaction.executeWithoutResult(status -> {
            String callerPath = path();
            readiness().requireReady();
            assertThat(path()).isEqualTo(callerPath);
            assertThat(jdbc.queryForObject("SHOW transaction_read_only", String.class)).isEqualTo("on");
        });
    }

    @Test
    void scopedStatementsKeepTheCallerTransactionTimeout() {
        var transaction = transaction();
        transaction.setTimeout(5);
        jdbc.setQueryTimeout(20);
        transaction.executeWithoutResult(status -> {
            String callerPath = path();
            Integer timeout = PublicationCatalogContext.read(jdbc,
                    scoped -> scoped.execute((StatementCallback<Integer>) statement -> statement.getQueryTimeout()));
            assertThat(timeout).isBetween(1, 5);
            assertThat(path()).isEqualTo(callerPath);
        });
    }
}
