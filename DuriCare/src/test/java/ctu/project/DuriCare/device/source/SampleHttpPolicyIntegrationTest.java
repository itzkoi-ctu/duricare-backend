package ctu.project.DuriCare.device.source;
import ctu.project.DuriCare.device.iotlab.sample.*;
import ctu.project.DuriCare.device.iotlab.IotLabProperties;
import org.junit.jupiter.api.*;
import static org.assertj.core.api.Assertions.*;
import java.util.*;

/** Inherits actual restricted-LOGIN parser/budget/fence/atomicity/recovery protocols. */
class SampleHttpPolicyIntegrationTest extends RuntimeRoleIntegrationTest {
    String pin(IotLabProperties p){try{var pair=new LinkedHashMap<String,String>();pair.put("IOTLAB_API_URL",p.getApiUrl());pair.put("IOTLAB_AUTH_URL",p.getAuthUrl());return HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(ZoneSourceCodec.JSON.writeValueAsBytes(pair)));}catch(Exception e){throw new AssertionError(e);}}
    SampleService production(boolean allow,String pin){return new SampleService(store,new SampleTransport(properties,new SampleTransportPolicy(allow,pin)),org.mockito.Mockito.mock(IdempotentReadingWriter.class),gate);}
    @Override @BeforeEach void reset(){super.reset();service=production(true,pin(properties));}
    @Override SampleService configured(SampleSettings flags,SourceIdentityProperties identity,IotLabProperties p){var st=new SampleStore(isolated,f.users,flags,identity,p,new ZoneSourceSettings(true),catalog);return new SampleService(st,new SampleTransport(p,new SampleTransportPolicy(true,pin(p))),org.mockito.Mockito.mock(IdempotentReadingWriter.class),gate);}
    void noAdmissionOrProvider(){for(String table:List.of("operation","item"))assertThat(f.root.queryForObject("SELECT count(*) FROM duricare_iotlab_sample."+table+" WHERE operation_id=?",Long.class,command.operationId())).isZero();assertThat(f.root.queryForObject("SELECT count(*) FROM duricare_iotlab_sample.active_slot WHERE operation_id=?",Long.class,command.operationId())).isZero();assertThat(authCalls).hasValue(0);assertThat(dataCalls).hasValue(0);}
    @Test void freshHttpDefaultDeniedBeforeAnyDurableAdmission(){service=production(false,pin(properties));String state=s.state();assertThatThrownBy(this::execute).extracting("code").isEqualTo("ITS_RUNTIME_NOT_READY");noAdmissionOrProvider();assertThat(s.state()).isEqualTo(state);}
    @Test void freshWrongPinDeniedWithoutSlotOrReceipt(){service=production(true,"0".repeat(64));assertThatThrownBy(this::execute).hasMessage("ITS_RUNTIME_NOT_READY");noAdmissionOrProvider();}
    @Test void existingReceiptReplaysAndReadsAfterPolicyDisabled(){execute();int http=authCalls.get()+dataCalls.get();service=production(false,"");assertThat(execute().status()).isEqualTo(200);assertThat(read()).containsEntry("outcome","EMPTY");assertThat(authCalls.get()+dataCalls.get()).isEqualTo(http);}
    @Test void wrongBodyConflictPrecedesBadTransportPolicy(){execute();service=production(false,"");var body=new TreeMap<>(command.body());body.put("reason","TEST changed");var changed=new SampleCodec.Command(command.operationId(),Collections.unmodifiableSortedMap(body));try(var actor=f.admin()){assertThatThrownBy(()->service.execute(changed)).hasMessage("ITS_OPERATION_BODY_CONFLICT");}assertThat(authCalls).hasValue(1);assertThat(dataCalls).hasValue(1);}
    @Test void actualProductionTransportInsertsWithExactPin(){String id="TEST-HTTP-PIN-"+UUID.randomUUID();page(id,"27 C");assertThat(execute().body()).containsEntry("outcome","COMPLETED_SAMPLE").containsEntry("httpReservations",2);assertThat(f.root.queryForObject("SELECT count(*) FROM "+f.app+".sensor_reading WHERE external_id=? AND source_stream_id=?",Long.class,id,route.stream())).isEqualTo(1);}
}
