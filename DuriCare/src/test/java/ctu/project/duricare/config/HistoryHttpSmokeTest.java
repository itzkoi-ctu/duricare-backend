package ctu.project.duricare.config;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.apache.catalina.startup.Tomcat;
import org.apache.tomcat.util.descriptor.web.FilterDef;
import org.apache.tomcat.util.descriptor.web.FilterMap;
import org.junit.jupiter.api.Test;
import org.springframework.core.env.MapPropertySource;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.filter.DelegatingFilterProxy;
import org.springframework.web.servlet.DispatcherServlet;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.assistant.conversation.entity.AgentConversation;
import ctu.project.duricare.assistant.conversation.repository.AgentConversationRepository;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.entity.User;
import ctu.project.duricare.identity.repository.UserRepository;
import ctu.project.duricare.identity.security.JwtService;
import ctu.project.duricare.telemetry.dto.SensorType;
import ctu.project.duricare.telemetry.entity.Sensor;
import ctu.project.duricare.telemetry.entity.SensorReading;
import ctu.project.duricare.telemetry.repository.SensorReadingRepository;

import static org.assertj.core.api.Assertions.as;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.filter;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.contains;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.startsWith;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Actual loopback HTTP with only the history MVC/security beans and synthetic repository mocks.
 */
class HistoryHttpSmokeTest {
    @Test
    void realHttpPreservesArraysSecurityAndExplicitOverflowWithoutStartingApplicationJobs() throws Exception {
        Path artifactDir = Path.of("target", "be-002");
        Files.createDirectories(artifactDir);
        Path base = Files.createTempDirectory(artifactDir, "tomcat-").toAbsolutePath();
        var tomcat = new Tomcat();
        tomcat.setBaseDir(base.toString());
        tomcat.setPort(0);
        tomcat.getConnector().setProperty("address", "127.0.0.1");
        var servletContext = tomcat.addContext("", base.toString());
        var web = new AnnotationConfigWebApplicationContext();
        web.setServletContext(servletContext.getServletContext());
        web.getEnvironment().getPropertySources().addFirst(
                new MapPropertySource("TEST-only", Map.of("jwt.secret", "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                        "cors.allowed-origins", "http://localhost:5173", "auth.csrf-cookie-secure", "false")));
        web.register(ApiHistoryApiTest.Config.class);
        try {
            web.refresh();
            Tomcat.addServlet(servletContext, "history", new DispatcherServlet(web)).setLoadOnStartup(1);
            servletContext.addServletMappingDecoded("/", "history");
            var filter = new FilterDef();
            filter.setFilterName("springSecurityFilterChain");
            filter.setFilter(new DelegatingFilterProxy("springSecurityFilterChain", web));
            servletContext.addFilterDef(filter);
            var mapping = new FilterMap();
            mapping.setFilterName(filter.getFilterName());
            mapping.addURLPattern("/*");
            servletContext.addFilterMap(mapping);

            var user = new User();
            user.setId(1L);
            user.setRole(Role.OWNER);
            user.setEmail("TEST-http@example.invalid");
            user.setFarm(Farm.builder().id(1L).build());
            when(web.getBean(UserRepository.class).findByEmail(user.getEmail())).thenReturn(Optional.of(user));
            var zones = web.getBean(ZoneRepository.class);
            when(zones.findFarmIdByCode("TEST-own")).thenReturn(Optional.of(1L));
            when(zones.findFarmIdByCode("TEST-foreign")).thenReturn(Optional.of(2L));
            when(zones.findByCode("TEST-own")).thenReturn(Optional.of(Zone.builder().code("TEST-own").build()));
            var sensor = new Sensor();
            sensor.setId(7L);
            var row = new SensorReading();
            row.setId(10L);
            row.setSensor(sensor);
            row.setValue(27.0);
            row.setRecordAt(Instant.parse("2026-10-01T00:00:00Z"));
            row.setSource("IOTLAB");
            var readings = web.getBean(SensorReadingRepository.class);
            when(readings.findApiHistory(anyString(), eq(SensorType.TEMPERATURE), any())).thenReturn(List.of(row));
            var conversations = web.getBean(AgentConversationRepository.class);
            var conversation = new AgentConversation();
            conversation.setId(ApiHistoryApiTest.ID);
            conversation.setTitle("TEST-http");
            conversation.setCreatedAt(row.getRecordAt());
            conversation.setUpdatedAt(row.getRecordAt());
            when(conversations.findByUser_IdOrderByUpdatedAtDescIdDesc(eq(1L), any()))
                    .thenReturn(List.of(conversation));
            when(conversations.findByIdAndUser_Id(conversation.getId(), 1L)).thenReturn(Optional.of(conversation));
            String bearer = "Bearer " + web.getBean(JwtService.class).generateAccessToken(user);
            tomcat.start();
            URI origin = URI.create("http://127.0.0.1:" + tomcat.getConnector().getLocalPort());
            var client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NEVER).build();
            List<Map<String, Object>> evidence = new ArrayList<>();
            String sensorBody = get(client, origin, ApiHistoryApiTest.SENSOR, bearer, 200, evidence);
            assertThat(JsonMapper.builder().build().readTree(sensorBody).get(0).path("value").asDouble())
                    .isEqualTo(27.0);
            assertThat(sensorBody).contains("IOTLAB", "recordAt");
            assertThat(get(client, origin, "/api/agent/conversations", bearer, 200, evidence)).startsWith("[");
            assertThat(get(client, origin, ApiHistoryApiTest.MESSAGES, bearer, 200, evidence)).isEqualTo("[]");
            get(client, origin, ApiHistoryApiTest.SENSOR, null, 401, evidence);
            get(client, origin, ApiHistoryApiTest.SENSOR.replace("TEST-own", "TEST-foreign"), bearer, 403, evidence);
            get(client, origin, "/api/agent/conversations/00000000-0000-0000-0000-000000000099/messages", bearer, 404,
                    evidence);
            assertThat(get(client, origin, ApiHistoryApiTest.SENSOR + "?from=invalid", bearer, 400, evidence))
                    .isEqualTo("{\"message\":\"from and to must be valid ISO-8601 timestamps.\"}");
            get(client, origin, ApiHistoryApiTest.SENSOR + "?from=2026-10-02T00:00:00Z&to=2026-10-01T00:00:00Z", bearer,
                    400, evidence);
            when(readings.findApiHistory(anyString(), eq(SensorType.TEMPERATURE), any()))
                    .thenReturn(List.of(row, row, row));
            assertThat(get(client, origin, ApiHistoryApiTest.SENSOR, bearer, 400, evidence))
                    .contains("Sensor history exceeds 2 readings");
            verifyNoInteractions(web.getBean(AgentChatService.class));
            Files.writeString(Path.of("target", "be-002", "http-smoke.json"),
                    JsonMapper.builder().build()
                            .writeValueAsString(Map.of("capturedAt", Instant.now().toString(), "scope",
                                    "synthetic repositories, loopback HTTP, no application jobs", "requests",
                                    evidence)));
        } finally {
            try {
                tomcat.stop();
            } finally {
                tomcat.destroy();
                web.close();
            }
        }
    }

    private String get(HttpClient client, URI origin, String path, String bearer, int status,
            List<Map<String, Object>> evidence) throws Exception {
        var request = HttpRequest.newBuilder(origin.resolve(path)).timeout(Duration.ofSeconds(10)).GET();
        if (bearer != null) {
            request.header("Authorization", bearer);
        }
        var response = client.send(request.build(), HttpResponse.BodyHandlers.ofString());
        evidence.add(Map.of("method", "GET", "path", path, "status", response.statusCode(), "body", response.body()));
        assertThat(response.statusCode()).as(path + " " + response.body()).isEqualTo(status);
        return response.body();
    }
}
