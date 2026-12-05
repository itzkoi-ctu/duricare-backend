package ctu.project.duricare.telemetry.source;

import java.util.Map;

import org.junit.jupiter.api.Test;

import ctu.project.duricare.farm.layout.config.FarmVisualSettings;
import ctu.project.duricare.identity.AuthTestSupport;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.telemetry.mqtt.service.MqttRoutingValidator;
import ctu.project.duricare.telemetry.source.config.SourceIdentityProperties;
import ctu.project.duricare.telemetry.source.repository.SourceDiscoveryRepository;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;
import ctu.project.duricare.telemetry.source.service.SourceDiscoveryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SourceDiscoveryUnitTest {
    @Test
    void disabledMetadataNeverTouchesSchemaOrStore() {
        var repo = mock(SourceDiscoveryRepository.class);
        var schema = mock(SourceSchemaCheck.class);
        var s = new SourceDiscoveryService(repo, AuthTestSupport.adminContext(), new FarmVisualSettings(true),
                new SourceIdentityProperties(false, false), schema, new MqttRoutingValidator("durian/+/sensors"));
        assertThatThrownBy(() -> s.providers(Map.of())).hasMessageContaining("SOURCE_METADATA_DISABLED");
        verifyNoInteractions(repo, schema);
    }
    @Test
    void disabledVisualNeverTouchesSchemaOrStore() {
        var repo = mock(SourceDiscoveryRepository.class);
        var schema = mock(SourceSchemaCheck.class);
        var s = new SourceDiscoveryService(repo, AuthTestSupport.adminContext(), new FarmVisualSettings(false),
                new SourceIdentityProperties(true, false), schema, new MqttRoutingValidator("durian/+/sensors"));
        assertThatThrownBy(() -> s.streams(Map.of())).hasMessageContaining("FV_DISABLED");
        verifyNoInteractions(repo, schema);
    }
    @Test
    void foreignRoleDeniedBeforeDisabledGate() {
        var users = mock(CurrentUserContext.class);
        when(users.getCurrentUser())
                .thenReturn(new CurrentUserContext.Identity("owner@test.invalid", Role.OWNER, 1L, false));
        var repo = mock(SourceDiscoveryRepository.class);
        var schema = mock(SourceSchemaCheck.class);
        var s = new SourceDiscoveryService(repo, users, new FarmVisualSettings(false),
                new SourceIdentityProperties(false, false), schema, new MqttRoutingValidator("durian/+/sensors"));
        assertThatThrownBy(() -> s.contract(Map.of())).isInstanceOf(ForbiddenException.class);
        verifyNoInteractions(repo, schema);
    }
    @Test
    void exactZoneFilterContractPreserved() {
        var repo = mock(SourceDiscoveryRepository.class);
        var schema = mock(SourceSchemaCheck.class);
        when(schema.schema()).thenReturn("public");
        var s = new SourceDiscoveryService(repo, AuthTestSupport.adminContext(), new FarmVisualSettings(true),
                new SourceIdentityProperties(true, false), schema, new MqttRoutingValidator("orchard/ZONE-A/metrics"));
        assertThat(s.contract(Map.of()).get("zoneFilter")).isEqualTo("ZONE-A");
        verifyNoInteractions(repo);
    }
}
