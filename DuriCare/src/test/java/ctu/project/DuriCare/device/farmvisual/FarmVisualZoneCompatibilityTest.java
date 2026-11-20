package ctu.project.DuriCare.device.farmvisual;
import ctu.project.DuriCare.auth.CurrentUserContext;
import ctu.project.DuriCare.device.dto.ZoneRequest;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.repository.*;
import ctu.project.DuriCare.device.service.ZoneService;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.mockito.Mockito.*;
import static org.assertj.core.api.Assertions.*;
class FarmVisualZoneCompatibilityTest {
 final ZoneRepository zones=mock(ZoneRepository.class);final FarmRepository farms=mock(FarmRepository.class);
 final TreeRepository trees=mock(TreeRepository.class);final SensorRepository sensors=mock(SensorRepository.class);final CurrentUserContext users=mock(CurrentUserContext.class);
 Zone setup(){var zone=Zone.builder().id(41L).code("ZONE-A").farm(Farm.builder().id(1L).name("TEST").build()).build();when(zones.findById(41L)).thenReturn(Optional.of(zone));return zone;}
 ZoneService service(boolean flag){return new ZoneService(zones,farms,trees,sensors,users,new FarmVisualSettings(flag));}
 @Test void enabledRenameRefusedBeforeMutation(){var z=setup();assertThatThrownBy(()->service(true).update(41L,new ZoneRequest(1L,"NEW","Name",1.0,"TEST",null,null))).hasMessage("FV_ZONE_CODE_CHANGE_REQUIRES_COORDINATION");assertThat(z.getCode()).isEqualTo("ZONE-A");verifyNoInteractions(farms,trees,sensors);}
 @Test void enabledTransferRefusedBeforeMutation(){var z=setup();assertThatThrownBy(()->service(true).update(41L,new ZoneRequest(2L,"ZONE-A","Name",1.0,"TEST",null,null))).hasMessage("FV_ZONE_TRANSFER_REQUIRES_COORDINATION");assertThat(z.getFarm().getId()).isEqualTo(1);verifyNoInteractions(farms,trees,sensors);}
 @Test void enabledSameCodeMetadataPreservesIdentity(){var z=setup();when(farms.findById(1L)).thenReturn(Optional.of(z.getFarm()));when(trees.findByZoneId(41L)).thenReturn(List.of());when(zones.save(z)).thenReturn(z);var out=service(true).update(41L,new ZoneRequest(1L,"ZONE-A","New name",2.3,"TEST",null,null));assertThat(out.id()).isEqualTo(41);assertThat(out.name()).isEqualTo("New name");verifyNoInteractions(sensors);}
 @Test void disabledFeatureLegacyRenameUnchanged(){var z=setup();when(farms.findById(1L)).thenReturn(Optional.of(z.getFarm()));when(trees.findByZoneId(41L)).thenReturn(List.of());when(zones.save(z)).thenReturn(z);var out=service(false).update(41L,new ZoneRequest(1L,"NEW","Name",1.0,"TEST",null,null));assertThat(out.code()).isEqualTo("NEW");}
}
