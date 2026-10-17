import java.time.*;
import java.net.*;
import java.net.http.*;
import java.nio.file.*;
import java.util.*;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ConfigurableApplicationContext;
import ctu.project.DuriCare.DuriCareApplication;
import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.device.entity.*;
import ctu.project.DuriCare.device.enums.SensorType;
import ctu.project.DuriCare.device.iotlab.*;
import ctu.project.DuriCare.device.repository.*;
import ctu.project.DuriCare.device.service.*;
import ctu.project.DuriCare.device.dto.ZoneRequest;
import tools.jackson.databind.ObjectMapper;

/** Real source feed, isolated local database, real HTTP/JPA/tool/LLM. No production deployment. */
class S1LiveProbe {
 static final Path OUT=Path.of("verification/soil-s1");
 static final String BASE="http://127.0.0.1:8088";
 static final String CODE="TEST-S1-LIVE";
 static final long[] STREAMS={96,97,99,100,101,102};
 static final SensorType[] TYPES={SensorType.SOIL_EC,SensorType.SOIL_PH,SensorType.SOIL_N,SensorType.SOIL_P,SensorType.SOIL_K,SensorType.BATTERY_VOLTAGE};
 static final long[] SENSOR_IDS={8,9,11,12,13,14};
 static final String[] UNITS={"µS/cm","NONE","mg/kg","mg/kg","mg/kg","V"};
 static final HttpClient HTTP=HttpClient.newHttpClient();
 static final List<Map<String,Object>> REQUESTS=new ArrayList<>();
 static ObjectMapper json;
 static String token;
 static HttpResponse<String> request(String method,String path,Object body) throws Exception {
  var b=HttpRequest.newBuilder(URI.create(BASE+path)).timeout(Duration.ofMinutes(5)).header("Authorization","Bearer "+token);
  if(body==null)b.method(method,HttpRequest.BodyPublishers.noBody());
  else b.header("Content-Type","application/json").method(method,HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
  var r=HTTP.send(b.build(),HttpResponse.BodyHandlers.ofString());
  REQUESTS.add(Map.of("method",method,"path",path,"status",r.statusCode()));
  System.out.println("S1_HTTP method="+method+" path="+path+" status="+r.statusCode());
  if(r.statusCode()>=400) throw new IllegalStateException("S1_HTTP_FAILURE "+path+" status="+r.statusCode());
  return r;
 }
 static void save(String name,Object value) throws Exception {
  Files.writeString(OUT.resolve(name),json.writerWithDefaultPrettyPrinter().writeValueAsString(value));
 }
 public static void main(String[] args) throws Exception {
  Files.createDirectories(OUT);
  String db=System.getenv("IOTLAB_TEST_DB_URL");
  if(db==null||!db.equals("jdbc:postgresql://127.0.0.1:55432/duricare_iotlab_test"))throw new IllegalStateException("Separate test database required");
  var app=new SpringApplication(DuriCareApplication.class);
  var config=new HashMap<String,Object>();
  config.put("spring.datasource.url",db); config.put("spring.datasource.username",System.getenv("IOTLAB_TEST_DB_USERNAME"));
  config.put("spring.datasource.password",System.getenv("IOTLAB_TEST_DB_PASSWORD"));
  app.setDefaultProperties(config);
  ConfigurableApplicationContext context=null;
  try {
   context=app.run("--server.port=8088","--spring.profiles.active=local","--jwt.secret=","--jwt.allow-ephemeral-key=true",
    "--spring.datasource.url="+db,"--spring.jpa.properties.hibernate.default_schema=public",
    "--spring.datasource.username="+System.getenv("IOTLAB_TEST_DB_USERNAME"),
    "--spring.datasource.password="+System.getenv("IOTLAB_TEST_DB_PASSWORD"),
    "--iotlab.enabled=true","--iotlab.poll-interval-ms=86400000","--iotlab.evaluate-alerts=false",
    "--iotlab.health-notify=false","--iotlab.run-log-prune-initial-delay-ms=86400000",
    "--agentic-alert.initial-delay-ms=86400000","--refresh-token-cleanup.initial-delay-ms=86400000",
    "--admin.seed-enabled=false","--knowledge.ingest-on-startup=false",
    "--spring.ai.vectorstore.qdrant.initialize-schema=false","--spring.security.user.password=TEST-unused",
    "--mqtt.topic-filter=TEST-S1-LIVE/no-device");
   json=context.getBean(ObjectMapper.class);
   var accounts=context.getBean(UserRepository.class);
   var admin=accounts.findByEmail("s1-live-admin@example.invalid").orElseGet(()->{
    var u=new User();u.setEmail("s1-live-admin@example.invalid");u.setRole(Role.ADMIN);u.setPasswordHash("TEST-not-a-login-hash");return accounts.saveAndFlush(u);
   });
   token=context.getBean(JwtService.class).generateAccessToken(admin);
   var users=context.getBean(CurrentUserContext.class);
   var farm=context.getBean(FarmRepository.class).saveAndFlush(Farm.builder().name("TEST-S1-LIVE").build());
   Long zoneId;
   try(var scope=users.withIdentity(new CurrentUserContext.Identity(admin.getEmail(),Role.ADMIN,null,false))) {
    zoneId=context.getBean(IZoneService.class).create(new ZoneRequest(farm.getId(),CODE,"TEST soil chemistry real IoT Lab feed",null,null,null,null)).id();
   }
   Instant from=IotLabTimeWindow.floor(Instant.now().minus(Duration.ofHours(1)));
   for(int i=0;i<STREAMS.length;i++) {
    var created=request("PUT","/api/admin/iotlab/mappings",Map.of("streamId",STREAMS[i],"stationId",23,
     "zoneId",zoneId,"sensorType",TYPES[i],"expectedSensorId",SENSOR_IDS[i],"expectedUnit",UNITS[i],"enabled",true));
    long id=json.readTree(created.body()).path("id").asLong();
    request("POST","/api/admin/iotlab/mappings/"+id+"/reset-progress",Map.of("from",from));
   }
   save("validation.json",json.readTree(request("POST","/api/admin/iotlab/mappings/validate",null).body()));
   var sync=json.readTree(request("POST","/api/admin/iotlab/sync",null).body()); save("sync.json",sync);
   if(!sync.path("outcome").asText().equals("COMPLETED")||sync.path("statistics").path("errors").asLong()!=0)
    throw new IllegalStateException("Sync did not complete cleanly");
   Instant to=IotLabTimeWindow.ceil(Instant.parse(sync.path("startedAt").asText()));
   var client=context.getBean(IotLabClient.class);
   var jdbc=context.getBean(org.springframework.jdbc.core.JdbcTemplate.class);
   var direct=new LinkedHashMap<String,Object>();
   for(int i=0;i<STREAMS.length;i++) {
    long stream=STREAMS[i];
    var page=client.fetchObservations(List.of(stream),from,to,1,0);
    long fetched=sync.path("statistics").path("perStream").path(Long.toString(stream)).path("fetched").asLong();
    var stored=jdbc.queryForList("select r.external_id,r.value,r.record_at,r.source,s.type,s.unit from public.sensor_reading r join public.sensor s on s.id=r.sensor_id where s.zone_id=? and s.type=? and r.record_at between ? and ? order by r.record_at desc,r.id desc",
      zoneId,TYPES[i].name(),java.sql.Timestamp.from(from),java.sql.Timestamp.from(to));
    if(fetched!=page.count()||stored.size()!=page.count())throw new IllegalStateException("Platform count mismatch stream="+stream);
    // Fetch all source IDs/results for this exact short window; compare every stored value/time.
    var all=client.fetchObservations(List.of(stream),from,to,90,0);
    if(all.count()>90)throw new IllegalStateException("Short live evidence needs pagination");
    for(var row:all.rows()) {
     var matching=stored.stream().filter(r->r.get("external_id").equals(row.id())).findFirst().orElseThrow();
     if(Double.compare(((Number)matching.get("value")).doubleValue(),ObservationResultParser.parse(row.result()).value())!=0)
      throw new IllegalStateException("Source value mismatch");
     if(!((java.sql.Timestamp)matching.get("record_at")).toInstant().equals(ObservationResultParser.timestamp(row.resultTime())))
      throw new IllegalStateException("Source timestamp mismatch");
    }
    direct.put(Long.toString(stream),Map.of("top1",page,"platformRows",all.rows(),"fetched",fetched,"database",stored,"matches",true));
    save("readings-"+stream+".json",json.readTree(request("GET","/api/zones/"+CODE+"/sensors/"+TYPES[i]+"/readings",null).body()));
    System.out.println("S1_RECONCILED stream="+stream+" count="+page.count()+" stored="+stored.size());
   }
   save("reconciliation.json",Map.of("database","Separate PostgreSQL Docker, port 55432; real IoT Lab source",
     "zoneCode",CODE,"from",from,"to",to,"streams",direct));
   save("status.json",json.readTree(request("GET","/api/admin/iotlab/status",null).body()));
   save("overview.json",json.readTree(request("GET","/api/overview?farmId="+farm.getId(),null).body()));
   try(var scope=users.withIdentity(new CurrentUserContext.Identity(admin.getEmail(),Role.ADMIN,null,false))) {
    save("soil-tool.json",context.getBean(ISoilProfileService.class).getSoilProfile(CODE));
   }
   var second=json.readTree(request("POST","/api/admin/iotlab/sync",null).body());save("sync-repeat.json",second);
   if(second.path("statistics").path("inserted").asLong()!=0)throw new IllegalStateException("Unexpected new rows during repeat");
   var answer=request("POST","/api/agent/ask",Map.of("zoneCode",CODE,"question",
     "Chỉ dùng getSoilProfile để đọc pH, EC, N, P, K của zone "+CODE+", nêu số đo, đơn vị, thời gian đo, số điểm và min/max/mean 7 ngày. Đây là yêu cầu đọc số liệu thô; không tư vấn phân bón, không gọi tool khác, không diễn giải thiếu/thừa."));
   save("answer.json",json.readTree(answer.body()));
   var answerJson=json.readTree(answer.body());
   if(!answerJson.path("toolsUsed").toString().contains("getSoilProfile"))throw new IllegalStateException("Actual answer did not invoke soil tool");
   if(answerJson.hasNonNull("conversationId"))request("DELETE","/api/agent/conversations/"+answerJson.path("conversationId").asText(),null);
   save("requests.json",REQUESTS);
   save("fixtures.json",Map.of("database","duricare_iotlab_test","farmId",farm.getId(),"zoneId",zoneId,"zoneCode",CODE,
     "markedTest",true,"source","Real IoT Lab; no synthetic readings","productionModified",false));
   System.out.println("S1_LIVE_EVIDENCE_COMPLETE");
  } finally {
   if(json!=null)save("requests.json",REQUESTS);
   if(context!=null) {
    try { var mqtt=context.getBean(org.eclipse.paho.client.mqttv3.MqttClient.class);if(mqtt.isConnected())mqtt.disconnect();mqtt.close(); }catch(Exception ignored){}
    context.close();
   }
  }
 }
}
