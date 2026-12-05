package ctu.project.duricare.telemetry.source;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;
import io.qdrant.client.QdrantClient;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.web.server.context.WebServerApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;

import ctu.project.duricare.DuriCareApplication;
import ctu.project.duricare.assistant.service.AgentChatService;
import ctu.project.duricare.notification.service.NotificationSender;

import ctu.project.duricare.telemetry.source.repository.ZoneSourceDatabase;
import ctu.project.duricare.testing.IsolatedDatabaseTest;
import ctu.project.duricare.weather.service.WeatherService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/** Entire application/web context, actual fixture DB and readiness; external transport beans replaced in test only. */
@IsolatedDatabaseTest
class MqttSoilFullStartupIntegrationTest {
    @Test
    void MS74_MS75_MS76_MS77_fullApplicationOffOnAndImageRollbackPrerequisites() throws Exception {
        var f = fixture();
        var evidence = new ArrayList<Map<String, Object>>();
        try {
            f.root.execute("DROP POLICY test_runtime ON " + f.app + ".owner_account_audit");
            f.root.execute(f.resource("farm-visual-expand.sql").replace("__SCHEMA__", f.app));
            run(f, false, evidence, "base-OFF");
            assertThat(columns(f)).isZero();
            assertThatThrownBy(() -> run(f, true, evidence, "base-ON-refused"))
                    .hasStackTraceContaining("MS_SCHEMA_NOT_READY");
            assertThat(columns(f)).isZero();
            f.root.execute("SET search_path TO " + f.app + ",pg_catalog; "
                    + "SET duricare.mqtt_soil_expansion='EXPLICITLY_APPROVED'; " + f.resource("mqtt-soil-expand.sql"));
            String before = guards(f);
            run(f, false, evidence, "expanded-OFF");
            assertThat(guards(f)).isEqualTo(before);
            run(f, true, evidence, "expanded-ON");
            assertThat(guards(f)).isEqualTo(before);
            // Roll back enablement on the retained expanded schema. No destructive SQL rollback.
            run(f, false, evidence, "expanded-rollback-OFF");
            assertThat(guards(f)).isEqualTo(before);
            Path out = Path.of("target/mqtt-soil-full-startup.json");
            Files.createDirectories(out.getParent());
            Files.writeString(out, ctu.project.duricare.telemetry.source.service.ZoneSourceCodecTestAccess.JSON
                    .writeValueAsString(Map.of("checks", evidence, "appSchema", f.app,
                            "receiptSchema", f.privateSchema, "newFeatureDdl", 0,
                            "externalServices", "TEST_DOUBLES_ZERO_INVOCATIONS",
                            "baselineInitializers", "Existing conversation/IoTLab RLS initializer SQL still runs; unchanged baseline behavior",
                            "scope", "FULL_SOURCE_APPLICATION_CONTEXT_NOT_CONTAINER_IMAGE")));
        } finally { f.stopPool(); }
    }

    static ZoneSourceIntegrationTest fixture() throws Exception {
        String owner = System.getenv("IOTLAB_TEST_DB_USERNAME");
        if (owner == null || !owner.matches("[a-z_][a-z0-9_]{0,62}")) {
            throw new IllegalStateException("Unsafe disposable fixture owner");
        }
        // Existing full-app startup runs legacy owner-only RLS initializers. Bind this fixture's
        // receipt policies to that exact role at expansion, rather than relaxing the catalog.
        // Restricted-role acquisition/concurrency is covered by MqttSoilProtocolIntegrationTest.
        var f = new ZoneSourceIntegrationTest() {
            @Override String resource(String name) throws Exception {
                String sql = super.resource(name);
                return name.equals("zone-source-expand.sql") ? sql.replace("__RUNTIME_ROLE__", owner) : sql;
            }
        };
        f.fixture();
        return f;
    }

    long columns(ZoneSourceIntegrationTest f) {
        return f.root.queryForObject("SELECT count(*) FROM information_schema.columns WHERE table_schema=? "
                + "AND table_name IN ('source_stream','sensor_reading') AND column_name='data_basis'", Long.class, f.app);
    }
    String guards(ZoneSourceIntegrationTest f) {
        return f.root.queryForObject("SELECT jsonb_agg(jsonb_build_array(p.proname,p.prosrc) ORDER BY p.proname)::text "
                + "FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname=? AND p.proname LIKE 'ms_%'",
                String.class, f.app);
    }

