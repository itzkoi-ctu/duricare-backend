package ctu.project.duricare.care.planning.worker;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.support.TransactionTemplate;

import ctu.project.duricare.care.planning.config.CarePlanSettings;
import ctu.project.duricare.care.planning.dto.CareReminderTarget;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.care.planning.repository.CareReminderRepository;
import ctu.project.duricare.care.planning.service.CareEligibilityService;
import ctu.project.duricare.care.planning.service.CareExecutionService;
import ctu.project.duricare.care.planning.service.CareReminderTransport;
import ctu.project.duricare.care.planning.service.CareWorkerStatus;

public final class CareReminderWorker {
    private static final Logger LOG = LoggerFactory.getLogger(CareReminderWorker.class);
    private final CarePlanSettings settings;
    private final CarePlanRepository store;
    private final CareReminderRepository outbox;
    private final CareReminderTransport transport;
    private final CareEligibilityService eligibility;
    private final TransactionTemplate transactions;
    private final Clock clock;
    private CareWorkerStatus status = new CareWorkerStatus();
    private volatile String lastState = "NOT_RUN";
    private volatile Instant lastRun;
    private long afterActor;
    private UUID afterTask = new UUID(0, 0);
    private LocalDate cursorDay;

    public CareReminderWorker(CarePlanSettings settings, CarePlanRepository store, CareReminderRepository outbox,
            CareReminderTransport transport, CareEligibilityService eligibility, TransactionTemplate transactions,
            Clock clock) {
        this.settings = settings;
        this.store = store;
        this.outbox = outbox;
        this.transport = transport;
        this.eligibility = eligibility;
        this.transactions = transactions;
        this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${care.reminders.worker-delay-ms:60000}", initialDelayString = "${care.reminders.worker-delay-ms:60000}")
    public synchronized void tick() {
        if (!settings.enabled() || !settings.remindersEnabled()) {
            lastState = "OFF";
            return;
        }
        lastRun = clock.instant();
        try {
            LocalDate day = LocalDate.now(clock.withZone(CareExecutionService.ZONE));
            if (!day.equals(cursorDay)) {
                afterActor = 0;
                afterTask = new UUID(0, 0);
                cursorDay = day;
            }
            var candidates = outbox.due(day, afterActor, afterTask);
            if (candidates.isEmpty()) {
                afterActor = 0;
                afterTask = new UUID(0, 0);
            }
            for (var candidate : candidates) {
                transactions.executeWithoutResult(tx -> admit(candidate, day));
                afterActor = CarePlanRepository.number(candidate, "actor_id");
                afterTask = CarePlanRepository.uuid(candidate, "id");
            }
            for (int i = 0; i < 20; i++) {
                var claimed = transactions.execute(tx -> outbox.claim(clock.instant()));
                if (claimed == null || claimed.isEmpty()) {
                    break;
                }
                deliver(claimed.get(), day);
            }
            lastState = "COMPLETED";
            status.record(lastState, clock.instant());
        } catch (RuntimeException failure) {
            lastState = "INCOMPLETE";
            status.record(lastState, clock.instant());
            LOG.warn("Care reminder cycle incomplete; private target and transport details withheld");
        }
    }

    private void admit(Map<String, Object> task, LocalDate day) {
        long actor = CarePlanRepository.number(task, "actor_id");
        long zone = CarePlanRepository.number(task, "zone_id");
        long farm = CarePlanRepository.number(task, "farm_id");
        var currentActor = store.one("SELECT email FROM " + store.table("app_user") + " WHERE id=?", actor);
        if (currentActor.isEmpty()) {
            return;
        }
        store.actor(currentActor.get().get("email").toString(), true);
        store.zone(zone, true);
        store.cycle(zone, true);
        var current = store.task(CarePlanRepository.uuid(task, "id"), zone, true);
        var target = transport.current(actor, farm, zone);
        var preference = store.subscription(actor, zone);
        if (target.isEmpty() || preference.isEmpty() || !Boolean.TRUE.equals(preference.get().get("enabled"))
                || !current.get("state").equals("SCHEDULED")) {
            return;
        }
        var check = eligibility.inspect(current);
        outbox.enqueue(current, actor, target.get().bindingGeneration(), day, check, clock.instant());
    }

    private void deliver(Map<String, Object> delivery, LocalDate day) {
        UUID id = CarePlanRepository.uuid(delivery, "id");
        long fence = CarePlanRepository.number(delivery, "attempt_fence");
        CareReminderTarget target = transactions.execute(tx -> eligibleTarget(delivery, day));
        if (target == null) {
            transactions.executeWithoutResult(tx -> outbox.finish(id, fence, "SUPPRESSED"));
            return;
        }
        // Last authorization read occurs immediately before transport. This is not a
        // transactional guarantee across the remote network or a promise of exactly-once.
        CareReminderTarget again = transactions.execute(tx -> eligibleTarget(delivery, day));
        String outcome;
        if (again == null || !again.equals(target)) {
            outcome = "SUPPRESSED";
        } else {
            String message = "DuriCare · Nhắc rà soát lịch chăm sóc · " + day
                    + "\nCó công việc đến hạn. Mở DuriCare để kiểm tra điều kiện trước khi thực hiện. "
                    + "Đây chưa phải xác nhận đã bón hoặc đã tưới.";
            try {
                outcome = transport.send(target, message).equals("SENT") ? "SENT" : "UNKNOWN";
            } catch (RuntimeException uncertain) {
                outcome = "UNKNOWN";
            }
        }
        String state = outcome;
        transactions.executeWithoutResult(tx -> outbox.finish(id, fence, state));
    }

    private CareReminderTarget eligibleTarget(Map<String, Object> delivery, LocalDate day) {
        long zone = CarePlanRepository.number(delivery, "zone_id");
        long actor = CarePlanRepository.number(delivery, "actor_id");
        var task = store.task(CarePlanRepository.uuid(delivery, "task_id"), zone, false);
        if (!task.get("state").equals("SCHEDULED")
                || !Objects.equals(task.get("schedule_generation"), delivery.get("schedule_generation"))
                || !day.toString().equals(delivery.get("local_date").toString())
                || store.subscription(actor, zone).filter(p -> Boolean.TRUE.equals(p.get("enabled"))).isEmpty()
                || eligibility.inspect(task).get("state").asString().equals("HOLD")) {
            return null;
        }
        var target = transport.current(actor, CarePlanRepository.number(task, "farm_id"), zone);
        return target.filter(t -> t.bindingGeneration() == CarePlanRepository.number(delivery, "binding_generation"))
                .orElse(null);
    }

    public String lastState() {
        return lastState;
    }

    public Instant lastRun() {
        return lastRun;
    }
    public void status(CareWorkerStatus status) {
        this.status = status;
    }

}
