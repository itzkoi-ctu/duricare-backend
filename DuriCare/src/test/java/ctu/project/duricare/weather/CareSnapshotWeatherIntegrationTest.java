package ctu.project.duricare.weather;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.weather.service.CareAiWeatherAdapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Real low-privilege PostgreSQL, real summary adapter; no weather/model HTTP. */
@IsolatedDatabaseTest
class CareSnapshotWeatherIntegrationTest {
    @Test
    void readOnlyCareSnapshotCanReadWeatherWithoutPoisoningCaller() throws Exception {
        var h = new WeatherQueryIntegrationTest();
        h.setup();
        var tx = new TransactionTemplate(new JdbcTransactionManager(h.f.runtime));
        tx.setReadOnly(true);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        var adapter = new CareAiWeatherAdapter(h.service);
        try (var ignored = h.owner()) {
            var result = tx.execute(status -> {
                var summary = adapter.snapshot(h.location.farmId(), Instant.now());
                assertThat(summary.has("summary")).isTrue();
                assertThat(h.f.db.jdbc.queryForObject("SHOW transaction_read_only", String.class)).isEqualTo("on");
                assertThat(h.f.db.jdbc.queryForObject("SELECT 1", Integer.class)).isEqualTo(1);
                return summary;
            });
            assertThat(result).isNotNull();
        }
    }

    @Test
    void readOnlySummaryDoesNotInitializeMissingLocationOrWriteReceipts() throws Exception {
        var h = new WeatherQueryIntegrationTest();
        h.setup();
        long farm = h.f.farm();
        var tx = new TransactionTemplate(new JdbcTransactionManager(h.f.runtime));
        tx.setReadOnly(true);
        tx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        var adapter = new CareAiWeatherAdapter(h.service);
        try (var ignored = h.admin()) {
            tx.executeWithoutResult(status -> {
                assertThat(adapter.snapshot(farm, Instant.now()).has("summary")).isTrue();
                assertThat(adapter.snapshot(farm, Instant.now()).has("summary")).isTrue();
                assertThat(h.f.db.jdbc.queryForObject("SELECT count(*) FROM " + h.f.schema
                        + ".wx_location_version WHERE farm_id=?", Integer.class, farm)).isZero();
                assertThat(h.f.db.jdbc.queryForObject("SELECT count(*) FROM " + h.f.schema
                        + ".wx_evidence_receipt", Integer.class)).isZero();
                assertThat(h.f.db.jdbc.queryForObject("SELECT count(*) FROM " + h.f.schema
                        + ".wx_query_snapshot", Integer.class)).isZero();
            });
        }
    }

    @Test
    void readOnlySummaryStillRejectsForeignFarm() throws Exception {
        var h = new WeatherQueryIntegrationTest();
        h.setup();
        var tx = new TransactionTemplate(new JdbcTransactionManager(h.f.runtime));
        tx.setReadOnly(true);
        var adapter = new CareAiWeatherAdapter(h.service);
        try (var ignored = h.owner()) {
            assertThatThrownBy(() -> tx.execute(status -> adapter.snapshot(h.location.farmId() + 1, Instant.now())))
                    .isInstanceOf(ctu.project.duricare.identity.exception.ForbiddenException.class);
        }
    }

    @Test
    void readOnlySummaryStillChecksCurrentAccountEnabledState() throws Exception {
        var h = new WeatherQueryIntegrationTest();
        h.setup();
        h.f.db.jdbc.update("UPDATE " + h.f.schema + ".app_user SET enabled=false WHERE id=101");
        var tx = new TransactionTemplate(new JdbcTransactionManager(h.f.runtime));
        tx.setReadOnly(true);
        var adapter = new CareAiWeatherAdapter(h.service);
        try (var ignored = h.owner()) {
            assertThatThrownBy(() -> tx.execute(status -> adapter.snapshot(h.location.farmId(), Instant.now())))
                    .isInstanceOf(org.springframework.security.authentication.AuthenticationCredentialsNotFoundException.class);
        }
    }
}
