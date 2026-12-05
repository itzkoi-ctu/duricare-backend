package ctu.project.duricare.telemetry.source;

import java.security.MessageDigest;
import java.util.Collections;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import ctu.project.duricare.telemetry.iotlab.config.IotLabProperties;
import ctu.project.duricare.telemetry.iotlab.sample.client.SampleTransport;
import ctu.project.duricare.telemetry.iotlab.sample.client.SampleTransportPolicy;
import ctu.project.duricare.telemetry.iotlab.sample.config.SampleSettings;
import ctu.project.duricare.telemetry.iotlab.sample.repository.SampleStore;
import ctu.project.duricare.telemetry.iotlab.sample.service.SampleCodec;
import ctu.project.duricare.telemetry.iotlab.sample.service.SampleService;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.config.ZoneSourceSettings;
import ctu.project.duricare.telemetry.source.service.IdempotentReadingWriter;
import ctu.project.duricare.telemetry.source.service.ZoneSourceCodec;
import ctu.project.duricare.telemetry.source.service.ZoneSourceCodecTestAccess;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Inherits actual restricted-LOGIN parser/budget/fence/atomicity/recovery protocols. */
class SampleHttpPolicyIntegrationTest extends RuntimeRoleIntegrationTest {
    String pin(IotLabProperties p) {
        try {
            var pair = new LinkedHashMap<String, String>();
            pair.put("IOTLAB_API_URL", p.getApiUrl());
            pair.put("IOTLAB_AUTH_URL", p.getAuthUrl());
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(ZoneSourceCodecTestAccess.JSON.writeValueAsBytes(pair)));
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
    SampleService production(boolean allow, String pin) {
        return new SampleService(store, new SampleTransport(properties, new SampleTransportPolicy(allow, pin)),
                Mockito.mock(IdempotentReadingWriter.class), gate);
    }
    @Override
    @BeforeEach
    void reset() {
        super.reset();
        service = production(true, pin(properties));
    }
    @Override
    SampleService configured(SampleSettings flags, SourceIdentityProperties identity, IotLabProperties p) {
        var st = new SampleStore(isolated, f.users, flags, identity, p, new ZoneSourceSettings(true), catalog);
        return new SampleService(st, new SampleTransport(p, new SampleTransportPolicy(true, pin(p))),
                Mockito.mock(IdempotentReadingWriter.class), gate);
    }
    void noAdmissionOrProvider() {
        for (String table : List.of("operation", "item")) {
            assertThat(f.root.queryForObject(
                    "SELECT count(*) FROM duricare_iotlab_sample." + table + " WHERE operation_id=?", Long.class,
                    command.operationId())).isZero();
        }
        assertThat(f.root.queryForObject("SELECT count(*) FROM duricare_iotlab_sample.active_slot WHERE operation_id=?",
                Long.class, command.operationId())).isZero();
        assertThat(authCalls).hasValue(0);
        assertThat(dataCalls).hasValue(0);
    }
    @Test
    void freshHttpDefaultDeniedBeforeAnyDurableAdmission() {
        service = production(false, pin(properties));
        String state = s.state();
        assertThatThrownBy(this::execute).extracting("code").isEqualTo("ITS_RUNTIME_NOT_READY");
        noAdmissionOrProvider();
        assertThat(s.state()).isEqualTo(state);
    }
    @Test
    void freshWrongPinDeniedWithoutSlotOrReceipt() {
        service = production(true, "0".repeat(64));
        assertThatThrownBy(this::execute).hasMessage("ITS_RUNTIME_NOT_READY");
        noAdmissionOrProvider();
    }
    @Test
    void existingReceiptReplaysAndReadsAfterPolicyDisabled() {
        execute();
        int http = authCalls.get() + dataCalls.get();
        service = production(false, "");
        assertThat(execute().status()).isEqualTo(200);
        assertThat(read()).containsEntry("outcome", "EMPTY");
        assertThat(authCalls.get() + dataCalls.get()).isEqualTo(http);
    }
    @Test
    void wrongBodyConflictPrecedesBadTransportPolicy() {
        execute();
        service = production(false, "");
        var body = new TreeMap<>(command.body());
        body.put("reason", "TEST changed");
        var changed = new SampleCodec.Command(command.operationId(), Collections.unmodifiableSortedMap(body));
        try (var actor = f.admin()) {
            assertThatThrownBy(() -> service.execute(changed)).hasMessage("ITS_OPERATION_BODY_CONFLICT");
        }
        assertThat(authCalls).hasValue(1);
        assertThat(dataCalls).hasValue(1);
    }
    @Test
    void actualProductionTransportInsertsWithExactPin() {
        String id = "TEST-HTTP-PIN-" + UUID.randomUUID();
        page(id, "27 C");
        assertThat(execute().body()).containsEntry("outcome", "COMPLETED_SAMPLE").containsEntry("httpReservations", 2);
        assertThat(f.root.queryForObject(
                "SELECT count(*) FROM " + f.app + ".sensor_reading WHERE external_id=? AND source_stream_id=?",
                Long.class, id, route.stream())).isEqualTo(1);
    }
}
