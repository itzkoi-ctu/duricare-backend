import java.time.*; import java.nio.file.*; import java.util.*;
import org.springframework.boot.SpringApplication;
import ctu.project.DuriCare.DuriCareApplication;
import ctu.project.DuriCare.auth.*;
import org.eclipse.paho.client.mqttv3.MqttClient;
import tools.jackson.databind.ObjectMapper;
class ReadingDisplayProbe {
 static final Path OUT=Path.of("verification/reading-display");
 static final List<String> REQUESTS=new ArrayList<>();
 static void curl(String path,String file,String token) throws Exception {
  var process=new ProcessBuilder("curl.exe","--silent","--show-error","--fail-with-body","--max-time","120","--header","@-","--output",OUT.resolve(file).toString(),"--write-out","%{http_code}","http://127.0.0.1:8087"+path).start();
  process.getOutputStream().write(("Authorization: Bearer "+token+"\n").getBytes(java.nio.charset.StandardCharsets.UTF_8)); process.getOutputStream().close();
  String code=new String(process.getInputStream().readAllBytes(),java.nio.charset.StandardCharsets.UTF_8);
  int exit=process.waitFor(); REQUESTS.add("curl --header 'Authorization: Bearer <redacted>' 'http://127.0.0.1:8087"+path+"'\nHTTP "+code+"; output="+file);
  if(exit!=0||!code.equals("200")) throw new IllegalStateException("HTTP verification failed code="+code);
 }
 public static void main(String[] args) throws Exception {
  Files.createDirectories(OUT);
  var context=SpringApplication.run(DuriCareApplication.class,"--server.port=8087","--spring.profiles.active=local","--spring.security.user.password=TEST-unused-local-password","--spring.jpa.hibernate.ddl-auto=validate","--iotlab.enabled=false","--iotlab.evaluate-alerts=false","--iotlab.health-notify=false","--agentic-alert.initial-delay-ms=86400000","--refresh-token-cleanup.initial-delay-ms=86400000","--iotlab.run-log-prune-initial-delay-ms=86400000","--admin.seed-enabled=false","--knowledge.ingest-on-startup=false","--spring.ai.vectorstore.qdrant.initialize-schema=false","--mqtt.topic-filter=TEST-reading-display/no-device");
  try {
   var json=context.getBean(ObjectMapper.class); var jdbc=context.getBean(org.springframework.jdbc.core.JdbcTemplate.class);
   var admin=context.getBean(UserRepository.class).findAll().stream().filter(u->u.isEnabled()&&u.getRole()==Role.ADMIN).findFirst().orElseThrow();
   String token=context.getBean(JwtService.class).generateAccessToken(admin);
   var evidence=new LinkedHashMap<String,Object>();
   var lab=jdbc.queryForMap("select id,code,farm_id from public.zone where code='TESTTH'");
   var mqtt=jdbc.queryForList("select distinct z.id,z.code,z.farm_id from public.zone z join public.sensor s on s.zone_id=z.id join public.sensor_reading r on r.sensor_id=s.id where (r.source is null or r.source='MQTT') and not exists(select 1 from public.iotlab_stream_mapping m where m.zone_id=z.id) order by z.id");
   var chosen=mqtt.stream().filter(z->!z.get("code").toString().startsWith("TEST")).findFirst().orElseGet(()->mqtt.stream().findFirst().orElseThrow());
   for(var pair:Map.of("iotlab",lab,"mqtt",chosen).entrySet()) {
    String label=pair.getKey(); var zone=pair.getValue(); String code=zone.get("code").toString();
    curl("/api/overview?farmId="+zone.get("farm_id"),label+"-overview.json",token);
    var latest=jdbc.queryForMap("select r.id,r.value,r.record_at,r.source,s.type from public.sensor_reading r join public.sensor s on s.id=r.sensor_id where s.zone_id=? order by r.record_at desc,r.id desc limit 1",zone.get("id"));
    Instant at=((java.sql.Timestamp)latest.get("record_at")).toInstant();
    curl("/api/zones/"+code+"/sensors/"+latest.get("type")+"/readings?from="+at.minusSeconds(3600)+"&to="+at,label+"-readings.json",token);
    var cadence=jdbc.queryForList("select m.id,m.stream_id,m.enabled,p.observed_cadence_millis from public.iotlab_stream_mapping m left join public.iotlab_mapping_progress p on p.mapping_id=m.id where m.zone_id=? order by m.id",zone.get("id"));
    var data=new LinkedHashMap<String,Object>(); data.put("zone",zone); data.put("latestHistoryPoint",latest); data.put("mappingCadences",cadence);
    data.put("latestMetrics",jdbc.queryForList("select distinct on(s.id) s.id as sensor_id,s.type,r.value,r.record_at,r.source from public.sensor s join public.sensor_reading r on r.sensor_id=s.id where s.zone_id=? order by s.id,r.record_at desc,r.id desc",zone.get("id")));
    evidence.put(label,data);
   }
   Files.writeString(OUT.resolve("database-evidence.json"),json.writerWithDefaultPrettyPrinter().writeValueAsString(evidence));
   System.out.println("READING_DISPLAY_CURL_EVIDENCE_COMPLETE");
  } finally {
   Files.writeString(OUT.resolve("curl-requests.txt"),String.join("\n\n",REQUESTS));
   try { var mqtt=context.getBean(MqttClient.class); if(mqtt.isConnected()) mqtt.disconnect(); mqtt.close(); } catch(Exception ignored) {}
   context.close();
  }
 }
}
