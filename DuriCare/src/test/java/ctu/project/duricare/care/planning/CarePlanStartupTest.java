package ctu.project.duricare.care.planning;

import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;

import ctu.project.duricare.care.planning.config.CarePlanConfiguration;
import ctu.project.duricare.care.planning.config.CarePlanSettings;
import ctu.project.duricare.care.planning.dto.CareReminderTarget;
import ctu.project.duricare.care.planning.service.CareReminderTransport;
import ctu.project.duricare.care.planning.service.CareRuleEvidence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Starts only the owned module configuration. Production application scan/schedulers are absent. */
class CarePlanStartupTest extends CarePlanDatabaseFixture {
    @Test
    void moduleStartsOffAndOnWithoutProviderOrDdl() {
        try (var off = start(false, "update"); var on = start(true, "validate")) {
            assertThat(off.getBean(CarePlanSettings.class).enabled()).isFalse();
            assertThat(on.getBean(CarePlanSettings.class).enabled()).isTrue();
            assertThat(count("ccp_operation")).isZero();
            assertThat(count("ccp_rule_revision")).isZero();
        }
    }

    @Test
    void enabledRejectsAutomaticDdlBeforeStartup() {
        assertThatThrownBy(() -> start(true, "update")).hasMessageContaining("CCP_EXPLICIT_SCHEMA_REQUIRED");
    }

    @Test
    void enabledMissingGuardFailsClosedButOffCanStillLoad() {
        jdbc.execute("ALTER TABLE ccp_task DISABLE TRIGGER ccp_task_version");
        assertThatThrownBy(() -> start(true, "validate")).hasStackTraceContaining("CCP_SCHEMA_NOT_READY");
        try (var off = start(false, "update")) {
            assertThat(off.isActive()).isTrue();
        }
    }

    private AnnotationConfigApplicationContext start(boolean enabled, String ddl) {
        var context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources()
                .addFirst(new MapPropertySource("owned-test",
                        Map.of("care.plan.enabled", enabled, "care.reminders.enabled", false,
                                "spring.jpa.hibernate.ddl-auto", ddl, "spring.sql.init.mode", "never",
                                "spring.jpa.properties.hibernate.default_schema", schema)));
        context.addBeanFactoryPostProcessor(factory -> {
            factory.registerSingleton("jdbc", jdbc);
            factory.registerSingleton("users", users);
            factory.registerSingleton("transactionManager", new DataSourceTransactionManager(jdbc.getDataSource()));
            factory.registerSingleton("ruleEvidence", (CareRuleEvidence) refs -> false);
            factory.registerSingleton("reminderTransport", new CareReminderTransport() {
                public Optional<CareReminderTarget> current(long a, long f, long z) {
                    return Optional.empty();
                }
                public String send(CareReminderTarget target, String text) {
                    throw new AssertionError("NO_PROVIDER");
                }
            });
        });
        context.register(CarePlanConfiguration.class, CarePlanSettings.class);
        try {
            context.refresh();
            return context;
        } catch (RuntimeException failure) {
            context.close();
            throw failure;
        }
    }
}
