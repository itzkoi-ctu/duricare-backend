import java.time.*;
import java.nio.file.*;
import java.net.*;
import java.net.http.*;
import java.util.*;
import org.springframework.boot.SpringApplication;
import ctu.project.DuriCare.DuriCareApplication;
import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.device.iotlab.*;
import tools.jackson.databind.ObjectMapper;

class IotLabOperationalProbe {
 public static void main(String[] args) throws Exception {
  Path out=Path.of("verification/iotlab-phase1a1-prime"); Files.createDirectories(out);
  try(var context=SpringApplication.run(DuriCareApplication.class,
   "--server.port=8087", "--iotlab.enabled=true", "--iotlab.poll-interval-ms=20000",
   "--iotlab.health-notify=false", "--iotlab.health-check-interval-ms=86400000",
   "--iotlab.run-log-prune-initial-delay-ms=86400000", "--agentic-alert.initial-delay-ms=86400000",
   "--refresh-token-cleanup.initial-delay-ms=86400000", "--admin.seed-enabled=false",
   "--knowledge.ingest-on-startup=false", "--spring.ai.vectorstore.qdrant.initialize-schema=false",
   "--mqtt.topic-filter=TEST-phase1a1-prime/no-device", "--spring.profiles.active=local",
   "--logging.level.org.hibernate.orm.connections.pooling=WARN")) {
   var json=context.getBean(ObjectMapper.class);
   var props=context.getBean(IotLabProperties.class);
   var poller=context.getBean(IotLabPoller.class);
   var history=context.getBean(IIotLabRunLogService.class);
   var admin=context.getBean(UserRepository.class).findAll().stream().filter(u->u.isEnabled()&&u.getRole()==Role.ADMIN).findFirst().orElseThrow();
   String token=context.getBean(JwtService.class).generateAccessToken(admin);
   var http=HttpClient.newHttpClient();
   Instant since=Instant.now();
   while (history.recentRuns().stream().filter(r->r.trigger()==IotLabRunTrigger.SCHEDULED&&r.completedAt()!=null&&r.startedAt().isAfter(since)).count()<3) {
    if(Duration.between(since,Instant.now()).toMinutes()>12) throw new IllegalStateException("Scheduled evidence timeout");
    Thread.sleep(3000);
   }
   while(poller.isRunning()) Thread.sleep(500);
   var status=http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:8087/api/admin/iotlab/status")).header("Authorization","Bearer "+token).build(),HttpResponse.BodyHandlers.ofString());
   Files.writeString(out.resolve("status-three-scheduled.json"),status.body());
   var manual=http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:8087/api/admin/iotlab/sync?days=1")).timeout(Duration.ofMinutes(10)).header("Authorization","Bearer "+token).POST(HttpRequest.BodyPublishers.noBody()).build(),HttpResponse.BodyHandlers.ofString());
   Files.writeString(out.resolve("manual-24h.json"),manual.body());
   System.out.println("OPERATIONAL_MANUAL_HTTP="+manual.statusCode()+" body="+manual.body());
   if(manual.statusCode()!=200) throw new IllegalStateException("Manual run not accepted");
   var after=http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:8087/api/admin/iotlab/status")).header("Authorization","Bearer "+token).build(),HttpResponse.BodyHandlers.ofString());
   Files.writeString(out.resolve("status-after-manual.json"),after.body());
   var health=context.getBean(IIotLabHealthService.class);
   try {
    props.setFreshnessWarnMinutes(1); props.setHealthNotify(true);
    health.check(); health.check();
    Files.writeString(out.resolve("health-stale-state.json"),json.writeValueAsString(context.getBean(IotLabHealthNotificationRepository.class).findAll()));
    props.setFreshnessWarnMinutes(120);
    health.check(); health.check();
    Files.writeString(out.resolve("health-recovery-state.json"),json.writeValueAsString(context.getBean(IotLabHealthNotificationRepository.class).findAll()));
   } finally { props.setFreshnessWarnMinutes(120); props.setHealthNotify(false); }
   System.out.println("OPERATIONAL_EVIDENCE_COMPLETE");
  }
 }
}
