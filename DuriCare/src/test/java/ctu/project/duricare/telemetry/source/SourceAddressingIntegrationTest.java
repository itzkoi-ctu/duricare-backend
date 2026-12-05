package ctu.project.duricare.telemetry.source;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@IsolatedDatabaseTest
class SourceAddressingIntegrationTest extends SourceDatabaseFixture {
    @Override
    void registry() throws Exception {
        super.registry();
        sql("select setval(pg_get_serial_sequence('source_stream','id'),(select max(id) from source_stream),true)");
    }

    void otherStations() throws Exception {
        sql("insert into source_node(id,provider_id,kind,external_id,created_at) values(3,1,'STATION','102',now()),(4,1,'STATION','103',now())");
    }

    @Test
    void sameProviderRawIdCannotAddressAnotherStationEvenWithForgedDerivedKey() throws Exception {
        expand();
        registry();
        otherStations();
        assertThatThrownBy(() -> sql(
                "insert into source_stream(provider_id,node_id,external_namespace,external_id,sensor_type,created_at,iotlab_raw_stream_id) values(1,3,'NODE:3','1001','TEMPERATURE',now(),null)"))
                .isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("23505"));
        assertThat(number("select count(*) from source_stream where external_id='1001'")).isEqualTo(2);
        assertThat(number("select count(distinct provider_id) from source_stream where external_id='1001'"))
                .isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(ints = {Connection.TRANSACTION_READ_COMMITTED, Connection.TRANSACTION_REPEATABLE_READ})
    void concurrentStationRegistrationCannotBypassDatabaseUniqueness(int isolation) throws Exception {
        expand();
        registry();
        otherStations();
        var start = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var first = pool.submit(() -> register(3, isolation, start));
            var second = pool.submit(() -> register(4, isolation, start));
            assertThat(List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("COMMITTED", "23505");
            assertThat(number("select count(*) from source_stream where provider_id=1 and external_id='2002'")).isOne();
        } finally {
            pool.shutdownNow();
        }
    }

    String register(int node, int isolation, CyclicBarrier start) throws Exception {
        try (var connection = TestDatabaseGuard.connection()) {
            connection.setTransactionIsolation(isolation);
            connection.setAutoCommit(false);
            try (var statement = connection.createStatement()) {
                statement.execute("select count(*) from " + schema + ".source_stream"); // Establish both snapshots before racing.
                start.await(10, TimeUnit.SECONDS);
                statement.execute("insert into " + schema
                        + ".source_stream(provider_id,node_id,external_namespace,external_id,sensor_type,created_at) values(1,"
                        + node + ",'NODE:" + node + "','2002','TEMPERATURE',now())");
                connection.commit();
                return "COMMITTED";
            } catch (SQLException rejected) {
                connection.rollback();
                return rejected.getSQLState();
            }
        }
    }

    @Test
    void independentMqttDeviceChannelsCanStillReuseMetricNames() throws Exception {
        expand();
        registry();
        sql("insert into source_provider(id,code,adapter_kind,config_ref,created_at) values(3,'TEST-MQTT','MQTT','TEST',now())");
        sql("insert into source_node(id,provider_id,kind,external_id,created_at) values(5,3,'DEVICE','TEST-device-A',now()),(6,3,'DEVICE','TEST-device-B',now())");
        sql("insert into source_stream(provider_id,node_id,external_namespace,external_id,sensor_type,created_at) values(3,5,'NODE:5','TEMPERATURE','TEMPERATURE',now()),(3,6,'NODE:6','TEMPERATURE','TEMPERATURE',now())");
        assertThat(number("select count(*) from source_stream where provider_id=3 and iotlab_raw_stream_id is null"))
                .isEqualTo(2);
    }

    @Test
    void ambiguousExistingRegistryStopsExpansionWithoutMergingIdentities() throws Exception {
        expand();
        registry();
        otherStations();
        sql("alter table source_stream drop constraint uq_iotlab_stream_address");
        sql("insert into source_stream(provider_id,node_id,external_namespace,external_id,sensor_type,created_at) values(1,3,'NODE:3','1001','TEMPERATURE',now())");
        var before = originals();
        assertThatThrownBy(this::expand).hasMessageContaining("IOT004_AMBIGUOUS_IOTLAB_STREAM_ADDRESS");
        assertThat(number("select count(*) from source_stream")).isEqualTo(3);
        assertThat(originals()).isEqualTo(before);
    }
}
