package ctu.project.duricare.care.planning;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.ai.config.CareAiConfiguration;
import ctu.project.duricare.care.planning.ai.config.CareAiSettings;
import ctu.project.duricare.care.planning.ai.service.CareAiKnowledgePort;
import ctu.project.duricare.care.planning.ai.service.CareAiWeatherPort;
import ctu.project.duricare.care.planning.config.CarePlanConfiguration;
import ctu.project.duricare.care.planning.config.CarePlanSettings;
import ctu.project.duricare.care.planning.dto.CareReminderTarget;
import ctu.project.duricare.care.planning.service.CareReminderTransport;
import ctu.project.duricare.care.planning.service.CareRuleEvidence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Starts only the owned module configuration. Production application scan/schedulers are absent. */
class CareAiStartupTest extends CarePlanDatabaseFixture {

    @Test
    void aiOffStartsWithoutAiTablesOrProviderCalls() {
        try (var off = start(false, "validate")) {
            assertThat(off.isActive()).isTrue();
            assertThat(off.getBean(CareAiSettings.class).enabled()).isFalse();
            assertThat(count("ccp_rule_revision")).isZero();
        }
    }

    @Test
    void aiOnRejectsMissingExplicitExpansion() {
        assertThatThrownBy(() -> start(true, "validate")).hasStackTraceContaining("CCPA_SCHEMA_NOT_READY");
    }

    @Test
    void aiOnRejectsAutomaticDdlBeforeOtherBeans() {
        assertThatThrownBy(() -> start(true, "update")).hasStackTraceContaining("CCP_EXPLICIT_SCHEMA_REQUIRED");
    }

    @Test
    void aiOnStartsWithExplicitCatalogAndNoAutomaticProviderDispatch() throws Exception {
        jdbc.execute("SET duricare.care_ai_migration='CCPA-EXPAND-1';SET duricare.care_ai_runtime_role='"
                + System.getenv("IOTLAB_TEST_DB_USERNAME") + "';"
                + Files.readString(Path.of("src/main/resources/db/crop-care-ai-plan-001.sql")));
        try (var on = start(true, "validate")) {
            assertThat(on.isActive()).isTrue();
            assertThat(on.getBean(CareAiSettings.class).enabled()).isTrue();
            assertThat(count("ccp_ai_job")).isZero();
            assertThat(count("ccp_ai_attempt")).isZero();
        }
    }

    private AnnotationConfigApplicationContext start(boolean enabled, String ddl) {
        var context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("owned-test",
                Map.of("care.ai.enabled", enabled, "care.plan.enabled", true, "care.reminders.enabled", false,
                        "spring.ai.deepseek.api-key", "TEST-FAKE-NOT-A-CREDENTIAL",
                        "spring.ai.deepseek.chat.options.model", "test-model", "spring.jpa.hibernate.ddl-auto", ddl,
                        "spring.sql.init.mode", "never", "spring.jpa.properties.hibernate.default_schema", schema)));
        context.addBeanFactoryPostProcessor(factory -> {
            factory.registerSingleton("jdbc", jdbc);
            factory.registerSingleton("users", users);
            factory.registerSingleton("transactionManager", new DataSourceTransactionManager(jdbc.getDataSource()));
            factory.registerSingleton("ruleEvidence", (CareRuleEvidence) refs -> false);
            factory.registerSingleton("knowledge", new CareAiKnowledgePort() {
                public JsonNode retrieve(String stage, JsonNode refs) {
                    throw new AssertionError("NO_PROVIDER");
                }
                public <V> V admit(JsonNode refs, Supplier<V> action) {
                    throw new AssertionError("NO_PROVIDER");
                }
            });
            factory.registerSingleton("weather", (CareAiWeatherPort) (farm, now) -> obj());
            factory.registerSingleton("reminderTransport", new CareReminderTransport() {
                public Optional<CareReminderTarget> current(long a, long f, long z) {
                    return Optional.empty();
                }
                public String send(CareReminderTarget target, String text) {
                    throw new AssertionError("NO_PROVIDER");
                }
            });
        });
        context.register(CarePlanConfiguration.class, CarePlanSettings.class, CareAiConfiguration.class,
                CareAiSettings.class);
        try {
            context.refresh();
            return context;
        } catch (RuntimeException failure) {
            context.close();
            throw failure;
        }
    }
}
