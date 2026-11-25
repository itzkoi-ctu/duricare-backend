package ctu.project.DuriCare.device.source;

import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.enums.SensorType;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.transaction.support.TransactionTemplate;
import static org.assertj.core.api.Assertions.*;

/** Supplementary executable probe against the frozen Maven-compiled candidate.
 * Uses the same guarded disposable fixture; intentionally outside Maven inputs.
 * Fresh probe results are separate from JUnit totals. Never accepts a target URL.
 */
public final class ZoneSourceSupplementaryProbe {
    public static void main(String[] args)throws Exception {
        var f=new ZoneSourceIntegrationTest();var results=new ArrayList<Map<String,Object>>();
        try {
            f.fixture();
            registration(f);results.add(Map.of("name","registerNodeAndBothStreamShapesRecoverWithoutDuplicates","status","PASS"));
            String second="test-zs-probe-"+f.suffix+"@example.invalid";
            new TransactionTemplate(f.manager).executeWithoutResult(tx->{var u=new User();u.setEmail(second);u.setPasswordHash("TEST-no-provider");u.setRole(Role.ADMIN);f.em.persist(u);});
            for(boolean reverse:new boolean[]{false,true}) {
                race(f,second,reverse);
                results.add(Map.of("name",reverse?"newNewDistinctAdminsBFirst":"newNewDistinctAdminsAFirst","status","PASS"));
            }
            differentMetrics(f,second);results.add(Map.of("name","sameTopicDifferentSensorsCommitWithoutGlobalMutex","status","PASS"));
            Files.writeString(Path.of(args[0]),ZoneSourceCodec.JSON.writerWithDefaultPrettyPrinter().writeValueAsString(Map.of("status","PASS","scope","supplementary guarded disposable probes; not JUnit or live acceptance","appSchema",f.app,"privateSchema",f.privateSchema,"runtimeRole",f.role,"cases",results)));
        } finally {f.stopPool();}
    }
    @SuppressWarnings("unchecked") static void registration(ZoneSourceIntegrationTest f) {
        var t=f.target();
        try(var scope=f.admin()) {
            var node=ZoneSourceService.map("contractVersion","ZS-1","operationId",UUID.randomUUID().toString(),"kind","REGISTER_NODE","providerId",""+t.provider(),"nodeKind","DEVICE","externalId","TEST-probe-device","reason","TEST-probe");
            var nc=f.command(node);var nr=f.service.command(nc);
            String nodeId=(String)((Map<String,Object>)nr.receipt().get("after")).get("id");
            var stream=ZoneSourceService.map("contractVersion","ZS-1","operationId",UUID.randomUUID().toString(),"kind","REGISTER_STREAM","providerId",""+t.provider(),"nodeId",nodeId,"externalId","TEST-device-metric","sensorType","TEMPERATURE","reason","TEST-probe");
            var command=f.command(stream);var first=f.service.command(command);
            assertThat(first.replayed()).isFalse();assertThat(f.service.command(command).replayed()).isTrue();
            assertThat(f.service.operation(nc.operationId())).containsEntry("kind","REGISTER_NODE");
            stream.put("operationId",UUID.randomUUID().toString());var failed=f.command(stream);
            assertThatThrownBy(()->f.service.command(failed)).isInstanceOf(ZoneSourceFailure.class).extracting("code").isEqualTo("ZS_IDENTITY_CONFLICT");
            assertThatThrownBy(()->f.service.operation(failed.operationId())).isInstanceOf(ZoneSourceFailure.class).extracting("code").isEqualTo("ZS_OPERATION_NOT_FOUND");
            assertThat(f.service.operation(nc.operationId())).containsEntry("kind","REGISTER_NODE");
            var topic=ZoneSourceService.map("contractVersion","ZS-1","operationId",UUID.randomUUID().toString(),"kind","REGISTER_STREAM","providerId",""+t.provider(),"mqttTopic","durian/"+t.code()+"/sensors","externalId","TEST-topic-metric","sensorType","TEMPERATURE","reason","TEST-probe");
            var receipt=f.service.command(f.command(topic));long streamId=Long.parseLong((String)((Map<String,Object>)receipt.receipt().get("after")).get("id"));
            f.service.command(f.command(f.assign(t,streamId)));
            assertThat(f.reader.status(t.code(),Map.of()).toString()).contains("LEGACY_MQTT_COMPATIBLE");
        }
    }
    static void race(ZoneSourceIntegrationTest f,String secondAdmin,boolean reverse)throws Exception {
        var t=f.target();long other=f.second(t,true),winner=reverse?other:t.stream(),loser=reverse?t.stream():other;
        var firstCommand=f.command(f.assign(t,winner));var secondCommand=f.command(f.assign(t,loser));
        var held=new CountDownLatch(1);var release=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
        try {
            var first=pool.submit(()->{try(var scope=f.admin()){return new TransactionTemplate(f.manager).execute(tx->{var result=f.service.command(firstCommand);held.countDown();try{if(!release.await(1500,TimeUnit.MILLISECONDS))throw new IllegalStateException("PROBE_RELEASE_TIMEOUT");}catch(InterruptedException e){throw new IllegalStateException(e);}return result;});}});
            assertThat(held.await(5,TimeUnit.SECONDS)).isTrue();
            var second=pool.submit(()->{try(var scope=f.users.withIdentity(new CurrentUserContext.Identity(secondAdmin,Role.ADMIN,null,false))){try{f.service.command(secondCommand);return "UNEXPECTED_SUCCESS";}catch(ZoneSourceFailure e){return e.code();}}});
            f.awaitDatabaseLock(f.app+".sensor");assertThat(second.isDone()).isFalse();release.countDown();
            assertThat(first.get(5,TimeUnit.SECONDS).replayed()).isFalse();assertThat(second.get(5,TimeUnit.SECONDS)).isEqualTo("ZS_MQTT_CHANNEL_AMBIGUOUS");
            try(var scope=f.users.withIdentity(new CurrentUserContext.Identity(secondAdmin,Role.ADMIN,null,false))){assertThatThrownBy(()->f.service.operation(secondCommand.operationId())).isInstanceOf(ZoneSourceFailure.class).extracting("code").isEqualTo("ZS_OPERATION_NOT_FOUND");}
            assertThat(f.db.jdbc.queryForObject("SELECT count(*) FROM "+f.db.app("source_assignment")+" WHERE sensor_id=? AND effective_to IS NULL",Long.class,t.sensor())).isEqualTo(1);
        }finally{release.countDown();pool.shutdownNow();}
    }
    static void differentMetrics(ZoneSourceIntegrationTest f,String secondAdmin)throws Exception {
        var t=f.target();long[] ids=new TransactionTemplate(f.manager).execute(tx->{
            var sensor=new Sensor();sensor.setZone(f.em.find(Zone.class,t.zone()));sensor.setType(SensorType.HUMIDITY);sensor.setUnit("%");f.em.persist(sensor);
            var stream=new SourceStream();stream.setProviderId(t.provider());stream.setExternalNamespace("TOPIC:durian/"+t.code()+"/sensors");stream.setExternalId("TEST-probe-humidity");stream.setSensorType(SensorType.HUMIDITY);stream.setCreatedAt(f.clock.instant());f.em.persist(stream);f.em.flush();return new long[]{sensor.getId(),stream.getId()};});
        var humidity=f.assign(t,ids[1]);humidity.put("sensorId",""+ids[0]);humidity.put("expectedUnit","%");
        var held=new CountDownLatch(1);var release=new CountDownLatch(1);var pool=Executors.newFixedThreadPool(2);
        try {
            var first=pool.submit(()->{try(var scope=f.admin()){return new TransactionTemplate(f.manager).execute(tx->{var result=f.service.command(f.command(f.assign(t,t.stream())));held.countDown();try{if(!release.await(4,TimeUnit.SECONDS))throw new IllegalStateException("PROBE_RELEASE_TIMEOUT");}catch(InterruptedException e){throw new IllegalStateException(e);}return result;});}});
            assertThat(held.await(5,TimeUnit.SECONDS)).isTrue();
            var second=pool.submit(()->{try(var scope=f.users.withIdentity(new CurrentUserContext.Identity(secondAdmin,Role.ADMIN,null,false))){return f.service.command(f.command(humidity));}});
            // A different Sensor must commit while the first Sensor lock is still held.
            assertThat(second.get(2,TimeUnit.SECONDS).replayed()).isFalse();assertThat(first.isDone()).isFalse();release.countDown();assertThat(first.get(5,TimeUnit.SECONDS).replayed()).isFalse();
        }finally{release.countDown();pool.shutdownNow();}
    }
}
