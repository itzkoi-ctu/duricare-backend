package ctu.project.duricare.care.planning;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.care.planning.config.CarePlanSettings;
import ctu.project.duricare.care.planning.dto.CareReminderTarget;
import ctu.project.duricare.care.planning.repository.CareReminderRepository;
import ctu.project.duricare.care.planning.service.CareEligibilityService;
import ctu.project.duricare.care.planning.service.CareReminderTransport;
import ctu.project.duricare.care.planning.service.CareRuleService;
import ctu.project.duricare.care.planning.worker.CareReminderWorker;

import static org.assertj.core.api.Assertions.assertThat;

/** Real PostgreSQL outbox and worker; explicit transport fake, no Telegram HTTP or production recipient. */
class CarePlanReminderTest extends CarePlanDatabaseFixture {
    @Test
    void optInAndPrivateBindingRequiredAndUnknownNeverBlindlyRetried() {
        try (var ignored = owner()) {
            setupCycle();
            activate(draft("INSPECT", null));
            var sends = new AtomicInteger();
            var result = new AtomicReference<>("UNKNOWN");
            CareReminderTransport transport = new CareReminderTransport() {
                public Optional<CareReminderTarget> current(long actor, long farm, long zone) {
                    return actor == 7 && farm == 4 && zone == 12
                            ? Optional.of(new CareReminderTarget("TEST_PRIVATE", 1))
                            : Optional.empty();
                }
                public String send(CareReminderTarget target, String message) {
                    assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
                    assertThat(message).contains("chưa phải xác nhận");
                    sends.incrementAndGet();
                    return result.get();
                }
            };
            var worker = worker(transport, true);
            worker.tick();
            assertThat(sends).hasValue(0);
            execute(command("SET_REMINDER_PREFERENCE", obj().put("expectedVersion", "0").put("careReminders", true)));
            worker.tick();
            assertThat(sends).hasValue(1);
            assertThat(jdbc.queryForObject("SELECT state FROM ccp_reminder_outbox", String.class)).isEqualTo("UNKNOWN");
            result.set("SENT");
            worker.tick();
            worker.tick();
            assertThat(sends).hasValue(1);
            assertThat(count("ccp_reminder_outbox")).isEqualTo(1);
        }
    }

    @Test
    void disconnectAfterQueueSuppressesStaleBindingAndFlagsOffDoNoWork() {
        try (var ignored = owner()) {
            setupCycle();
            activate(draft("INSPECT", null));
            execute(command("SET_REMINDER_PREFERENCE", obj().put("expectedVersion", "0").put("careReminders", true)));
            var reads = new AtomicInteger();
            var sends = new AtomicInteger();
            CareReminderTransport transport = new CareReminderTransport() {
                public Optional<CareReminderTarget> current(long actor, long farm, long zone) {
                    return reads.incrementAndGet() == 1
                            ? Optional.of(new CareReminderTarget("TEST_PRIVATE", 1))
                            : Optional.empty();
                }
                public String send(CareReminderTarget target, String text) {
                    sends.incrementAndGet();
                    return "SENT";
                }
            };
            worker(transport, false).tick();
            assertThat(reads).hasValue(0);
            worker(transport, true).tick();
            assertThat(sends).hasValue(0);
            assertThat(jdbc.queryForObject("SELECT state FROM ccp_reminder_outbox", String.class))
                    .isEqualTo("SUPPRESSED");
        }
    }

    @Test
    void knownSentIsDeduplicatedAcrossWorkerRestart() {
        try (var ignored = owner()) {
            setupCycle();
            activate(draft("INSPECT", null));
            execute(command("SET_REMINDER_PREFERENCE", obj().put("expectedVersion", "0").put("careReminders", true)));
            var sends = new AtomicInteger();
            CareReminderTransport transport = new CareReminderTransport() {
                public Optional<CareReminderTarget> current(long actor, long farm, long zone) {
                    return Optional.of(new CareReminderTarget("TEST_PRIVATE", 1));
                }
                public String send(CareReminderTarget target, String text) {
                    sends.incrementAndGet();
                    return "SENT";
                }
            };
            worker(transport, true).tick();
            worker(transport, true).tick();
            assertThat(sends).hasValue(1);
            assertThat(jdbc.queryForObject("SELECT state FROM ccp_reminder_outbox", String.class)).isEqualTo("SENT");
        }
    }

    private CareReminderWorker worker(CareReminderTransport transport, boolean enabled) {
        var tx = new TransactionTemplate(new DataSourceTransactionManager(jdbc.getDataSource()));
        return new CareReminderWorker(new CarePlanSettings(enabled, enabled), repository,
                new CareReminderRepository(repository), transport,
                new CareEligibilityService(repository, new CareRuleService(repository, refs -> true, clock), clock), tx,
                clock);
    }
}
