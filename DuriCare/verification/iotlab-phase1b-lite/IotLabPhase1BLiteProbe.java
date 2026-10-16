import java.time.*; import java.nio.file.*; import java.net.*; import java.net.http.*; import java.util.*;
import org.springframework.boot.SpringApplication;
import ctu.project.DuriCare.DuriCareApplication;
import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.device.iotlab.*;
import ctu.project.DuriCare.device.repository.*;
import ctu.project.DuriCare.agent.tool.*;
import tools.jackson.databind.ObjectMapper;

class IotLabPhase1BLiteProbe {
 static final Path OUT=Path.of("verification/iotlab-phase1b-lite");
 public static void main(String[] args) throws Exception {
  Files.createDirectories(OUT);
  try(var context=SpringApplication.run(DuriCareApplication.class,
   "--server.port=8087", "--iotlab.enabled=true", "--iotlab.poll-interval-ms=20000",
   "--iotlab.evaluate-alerts=true", "--iotlab.alert-max-age-minutes=60", "--alert.min-consecutive-readings=1",
   "--iotlab.health-notify=false", "--iotlab.health-check-interval-ms=86400000",
   "--iotlab.run-log-prune-initial-delay-ms=86400000", "--agentic-alert.initial-delay-ms=86400000",
   "--refresh-token-cleanup.initial-delay-ms=86400000", "--admin.seed-enabled=false",
   "--knowledge.ingest-on-startup=false", "--spring.ai.vectorstore.qdrant.initialize-schema=false",
   "--mqtt.topic-filter=TEST-phase1b-lite/no-device", "--spring.profiles.active=local",
   "--spring.security.user.password=TEST-unused-local-password")) {
   var json=context.getBean(ObjectMapper.class); var props=context.getBean(IotLabProperties.class);
   var poller=context.getBean(IotLabPoller.class); var history=context.getBean(IIotLabRunLogService.class);
   var admin=context.getBean(UserRepository.class).findAll().stream().filter(u->u.isEnabled()&&u.getRole()==Role.ADMIN).findFirst().orElseThrow();
   String token=context.getBean(JwtService.class).generateAccessToken(admin); var http=HttpClient.newHttpClient();
   var jdbc=context.getBean(org.springframework.jdbc.core.JdbcTemplate.class);
   var configured=context.getBean(IotLabStreamMappingRepository.class).findByEnabledTrueOrderByStreamIdAsc();
   var zoneIds=configured.stream().map(m->m.getZone().getId()).distinct().toList();
   var baseline=new LinkedHashMap<Long,List<Map<String,Object>>>();
   for(Long id:zoneIds) baseline.put(id,jdbc.queryForList("select id,type,severity,source,created_at,resolved from public.alert where zone_id=? order by id",id));
   Files.writeString(OUT.resolve("alerts-before.json"),json.writeValueAsString(baseline));
   Instant since=Instant.now();
   while(history.recentRuns().stream().noneMatch(r->r.trigger()==IotLabRunTrigger.SCHEDULED&&r.completedAt()!=null&&r.startedAt().isAfter(since))) {
    if(Duration.between(since,Instant.now()).toMinutes()>15) throw new IllegalStateException("Scheduled evidence timeout");
    Thread.sleep(3000);
   }
   while(poller.isRunning()) Thread.sleep(500);
   // Stop subsequent syncs while collecting one consistent snapshot; original flag restored in finally.

   var status=http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:8087/api/admin/iotlab/status")).header("Authorization","Bearer "+token).build(),HttpResponse.BodyHandlers.ofString());
   Files.writeString(OUT.resolve("status-after-scheduled.json"),status.body());
   props.setEnabled(false);
   var actual=new LinkedHashMap<String,Object>();
   for(var m:configured) {
    String code=m.getZone().getCode(); if(actual.containsKey(code)) continue;
    Long farmId=jdbc.queryForObject("select farm_id from public.zone where id=?",Long.class,m.getZone().getId());
    var overview=http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:8087/api/overview?farmId="+farmId+"&trendHours=24")).header("Authorization","Bearer "+token).timeout(Duration.ofMinutes(2)).build(),HttpResponse.BodyHandlers.ofString());
    Files.writeString(OUT.resolve("overview-farm-"+farmId+".json"),overview.body());
    try(var scope=context.getBean(CurrentUserContext.class).withIdentity(new CurrentUserContext.Identity(admin.getEmail(),Role.ADMIN,null,false))) {
     actual.put(code,context.getBean(SensorDataTool.class).getSensorData(code));
    }
    var question=Map.of("question","Chỉ đọc số đo cảm biến mới nhất của zone "+code+" bằng getSensorData, nêu giá trị và thời gian đo từng cảm biến; không tư vấn hoặc ước lượng.","zoneCode",code);
    var answer=http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:8087/api/agent/ask")).header("Authorization","Bearer "+token).header("Content-Type","application/json").timeout(Duration.ofMinutes(4)).POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(question))).build(),HttpResponse.BodyHandlers.ofString());
    Files.writeString(OUT.resolve("answer-zone-"+m.getZone().getId()+".json"),answer.body());
    var answerJson=json.readTree(answer.body());
    if(answerJson.hasNonNull("conversationId")) {
     var deleted=http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:8087/api/agent/conversations/"+answerJson.get("conversationId").asText())).header("Authorization","Bearer "+token).DELETE().build(),HttpResponse.BodyHandlers.ofString());
     System.out.println("PHASE1B_CONVERSATION_CLEANUP_HTTP="+deleted.statusCode());
    }
    System.out.println("PHASE1B_HTTP zoneId="+m.getZone().getId()+" overview="+overview.statusCode()+" ask="+answer.statusCode());
   }
   Files.writeString(OUT.resolve("sensor-data-tool-real.json"),json.writeValueAsString(actual));
   var evidence=new LinkedHashMap<String,Object>();
   evidence.put("latestReadings",jdbc.queryForList("select distinct on (r.sensor_id) r.id,r.sensor_id,s.zone_id,s.type,r.value,r.record_at,r.source from public.sensor_reading r join public.sensor s on s.id=r.sensor_id where s.zone_id in (select zone_id from public.iotlab_stream_mapping where enabled=true) order by r.sensor_id,r.record_at desc,r.id desc"));
   evidence.put("cadence",jdbc.queryForList("with gaps as (select m.stream_id,m.station_id,extract(epoch from (r.record_at-lag(r.record_at) over (partition by r.sensor_id order by r.record_at))) as seconds from public.sensor_reading r join public.sensor s on s.id=r.sensor_id join public.iotlab_stream_mapping m on m.zone_id=s.zone_id and m.sensor_type=s.type where r.source='IOTLAB' and r.record_at>=now()-interval '3 days') select stream_id,station_id,count(*) as gaps,percentile_cont(0.5) within group (order by seconds) as median_seconds,min(seconds) as min_seconds,max(seconds) as max_seconds from gaps where seconds>0 group by stream_id,station_id order by stream_id"));
   evidence.put("runtimeConfig",Map.of("overviewStaleMinutes",context.getEnvironment().getProperty("overview.stale-after-minutes"),"freshnessWarnMinutes",props.getFreshnessWarnMinutes(),"alertMaxAgeMinutes",props.getAlertMaxAgeMinutes(),"minConsecutiveReadings",context.getBean(ctu.project.DuriCare.device.alert.AlertProperties.class).getMinConsecutiveReadings(),"trendExpectedIntervalMinutes",context.getBean(ctu.project.DuriCare.device.analytics.MoistureTrendProperties.class).getExpectedIntervalMinutes(),"trendMinPoints",context.getBean(ctu.project.DuriCare.device.analytics.MoistureTrendProperties.class).getMinPoints(),"trendMinCoverage",context.getBean(ctu.project.DuriCare.device.analytics.MoistureTrendProperties.class).getMinCoverage()));
   var after=new LinkedHashMap<Long,List<Map<String,Object>>>(); for(Long id:zoneIds) after.put(id,jdbc.queryForList("select id,type,severity,source,created_at,resolved,message from public.alert where zone_id=? order by id",id)); evidence.put("alertsAfter",after);
   Files.writeString(OUT.resolve("database-real-evidence.json"),json.writerWithDefaultPrettyPrinter().writeValueAsString(evidence));
   props.setEvaluateAlerts(false); props.setEnabled(true);
   System.out.println("PHASE1B_LIVE_EVIDENCE_COMPLETE");
  }
 }
}

