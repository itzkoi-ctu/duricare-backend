import java.nio.file.*; import java.net.*; import java.net.http.*; import java.time.*; import java.util.*;
import org.springframework.boot.SpringApplication; import ctu.project.DuriCare.DuriCareApplication; import ctu.project.DuriCare.auth.*; import tools.jackson.databind.ObjectMapper;
class IotLabPhase1BFallbackProbe {
 public static void main(String[] args) throws Exception {
  try(var context=SpringApplication.run(DuriCareApplication.class,"--server.port=8087","--spring.profiles.active=local","--spring.security.user.password=TEST-unused-local-password","--iotlab.enabled=false","--iotlab.evaluate-alerts=false","--iotlab.health-notify=false","--agent.force-gemini-429=true","--agentic-alert.initial-delay-ms=86400000","--refresh-token-cleanup.initial-delay-ms=86400000","--iotlab.run-log-prune-initial-delay-ms=86400000","--admin.seed-enabled=false","--knowledge.ingest-on-startup=false","--spring.ai.vectorstore.qdrant.initialize-schema=false","--mqtt.topic-filter=TEST-phase1b-lite/fallback-no-device")) {
   var json=context.getBean(ObjectMapper.class); var http=HttpClient.newHttpClient();
   var admin=context.getBean(UserRepository.class).findAll().stream().filter(u->u.isEnabled()&&u.getRole()==Role.ADMIN).findFirst().orElseThrow();
   String token=context.getBean(JwtService.class).generateAccessToken(admin);
   var request=Map.of("question","Chỉ đọc số đo cảm biến mới nhất của zone TESTTH bằng getSensorData, nêu giá trị và thời gian đo từng cảm biến; không tư vấn hoặc ước lượng.","zoneCode","TESTTH");
   var answer=http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:8087/api/agent/ask")).header("Authorization","Bearer "+token).header("Content-Type","application/json").timeout(Duration.ofMinutes(4)).POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(request))).build(),HttpResponse.BodyHandlers.ofString());
   Files.writeString(Path.of("verification/iotlab-phase1b-lite/answer-fallback-429-zone-9.json"),answer.body());
   System.out.println("PHASE1B_FALLBACK_ASK_HTTP="+answer.statusCode());
   var result=json.readTree(answer.body()); if(result.hasNonNull("conversationId")) {
    var cleanup=http.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:8087/api/agent/conversations/"+result.get("conversationId").asText())).header("Authorization","Bearer "+token).DELETE().build(),HttpResponse.BodyHandlers.ofString());
    System.out.println("PHASE1B_FALLBACK_CONVERSATION_CLEANUP_HTTP="+cleanup.statusCode());
   }
  }
 }
}
