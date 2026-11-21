package ctu.project.DuriCare.device.source;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Real @Value/environment precedence; no backend, provider or production datasource. */
class SourceClosureConfigurationTest {
    private AnnotationConfigApplicationContext context(Map<String,Object> env) {
        var context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        context.getEnvironment().getPropertySources().replace(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                new SystemEnvironmentPropertySource("systemEnvironment", env));
        context.getEnvironment().getPropertySources().addLast(new MapPropertySource("image-yaml",
                Map.of("source-identity.metadata-enabled", false, "source-identity.scoped-writer-enabled", false)));
        context.register(SourceIdentityProperties.class);
        return context;
    }
    @Test void imageDefaultsLeaveBothOff() {
        try (var c=context(Map.of())) {
            c.refresh();
            assertThat(c.getBean(SourceIdentityProperties.class)).isEqualTo(new SourceIdentityProperties(false,false));
        }
    }
    @Test void approvedReadableEnvOverridesLiteralYaml() {
        try (var c=context(Map.of("SOURCE_IDENTITY_METADATA_ENABLED","true","SOURCE_IDENTITY_SCOPED_WRITER_ENABLED","false"))) {
            c.refresh();
            assertThat(c.getBean(SourceIdentityProperties.class)).isEqualTo(new SourceIdentityProperties(true,false));
        }
    }
    @Test void enabledStartupCallsReadinessExactlyOnce() {
        try (var c=context(Map.of("SOURCE_IDENTITY_METADATA_ENABLED","true"))) {
            var schema=mock(SourceSchemaCheck.class);
            c.registerBean(SourceSchemaCheck.class,()->schema);
            c.register(SourceIdentityStartup.class);
            c.refresh();
            verify(schema).requireExpanded();
        }
    }
    @Test void offStartupDoesNotQuerySourceReadiness() {
        try (var c=context(Map.of())) {
            var schema=mock(SourceSchemaCheck.class);
            c.registerBean(SourceSchemaCheck.class,()->schema);
            c.register(SourceIdentityStartup.class);
            c.refresh();
            verifyNoInteractions(schema);
        }
    }
    @Test void scopedWriterStillRefusedBeforeSchema() {
        try (var c=context(Map.of("SOURCE_IDENTITY_METADATA_ENABLED","true","SOURCE_IDENTITY_SCOPED_WRITER_ENABLED","true"))) {
            var schema=mock(SourceSchemaCheck.class);
            c.registerBean(SourceSchemaCheck.class,()->schema);
            c.register(SourceIdentityStartup.class);
            assertThatThrownBy(c::refresh).hasStackTraceContaining("SOURCE_SCOPED_RELEASE_REQUIRES_REVIEWED_SQL_OWNED_HIBERNATE_IMAGE");
            verifyNoInteractions(schema);
        }
    }
}
