package ctu.project.duricare.telemetry.source;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import jakarta.persistence.EntityManagerFactory;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;

import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.config.SourceIdentityStartup;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.service.IdempotentReadingWriter;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.filter;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.framework;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests the actual REQUIRES_NEW proxy and concurrent independent JDBC transactions.
 */
@IsolatedDatabaseTest
class SourceAcquisitionIntegrationTest extends SourceDatabaseFixture {
    @Test
    void representativeHistoryPlanUsesOrderedIndexAndDatabaseLimit() throws Exception {
        expand();
        sql("insert into sensor_reading(sensor_id,value,record_at) select 1,i,'2026-01-01Z'::timestamptz+i*interval '1 second' from generate_series(1,4000) i");
        sql("analyze sensor_reading");
        String plan = text(
                "explain (analyze,buffers,format json) select id,value,record_at from sensor_reading where sensor_id=1 order by record_at desc,id desc limit 3");
        assertThat(plan).contains("Limit", "ix_reading_sensor_time");
        assertThat(number(
                "select count(*) from (select id from sensor_reading where sensor_id=1 order by record_at desc,id desc limit 3) r"))
                .isEqualTo(3);
    }

    IdempotentReadingWriter writer(boolean scoped) {
        var ds = new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD"));
        var jdbc = new JdbcTemplate(ds);
        var emf = mock(EntityManagerFactory.class);
        when(emf.getProperties()).thenReturn(Map.of("hibernate.default_schema", schema));
        var target = new IdempotentReadingWriter(jdbc, new SourceSchemaCheck(jdbc, emf),
                new SourceIdentityProperties(true, scoped));
        var proxy = new ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(ds),
                new AnnotationTransactionAttributeSource()));
        return (IdempotentReadingWriter) proxy.getProxy();
    }

    IdempotentReadingWriter.Acquisition row(int stream, int assignment, int sensor, String key, double value) {
        return new IdempotentReadingWriter.Acquisition(stream, assignment, sensor, "IOTLAB", key, value,
                Instant.parse("2026-01-04T00:00:00Z"), Instant.parse("2026-01-05T00:00:00Z"),
                Instant.parse("2026-01-05T00:00:00Z"), UUID.randomUUID(), "PROVIDER_RESULT_TIME", "PROVIDER_AUTH", "C",
                null, null);
    }

    void switched() throws Exception {
        sql("update iotlab_stream_mapping set provider_id=1,source_stream_id=1 where id=1");
        sql("set duricare.iot004_switch_approved='approved'; set duricare.iot004_compatible_image='explicit-sql-identity-v1'");
        script("iot-004-switch.sql");
    }

    @Test
    void expansionWriterPersistsMetadataAndReplayReturnsOriginalId() throws Exception {
        expand();
        registry();
        var w = writer(false);
        var a = w.write(row(1, 1, 1, "TEST-event", 30));
        var b = w.write(row(1, 1, 1, "TEST-event", 30));
        assertThat(a.inserted()).isTrue();
        assertThat(b.inserted()).isFalse();
        assertThat(b.readingId()).isEqualTo(a.readingId());
        assertThat(number("select source_assignment_id from sensor_reading where id=" + a.readingId())).isOne();
    }

    @Test
    void collisionAcrossStreamsIsExplicitlyBlockedBeforeSwitch() throws Exception {
        expand();
        registry();
        var w = writer(false);
        w.write(row(1, 1, 1, "TEST-collision", 30));
        assertThatThrownBy(() -> w.write(row(2, 2, 2, "TEST-collision", 30)))
                .hasMessageContaining("LEGACY_SCOPE_COLLISION");
        assertThat(number("select count(*) from sensor_reading where external_id='TEST-collision'")).isOne();
    }

    @Test
    void independentProvidersWithSameIdsPersistOnceAfterDisposableSwitch() throws Exception {
        expand();
        registry();
        switched();
        var w = writer(true);
        var a = w.write(row(1, 1, 1, "TEST-90001", 30));
        var b = w.write(row(2, 2, 2, "TEST-90001", 40));
        assertThat(a.readingId()).isNotEqualTo(b.readingId());
        assertThat(w.write(row(2, 2, 2, "TEST-90001", 40)).inserted()).isFalse();
        assertThat(number("select count(*) from sensor_reading where external_id='TEST-90001'")).isEqualTo(2);
    }

    @Test
    void concurrentDuplicateSubmissionsCommitOneObservation() throws Exception {
        expand();
        registry();
        var w = writer(false);
        var pool = Executors.newFixedThreadPool(4);
        var gate = new CountDownLatch(1);
        try {
            var futures = new ArrayList<Future<IdempotentReadingWriter.Result>>();
            for (int i = 0; i < 4; i++) {
                futures.add(pool.submit(() -> {
                    gate.await();
                    return w.write(row(1, 1, 1, "TEST-concurrent", 30));
                }));
            }
            gate.countDown();
            var results = new ArrayList<IdempotentReadingWriter.Result>();
            for (var f : futures) {
                results.add(f.get(20, TimeUnit.SECONDS));
            }
            assertThat(results.stream().filter(IdempotentReadingWriter.Result::inserted).count()).isOne();
            assertThat(results.stream().map(IdempotentReadingWriter.Result::readingId).distinct().count()).isOne();
            assertThat(number("select count(*) from sensor_reading where external_id='TEST-concurrent'")).isOne();
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void contentConflictDoesNotOverwriteOriginal() throws Exception {
        expand();
        registry();
        var w = writer(false);
        w.write(row(1, 1, 1, "TEST-conflict", 30));
        assertThatThrownBy(() -> w.write(row(1, 1, 1, "TEST-conflict", 999)))
                .hasMessageContaining("IDENTITY_CONTENT_CONFLICT");
        assertThat(number("select value from sensor_reading where external_id='TEST-conflict'")).isEqualTo(30);
    }

    @Test
    void ambiguousHistoricalIdDoesNotBecomeAStreamOrDuplicate() throws Exception {
        expand();
        registry();
        assertThatThrownBy(() -> writer(false).write(row(1, 1, 1, "TEST-old", 28)))
                .hasMessageContaining("LEGACY_IDENTITY_AMBIGUOUS");
        assertThat(
                number("select count(*) from sensor_reading where external_id='TEST-old' and source_stream_id is null"))
                .isOne();
    }

    @Test
    void failedInsertRollsBackWithoutPoisoningNextTransaction() throws Exception {
        expand();
        registry();
        var w = writer(false);
        assertThatThrownBy(() -> w.write(row(1, 999, 1, "TEST-failed", 30))).isInstanceOf(RuntimeException.class);
        assertThat(w.write(row(1, 1, 1, "TEST-failed", 30)).inserted()).isTrue();
        assertThat(number("select count(*) from sensor_reading where external_id='TEST-failed'")).isOne();
    }

    @Test
    void oldReplayStaysInOriginalZoneAfterReassignment() throws Exception {
        expand();
        registry();
        var w = writer(false);
        var original = w.write(row(1, 1, 1, "TEST-before", 30));
        sql("update source_assignment set effective_to='2026-01-04Z' where id=1");
        sql("insert into source_assignment(id,source_stream_id,version,sensor_id,zone_id,farm_id,sensor_type,effective_from,created_by,reason,supersedes_id) values(3,1,2,2,2,2,'TEMPERATURE','2026-01-04Z',1,'TEST',1)");
        var replay = w.write(row(1, 3, 2, "TEST-before", 30));
        assertThat(replay.readingId()).isEqualTo(original.readingId());
        assertThat(number("select sensor_id from sensor_reading where id=" + original.readingId())).isOne();
        assertThat(w.write(row(1, 3, 2, "TEST-after", 30)).inserted()).isTrue();
    }

    @Test
    void staleMappingVersionCannotWrite() throws Exception {
        expand();
        registry();
        sql("update iotlab_stream_mapping set provider_id=1,source_stream_id=1 where id=1");
        var a = row(1, 1, 1, "TEST-stale-version", 30);
        var stale = new IdempotentReadingWriter.Acquisition(a.streamId(), a.assignmentId(), a.sensorId(), a.source(),
                a.externalId(), a.value(), a.recordAt(), a.receivedAt(), a.acceptedAt(), a.receiptId(), a.timeBasis(),
                a.assurance(), a.observedUnit(), 1L, 6L);
        assertThatThrownBy(() -> writer(false).write(stale)).hasMessageContaining("SOURCE_STALE_MAPPING");
        assertThat(number("select count(*) from sensor_reading where external_id='TEST-stale-version'")).isZero();
    }

    @Test
    void switchNeedsApprovalAndBlocksLegacyWriter() throws Exception {
        expand();
        registry();
        assertThatThrownBy(() -> script("iot-004-switch.sql")).hasMessageContaining("IOT004_SWITCH_APPROVAL");
        switched();
        assertThatThrownBy(() -> sql("insert into sensor_reading(sensor_id,value,record_at) values(1,1,now())"))
                .hasMessageContaining("SOURCE_LEGACY_WRITER_FORBIDDEN");
        assertThatThrownBy(() -> writer(false).write(row(1, 1, 1, "TEST-old-image", 30)))
                .hasMessageContaining("SOURCE_LEGACY_WRITER_FORBIDDEN");
    }

    @Test
    void rollbackRestoresLegacyOnlyWhenNoCollisionAndPreservesAllColumns() throws Exception {
        expand();
        registry();
        var before = originals();
        switched();
        sql("set duricare.iot004_rollback_approved='approved'");
        script("iot-004-rollback.sql");
        assertThat(originals()).isEqualTo(before);
        assertThat(number("select count(*) from source_stream")).isEqualTo(2);
        assertThat(writer(false).write(row(1, 1, 1, "TEST-restored", 30)).inserted()).isTrue();
    }

    @Test
    void rollbackWithLegitimateScopedCollisionsFailsWithoutDataLoss() throws Exception {
        expand();
        registry();
        switched();
        var w = writer(true);
        w.write(row(1, 1, 1, "TEST-legitimate", 30));
        w.write(row(2, 2, 2, "TEST-legitimate", 40));
        var before = originals();
        sql("set duricare.iot004_rollback_approved='approved'");
        assertThatThrownBy(() -> script("iot-004-rollback.sql"))
                .hasMessageContaining("IOT004_ROLLBACK_UNREPRESENTABLE");
        assertThat(originals()).isEqualTo(before);
        assertThat(number("select count(*) from sensor_reading where external_id='TEST-legitimate'")).isEqualTo(2);
    }

    @Test
    void expansionImageRejectsScopedActivationEvenWhenFlagSet() {
        var startup = new SourceIdentityStartup(new SourceIdentityProperties(true, true),
                mock(SourceSchemaCheck.class));
        assertThatThrownBy(startup::afterSingletonsInstantiated)
                .hasMessageContaining("REVIEWED_SQL_OWNED_HIBERNATE_IMAGE");
    }
}