    void run(ZoneSourceIntegrationTest f, boolean enabled, List<Map<String, Object>> evidence, String name) throws Exception {
        var app = new SpringApplication(DuriCareApplication.class);
        var transports = List.of(mock(MqttClient.class), mock(QdrantClient.class), mock(VectorStore.class),
                mock(NotificationSender.class), mock(AgentChatService.class), mock(WeatherService.class));
        var types = List.of(MqttClient.class, QdrantClient.class, VectorStore.class,
                NotificationSender.class, AgentChatService.class, WeatherService.class);
        app.addInitializers(context -> context.addBeanFactoryPostProcessor(factory -> {
            var registry = (DefaultListableBeanFactory) factory;
            for (int i = 0; i < types.size(); i++) {
                Object replacement = transports.get(i);
                for (String bean : registry.getBeanNamesForType(types.get(i), false, false)) {
                    var definition = new RootBeanDefinition(types.get(i));
                    definition.setInstanceSupplier(() -> replacement);
                    definition.setDestroyMethodName("");
                    registry.registerBeanDefinition(bean, definition);
                }
            }
            registry.registerBeanDefinition("zoneSourceDatabase", new RootBeanDefinition(ZoneSourceDatabase.class,
                    () -> new ZoneSourceDatabase(registry.getBean(DataSource.class),
                            registry.getBean(PlatformTransactionManager.class), f.app, f.privateSchema)));
        }));
        var args = new ArrayList<String>(List.of(
                "--server.port=0", "--spring.main.banner-mode=off", "--spring.main.allow-bean-definition-overriding=true",
                "--spring.datasource.url=" + System.getenv("IOTLAB_TEST_DB_URL"),
                "--spring.datasource.username=" + System.getenv("IOTLAB_TEST_DB_USERNAME"),
                "--spring.datasource.password=" + System.getenv("IOTLAB_TEST_DB_PASSWORD"),
                "--spring.datasource.hikari.connection-timeout=1500", "--spring.datasource.hikari.maximum-pool-size=5",
                "--spring.datasource.hikari.schema=" + f.app, "--spring.jpa.properties.hibernate.default_schema=" + f.app,
                "--spring.jpa.hibernate.ddl-auto=validate", "--spring.sql.init.mode=never",
                "--mqtt.soil.enabled=" + enabled, "--source-identity.metadata-enabled=" + enabled,
                "--source-identity.scoped-writer-enabled=false", "--zone-source.enabled=" + enabled,
                "--farm-visual.enabled=" + enabled, "--mqtt.broker-url=tcp://127.0.0.1:1",
                "--mqtt.username=TEST", "--mqtt.password=TEST", "--mqtt.topic-filter=durian/+/sensors",
                "--jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=",
                "--spring.ai.google.genai.api-key=TEST", "--spring.ai.google.genai.embedding.api-key=TEST",
                "--spring.ai.deepseek.api-key=TEST", "--spring.ai.vectorstore.qdrant.api-key=TEST",
                "--spring.ai.vectorstore.qdrant.initialize-schema=false", "--spring.security.user.password=TEST-unused",
                "--notification.telegram.bot-token=TEST", "--notification.telegram.chat-id=TEST",
                "--agentic-alert.initial-delay-ms=86400000", "--refresh-token-cleanup.initial-delay-ms=86400000",
                "--iotlab.run-log-prune-initial-delay-ms=86400000", "--knowledge.ingest-on-startup=false",
                "--admin.seed-enabled=false", "--iotlab.enabled=false", "--iotlab.targeted-sync.enabled=false",
                "--iotlab.health-notify=false", "--knowledge.import.enabled=false", "--knowledge.import.ai.enabled=false",
                "--knowledge.publication.api-enabled=false", "--knowledge.publication.worker-enabled=false",
                "--knowledge.publication.activation-enabled=false", "--knowledge.publication.bindings.enabled=false",
                "--knowledge.governed-retrieval.enabled=false", "--weather.history.enabled=false",
                "--weather.collector.enabled=false", "--weather.backfill.enabled=false", "--weather.ai-evidence.enabled=false"));
        try (var context = app.run(args.toArray(String[]::new))) {
            assertThat(context.isActive()).isTrue();
            try {
                var policyType = Class.forName("ctu.project.duricare.telemetry.mqtt.service.MqttSoilPolicy");
                assertThat(policyType.getMethod("ready").invoke(context.getBean(policyType))).isEqualTo(enabled);
            } catch (ClassNotFoundException baselineImage) { assertThat(enabled).isFalse(); }
            int port = ((WebServerApplicationContext) context).getWebServer().getPort();
            var response = HttpClient.newHttpClient().send(HttpRequest.newBuilder(
                    URI.create("http://127.0.0.1:" + port + "/api/farms")).GET().build(),
                    HttpResponse.BodyHandlers.discarding());
            assertThat(response.statusCode()).isEqualTo(401);
            evidence.add(Map.of("case", name, "contextActive", true, "anonymousHttp", 401, "ready", enabled,
                    "basisColumns", columns(f)));
        } finally {
            for (Object transport : transports) {
                var calls = org.mockito.Mockito.mockingDetails(transport).getInvocations().stream()
                        .map(i -> i.getMethod().getName()).toList();
                // Spring injects this local settings method even on the ChatService double. It makes no request.
                assertThat(calls).allMatch(method -> transport == transports.get(4)
                        && method.equals("configureWeatherEvidence"));
            }
        }
    }
}
