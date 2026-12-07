package ctu.project.duricare.alerting;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.apache.catalina.startup.Tomcat;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotatedBeanDefinitionReader;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.context.support.GenericWebApplicationContext;
import org.springframework.web.servlet.DispatcherServlet;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.alerting.controller.AlertController;
import ctu.project.duricare.alerting.entity.Alert;
import ctu.project.duricare.alerting.entity.AlertSource;
import ctu.project.duricare.alerting.repository.AlertRepository;
import ctu.project.duricare.alerting.service.AlertQueryService;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.AuthTestSupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Real loopback HTTP serialization; repository/identity are test fakes, not a production login acceptance. */
class AlertEvidenceHttpTest {
    @Configuration(proxyBeanMethods = false)
    @EnableWebMvc
    static class MvcConfiguration {
    }

    @Test
    void realHttpReturnsHistoricalTypedEvidenceAndUnknownMalformedLegacy() throws Exception {
        var zone = Zone.builder().id(2L).code("TEST-EVIDENCE").build();
        var known = new Alert(1L, zone, "SOIL_TOO_DRY", "WARNING", AlertSource.HARD, "TEST alert", Instant.EPOCH,
                false);
        known.setAcquisitionEvidence(AlertEvidenceProjectionTest.valid());
        var invalid = new Alert(2L, zone, "SOIL_TOO_DRY", "WARNING", AlertSource.HARD, "TEST legacy", Instant.EPOCH,
                false);
        invalid.setAcquisitionEvidence("{malformed-private-input");
        var alerts = mock(AlertRepository.class);
        when(alerts.findByResolvedFalseOrderByCreatedAtDesc()).thenReturn(List.of(known, invalid));
        var controller = new AlertController(
                new AlertQueryService(alerts, mock(ZoneRepository.class), AuthTestSupport.adminContext()));
        Path root = Files.createTempDirectory(Path.of("target"), "test-lineage-http-");
        var tomcat = new Tomcat();
        tomcat.setBaseDir(root.toAbsolutePath().toString());
        tomcat.setPort(0);
        tomcat.getConnector().setProperty("address", "127.0.0.1");
        var servletContext = tomcat.addContext("", root.toAbsolutePath().toString());
        var spring = new GenericWebApplicationContext();
        spring.getBeanFactory().registerSingleton("alertController", controller);
        new AnnotatedBeanDefinitionReader(spring).register(MvcConfiguration.class);
        Tomcat.addServlet(servletContext, "dispatcher", new DispatcherServlet(spring)).setLoadOnStartup(1);
        servletContext.addServletMappingDecoded("/", "dispatcher");
        try {
            tomcat.start();
            var uri = URI
                    .create("http://127.0.0.1:" + tomcat.getConnector().getLocalPort() + "/api/alerts?resolved=false");
            var request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5)).GET().build();
            var response = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build().send(request,
                    HttpResponse.BodyHandlers.ofString());
            assertThat(response.statusCode()).isEqualTo(200);
            var json = JsonMapper.builder().build().readTree(response.body());
            assertThat(json.get(0).path("dataBasis").asString()).isEqualTo("SYNTHETIC_TEST");
            assertThat(json.get(0).path("acquisitionEvidence").path("assignmentId").asLong()).isEqualTo(6L);
            assertThat(json.get(1).path("dataBasis").isNull()).isTrue();
            assertThat(json.get(1).path("acquisitionEvidence").isNull()).isTrue();
            assertThat(response.body()).doesNotContain("malformed-private-input", "mqttTopic", "configRef");
        } finally {
            tomcat.stop();
            tomcat.destroy();
            spring.close();
        }
    }
}
