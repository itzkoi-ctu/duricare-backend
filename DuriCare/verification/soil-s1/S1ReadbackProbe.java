import java.time.*; import java.net.*; import java.net.http.*; import java.nio.file.*; import java.util.*;
import org.springframework.boot.SpringApplication;
import ctu.project.DuriCare.DuriCareApplication;
import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.device.repository.*;
import tools.jackson.databind.ObjectMapper;

/** Re-read the final compiled DTO implementation against preserved real-feed TEST data. */
class S1ReadbackProbe {
 public static void main(String[] args) throws Exception {
  String db=System.getenv("IOTLAB_TEST_DB_URL");
  if(!"jdbc:postgresql://127.0.0.1:55432/duricare_iotlab_test".equals(db))throw new IllegalStateException("Separate test DB required");
  var app=new SpringApplication(DuriCareApplication.class);
  try(var c=app.run("--server.port=8088","--spring.profiles.active=local","--jwt.secret=","--jwt.allow-ephemeral-key=true",
   "--spring.datasource.url="+db,"--spring.datasource.username="+System.getenv("IOTLAB_TEST_DB_USERNAME"),
   "--spring.datasource.password="+System.getenv("IOTLAB_TEST_DB_PASSWORD"),"--spring.jpa.properties.hibernate.default_schema=public",
   "--iotlab.enabled=false","--iotlab.health-notify=false","--iotlab.run-log-prune-initial-delay-ms=86400000",
   "--agentic-alert.initial-delay-ms=86400000","--refresh-token-cleanup.initial-delay-ms=86400000","--admin.seed-enabled=false",
   "--knowledge.ingest-on-startup=false","--spring.ai.vectorstore.qdrant.initialize-schema=false",
   "--spring.security.user.password=TEST-unused","--mqtt.topic-filter=TEST-S1-LIVE/no-device")) {
   var json=c.getBean(ObjectMapper.class); var admin=c.getBean(UserRepository.class).findByEmail("s1-live-admin@example.invalid").orElseThrow();
   String token=c.getBean(JwtService.class).generateAccessToken(admin);var http=HttpClient.newHttpClient();
   long farm=c.getBean(org.springframework.jdbc.core.JdbcTemplate.class).queryForObject("select farm_id from public.zone where code='TEST-S1-LIVE'",Long.class);
   var r=http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:8088/api/overview?farmId="+farm)).header("Authorization","Bearer "+token).build(),HttpResponse.BodyHandlers.ofString());
   if(r.statusCode()!=200)throw new IllegalStateException("Overview failed");
   Path out=Path.of("verification/soil-s1");Files.writeString(out.resolve("overview.json"),json.writerWithDefaultPrettyPrinter().writeValueAsString(json.readTree(r.body())));
   var users=c.getBean(CurrentUserContext.class);
   try(var scope=users.withIdentity(new CurrentUserContext.Identity(admin.getEmail(),Role.ADMIN,null,false))) {
    Files.writeString(out.resolve("soil-tool.json"),json.writerWithDefaultPrettyPrinter().writeValueAsString(c.getBean(ctu.project.DuriCare.device.service.ISoilProfileService.class).getSoilProfile("TEST-S1-LIVE")));
   }
   var jdbc=c.getBean(org.springframework.jdbc.core.JdbcTemplate.class);
   var result=new LinkedHashMap<String,Object>();
   result.put("overviewHttp",r.statusCode());result.put("recordedAt",Instant.now());
   result.put("testSchemasRemaining",jdbc.queryForObject("select count(*) from pg_namespace where nspname like 'test_iotlab_%'",Long.class));
   result.put("alerts",jdbc.queryForObject("select count(*) from public.alert",Long.class));
   result.put("conversations",jdbc.queryForObject("select count(*) from public.agent_conversation",Long.class));
   result.put("markedFixtures",jdbc.queryForList("select code,name from public.zone"));
   Files.writeString(out.resolve("cleanup.json"),json.writerWithDefaultPrettyPrinter().writeValueAsString(result));
   var mqtt=c.getBean(org.eclipse.paho.client.mqttv3.MqttClient.class);if(mqtt.isConnected())mqtt.disconnect();mqtt.close();
   System.out.println("S1_FINAL_READBACK_HTTP=200 testSchemas="+result.get("testSchemasRemaining")+" alerts="+result.get("alerts"));
  }
 }
}
