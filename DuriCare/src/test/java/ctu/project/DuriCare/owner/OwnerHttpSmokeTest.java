package ctu.project.DuriCare.owner;

import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.device.entity.Farm;
import ctu.project.DuriCare.device.repository.FarmRepository;
import ctu.project.DuriCare.testing.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.security.crypto.password.PasswordEncoder;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.JsonNode;
import java.net.URI;
import java.net.http.*;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties={
        "server.address=127.0.0.1","spring.profiles.active=local","jwt.allow-ephemeral-key=true",
        "admin.seed-enabled=false","knowledge.ingest-on-startup=false","knowledge.governance.enabled=false",
        "knowledge.publication.api-enabled=false","knowledge.publication.worker-enabled=false",
        "knowledge.publication.activation-enabled=false","knowledge.governed-retrieval.enabled=false",
        "knowledge.import.enabled=false","iotlab.enabled=false","agentic-alert.enabled=false",
        "agentic-alert.initial-delay-ms=86400000","refresh-token-cleanup.initial-delay-ms=86400000",
        "iotlab.run-log-prune-initial-delay-ms=86400000","spring.ai.vectorstore.qdrant.initialize-schema=false",
        "spring.security.user.password=TEST-unused","cors.allowed-origins=http://localhost:5199"})
@IsolatedDatabaseTest @DirtiesContext(classMode=DirtiesContext.ClassMode.AFTER_CLASS)
class OwnerHttpSmokeTest {
    static final String SCHEMA="test_knowledge_"+UUID.randomUUID().toString().replace("-","");
    static final JsonMapper JSON=JsonMapper.builder().build();
    static final List<Map<String,Object>> RECEIPTS=new ArrayList<>();
    static final String PASSWORD="TEST-owner-http-password-123";
    @DynamicPropertySource static void database(DynamicPropertyRegistry p) throws Exception {
        try(var c=TestDatabaseGuard.connection();var s=c.createStatement()){s.execute("create schema "+SCHEMA);}
        HistoricalJpaFixture.model(SCHEMA,true);
        p.add("spring.jpa.properties.hibernate.default_schema",()->SCHEMA);
        p.add("spring.jpa.hibernate.ddl-auto",()->"validate");
    }
    @LocalServerPort int port;
    @Autowired UserRepository users;
    @Autowired FarmRepository farms;
    @Autowired PasswordEncoder passwords;
    @MockitoBean(name="mqttClient") org.eclipse.paho.client.mqttv3.MqttClient mqtt;
    @MockitoBean ctu.project.DuriCare.notification.NotificationSender notifications;
    @MockitoBean ctu.project.DuriCare.agent.service.AgentChatService chat;
    @MockitoBean ctu.project.DuriCare.device.service.WeatherService weather;
    @MockitoBean org.springframework.ai.vectorstore.VectorStore vectors;
    @MockitoBean io.qdrant.client.QdrantClient qdrant;
    final HttpClient http=HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

    JsonNode call(String method,String path,Object body,String token,int expected) throws Exception {
        var b=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+port+path)).timeout(Duration.ofSeconds(20));
        if(token!=null)b.header("Authorization","Bearer "+token);
        if(body!=null)b.header("Content-Type","application/json");
        var response=http.send(b.method(method,body==null?HttpRequest.BodyPublishers.noBody():HttpRequest.BodyPublishers.ofString(JSON.writeValueAsString(body))).build(),HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).as(method+" "+path).isEqualTo(expected);
        JsonNode node=JSON.readTree(response.body());
        var safe=node.deepCopy();if(safe instanceof tools.jackson.databind.node.ObjectNode o)o.remove("accessToken");
        RECEIPTS.add(Map.of("method",method,"path",path,"status",response.statusCode(),"response",safe));
        return node;
    }
    @Test void actualLoopbackHttpOwnerLifecycleAndDatabaseReadback() throws Exception {
        var farm=farms.saveAndFlush(Farm.builder().name("TEST-OWNER-HTTP-"+UUID.randomUUID()).build());
        var admin=new User();admin.setEmail("test-admin-http-"+UUID.randomUUID()+"@example.invalid");admin.setRole(Role.ADMIN);admin.setPasswordHash(passwords.encode(PASSWORD));users.saveAndFlush(admin);
        String adminToken=call("POST","/api/auth/login",Map.of("email",admin.getEmail(),"password",PASSWORD),null,200).get("accessToken").asText();
        String email="test-owner-http-"+UUID.randomUUID()+"@example.invalid";
        var created=call("POST","/api/admin/owners",Map.of("email",email,"initialPassword",PASSWORD,"farmId",farm.getId()),adminToken,201);
        long id=created.get("id").asLong();String path="/api/admin/owners/"+id;
        String old=call("POST","/api/auth/login",Map.of("email",email,"password",PASSWORD),null,200).get("accessToken").asText();
        call("GET","/api/auth/me",null,old,200);call("GET","/api/admin/owners",null,old,403);
        call("POST",path+"/status",Map.of("version",0,"enabled",false,"reason","TEST HTTP disable"),adminToken,200);
        call("GET","/api/auth/me",null,old,401);call("POST","/api/auth/login",Map.of("email",email,"password",PASSWORD),null,401);
        call("POST",path+"/status",Map.of("version",1,"enabled",true,"reason","TEST HTTP enable"),adminToken,200);
        call("GET","/api/auth/me",null,old,401);
        String fresh=call("POST","/api/auth/login",Map.of("email",email,"password",PASSWORD),null,200).get("accessToken").asText();
        var me=call("GET","/api/auth/me",null,fresh,200);assertThat(me.get("farmId").asLong()).isEqualTo(farm.getId());
        var detail=call("GET",path,null,adminToken,200);assertThat(detail.get("version").asLong()).isEqualTo(2);
        var history=call("GET",path+"/events",null,adminToken,200);assertThat(history.get("totalElements").asLong()).isEqualTo(3);
        var stored=users.findByEmail(email).orElseThrow();assertThat(stored.getId()).isEqualTo(id);assertThat(stored.getOwnerAuthVersion()).isEqualTo(2);assertThat(stored.isEnabled()).isTrue();
    }
    @AfterAll static void finish() throws Exception {
        Path out=Path.of("target/owner-001/http-smoke.json");Files.createDirectories(out.getParent());Files.writeString(out,JSON.writerWithDefaultPrettyPrinter().writeValueAsString(RECEIPTS));
        try(var c=TestDatabaseGuard.connection();var s=c.createStatement()){s.execute("drop schema "+SCHEMA+" cascade");}
    }
}
