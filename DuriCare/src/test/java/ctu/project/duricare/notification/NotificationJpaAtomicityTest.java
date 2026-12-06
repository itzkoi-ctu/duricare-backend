package ctu.project.duricare.notification;

import java.util.Map;
import java.util.Objects;

import duricare.acceptance.notification.fixture.AlertFixture;
import org.junit.jupiter.api.Test;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.notification.client.TelegramNotificationSender;
import ctu.project.duricare.notification.config.NotificationProperties;
import ctu.project.duricare.notification.dto.ZoneNotification;
import ctu.project.duricare.notification.service.NotificationRouter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class NotificationJpaAtomicityTest extends NotificationDatabaseFixture {
    @Test
    void jpaAlertAndJdbcOutboxShareCommitAndRollbackOnSameDatasource() {
        subscribe();
        var factory = new LocalContainerEntityManagerFactoryBean();
        factory.setDataSource(Objects.requireNonNull(jdbc.getDataSource()));
        factory.setPackagesToScan("duricare.acceptance.notification.fixture");
        factory.setPersistenceUnitName("TEST_NOTIFICATION");
        factory.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        factory.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "none", "hibernate.default_schema", schema,
                "hibernate.show_sql", "false", "hibernate.jdbc.time_zone", "UTC"));
        factory.afterPropertiesSet();
        var emf = Objects.requireNonNull(factory.getObject());
        try {
            var jpa = new TransactionTemplate(new JpaTransactionManager(emf));
            var router = new NotificationRouter(mock(TelegramNotificationSender.class), deliveries, policy,
                    new NotificationProperties(true, false, "TEST_bot", "TEST_ONLY_WEBHOOK_SECRET_1234567890"),
                    "TEST_LEGACY", CLOCK);
            var event = new ZoneNotification(201L, 101L, 10L, "HARD", "TEST legacy");
            assertThatThrownBy(() -> router.route(event)).hasMessage("NF_STORE_UNAVAILABLE");
            jpa.executeWithoutResult(status -> {
                var em = Objects.requireNonNull(EntityManagerFactoryUtils.getTransactionalEntityManager(emf));
                em.persist(new AlertFixture(201L, 101L, NOW.plusSeconds(1)));
                em.flush();
                assertThat(router.route(event)).isTrue();
                status.setRollbackOnly();
            });
            assertThat(count("alert")).isZero();
            assertThat(count("notification_delivery")).isZero();
            jpa.executeWithoutResult(status -> {
                var em = Objects.requireNonNull(EntityManagerFactoryUtils.getTransactionalEntityManager(emf));
                em.persist(new AlertFixture(201L, 101L, NOW.plusSeconds(1)));
                em.flush();
                router.route(event);
            });
            assertThat(count("alert")).isEqualTo(1);
            assertThat(count("notification_delivery")).isEqualTo(1);
        } finally {
            factory.destroy();
        }
    }
}
