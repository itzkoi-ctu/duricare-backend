package ctu.project.duricare.knowledge.governance;

import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.port.PublicationEmbeddingPort;
import ctu.project.duricare.knowledge.publication.port.PublicationVectorPort;
import ctu.project.duricare.knowledge.publication.repository.PublicationSchema;
import ctu.project.duricare.knowledge.publication.repository.PublicationWorkerStore;
import ctu.project.duricare.knowledge.publication.worker.PublicationWorkerService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PublicationBindingConfigTest {
    final ApplicationContextRunner yaml = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer());
    @Test
    void defaultYamlKeepsGatesOffDdlSafeAndDocumentsBaselineInitializerRisk() {
        yaml.run(c -> {
            assertThat(c).hasNotFailed();
            var e = c.getEnvironment();
            for (String key : List.of("knowledge.publication.worker-enabled",
                    "knowledge.publication.activation-enabled", "knowledge.governed-retrieval.enabled",
                    "knowledge.publication.bindings.enabled", "source-identity.scoped-writer-enabled")) {
                assertThat(e.getProperty(key, Boolean.class, false)).isFalse();
            }
            assertThat(e.getProperty("spring.jpa.hibernate.ddl-auto")).isEqualTo("validate");
            assertThat(e.getProperty("spring.sql.init.mode")).isEqualTo("never");
            assertThat(e.getProperty("spring.ai.vectorstore.qdrant.initialize-schema", Boolean.class)).isTrue();
        });
    }
    @ParameterizedTest
    @ValueSource(strings = {"WORKER", "ACTIVATION", "READER"})
    void supportedAliasesResolveAndCanonicalHigherPrecedenceWins(String flag) {
        String alias = flag.equals("READER")
                ? "KNOWLEDGE_GOVERNED_RETRIEVAL_ENABLED"
                : "KNOWLEDGE_PUBLICATION_" + flag + "_ENABLED";
        String property = flag.equals("READER")
                ? "knowledge.governed-retrieval.enabled"
                : "knowledge.publication." + flag.toLowerCase(Locale.ROOT) + "-enabled";
        // Use the real Spring environment-property-source implementation. An
        // uppercase JVM property does not simulate an env var when the test
        // process already has a canonical relaxed env value set to false.
        var aliases = new ApplicationContextRunner().withInitializer(c -> {
            c.getEnvironment().getPropertySources().replace("systemEnvironment",
                    new SystemEnvironmentPropertySource("systemEnvironment", Map.of(alias, "true")));
            new ConfigDataApplicationContextInitializer().initialize(c);
        });
        aliases.run(c -> assertThat(c.getEnvironment().getProperty(property, Boolean.class)).isTrue());
        aliases.withPropertyValues(property + "=false")
                .run(c -> assertThat(c.getEnvironment().getProperty(property, Boolean.class)).isFalse());
        aliases.withSystemProperties(property + "=false")
                .run(c -> assertThat(c.getEnvironment().getProperty(property, Boolean.class)).isFalse());
    }
    @Test
    void duplicatePrimaryEmbeddingCannotHideSecondWorkerCapability() {
        var data = new PublicationWorkerTest();
        var beans = new DefaultListableBeanFactory();
        PublicationEmbeddingPort first = mock(PublicationEmbeddingPort.class),
                second = mock(PublicationEmbeddingPort.class);
        var vector = mock(PublicationVectorPort.class);
        when(first.fingerprint()).thenReturn(data.fingerprint);
        when(second.fingerprint()).thenReturn(data.fingerprint);
        when(vector.fingerprint()).thenReturn(data.fingerprint);
        beans.registerSingleton("first", first);
        beans.registerSingleton("second", second);
        beans.registerSingleton("vector", vector);
        var definition = new RootBeanDefinition(PublicationEmbeddingPort.class, () -> first);
        definition.setPrimary(true);
        beans.registerBeanDefinition("primary", definition);
        var config = new PublicationConfig(true, true, false, false, "TEST-model", "TEST-fixed", 3, "governed",
                "legacy");
        var worker = new PublicationWorkerService(mock(PublicationWorkerStore.class), config,
                mock(PublicationSchema.class), beans.getBeanProvider(PublicationEmbeddingPort.class),
                beans.getBeanProvider(PublicationVectorPort.class));
        try {
            assertThatThrownBy(worker::afterPropertiesSet).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("BINDINGS_NOT_READY");
        } finally {
            worker.close();
        }
    }
}
