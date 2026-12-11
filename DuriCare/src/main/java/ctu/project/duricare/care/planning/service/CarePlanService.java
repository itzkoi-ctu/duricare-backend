package ctu.project.duricare.care.planning.service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import org.springframework.dao.DataAccessException;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.config.CarePlanSettings;
import ctu.project.duricare.care.planning.dto.CareCommand;
import ctu.project.duricare.care.planning.dto.CareBudgetPreview;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;

public final class CarePlanService implements ICarePlanService {
    private final CarePlanRepository repository;
    private final CarePlanAccess access;
    private final CarePlanSettings settings;
    private final TransactionTemplate transactions;
    private final CareProfileService profiles;
    private final CareDraftService drafts;
    private final CarePlanAcceptanceService acceptance;
    private final CareExecutionService executions;
    private final CareEligibilityService eligibility;
    private final Clock clock;
    private final CareRuleService ruleService;
    private CareAiPlanSupport aiSupport;
    private CareWorkerStatus workerStatus = new CareWorkerStatus();

    public CarePlanService(CarePlanRepository repository, CarePlanAccess access, CarePlanSettings settings,
            TransactionTemplate transactions, CareProfileService profiles, CareDraftService drafts,
            CarePlanAcceptanceService acceptance, CareExecutionService executions, CareEligibilityService eligibility,
            Clock clock, CareRuleService ruleService) {
        this.repository = repository;
        this.access = access;
        this.settings = settings;
        this.transactions = transactions;
        this.profiles = profiles;
        this.drafts = drafts;
        this.acceptance = acceptance;
        this.executions = executions;
        this.eligibility = eligibility;
        this.clock = clock;
        this.ruleService = ruleService;
    }

    private <T> T run(long farm, Long zone, boolean write, boolean featureRequired, Supplier<T> action) {
        try {
            // No schema, flag or receipt result before resource authorization.
            access.authorize(farm, zone, false);
            if (featureRequired && !settings.enabled()) {
                throw new CarePlanFailure(503, "CCP_DISABLED");
            }
            return transactions.execute(status -> {
                access.authorize(farm, zone, write);
                return action.get();
            });
        } catch (DataAccessException | TransactionException unavailable) {
            var failure = new CarePlanFailure(503, "CCP_STORE_UNAVAILABLE");
            failure.initCause(unavailable);
            throw failure;
        }
    }

    @Override
    public JsonNode capabilities(long farm) {
        return run(farm, null, false, false,
                () -> CarePlanDocuments.object().set("aiProposal",
                        aiSupport == null ? CarePlanDocuments.object().put("enabled", false) : aiSupport.capabilities())
                        .put("enabled", settings.enabled()).put("remindersEnabled", settings.remindersEnabled())
                        .put("maxRequestBytes", "262144").put("maxTasksPerPlan", "100").put("maxPreviewDays", "90")
                        .put("defaultPreviewDays", "30").put("numericRuleApprovalSeparate", true)
                        .set("reminderWorker", workerStatus.view()));
    }

    @Override
    public JsonNode context(long farm, long zone) {
        return snapshot(farm, zone, () -> {
            var view = CarePlanDocuments.object().put("farmId", Long.toString(farm)).put("zoneId", Long.toString(zone))
                    .put("zoneCode", repository.zone(zone, false).get("code").toString())
                    .put("representativeTreeIsNotCensus", true);
            view.set("profile", repository.profile(zone).map(CarePlanDocuments::row)
                    .orElseGet(() -> CareCommandCodec.JSON.nullNode()));
            view.set("cycle", repository.cycle(zone, false).map(CarePlanDocuments::row)
                    .orElseGet(() -> CareCommandCodec.JSON.nullNode()));
            view.set("ledger", new CarePlanReadModels(repository, ruleService, clock).ledger(zone));
            return view;
        });
    }

    @Override
    public JsonNode execute(CareCommand command) {
        return run(command.farmId(), command.zoneId(), true, true, () -> {
            var actor = access.authorize(command.farmId(), command.zoneId(), true);
            var replay = repository.receipt(actor.id(), command.operationId(), command.farmId(), command.zoneId(),
                    command.requestHash());
            if (replay.isPresent()) {
                return replay.get();
            }
            repository.beginCommand(actor.id(), command);
            JsonNode result = switch (command.kind()) {
                case "ADOPT_AI_PROPOSAL" -> {
                    if (aiSupport == null) {
                        throw new CarePlanFailure(503, "CCPA_DISABLED");
                    }
                    yield aiSupport.adopt(actor, command);
                }
                case "SET_PROFILE" -> profiles.set(actor, command);
                case "RECONCILE_CYCLE" -> profiles.reconcile(command);
                case "SAVE_DRAFT" -> drafts.save(command);
                case "ACTIVATE_PLAN", "SUPERSEDE_PLAN" -> acceptance.activate(command);
                case "CANCEL_PLAN" -> acceptance.cancel(command);
                case "SKIP_TASK", "RESCHEDULE_TASK" -> executions.change(command);
                case "COMPLETE_TASK", "CORRECT_EXECUTION" -> executions.complete(actor, command);
                case "SET_REMINDER_PREFERENCE" -> preference(actor.id(), command);
                default -> throw CarePlanFailure.invalid("kind");
            };
            var receipt = CarePlanDocuments.object().put("operationId", command.operationId().toString())
                    .put("kind", command.kind()).put("requestHash", command.requestHash())
                    .put("appliedAt", clock.instant().toString()).put("resultSemantics", "HISTORICAL_OPERATION");
            var versions = CarePlanDocuments.object();
            for (String key : result.propertyNames()) {
                if (key.equals("version") || key.endsWith("Version")) {
                    versions.put(key, result.get(key).asString());
                }
            }
            receipt.set("appliedVersions", versions);
            receipt.set("result", result);
            repository.record(actor.id(), command, receipt, clock.instant());
            return receipt;
        });
    }

    private JsonNode preference(long actor, CareCommand command) {
        long old = repository.subscription(actor, command.zoneId())
                .map(row -> CarePlanRepository.number(row, "version")).orElse(0L);
        if (old != CareValue.version(command.payload(), "expectedVersion", true)) {
            throw CarePlanFailure.conflict("CCP_STALE_VERSION");
        }
        boolean enabled = CareValue.bool(command.payload(), "careReminders");
        long next = CareValue.next(old);
        repository.subscription(actor, command.zoneId(), enabled, next);
        return CarePlanDocuments.object().put("version", Long.toString(next)).put("careReminders", enabled)
                .put("deliveryGateEnabled", settings.enabled() && settings.remindersEnabled());
    }

    @Override
    public JsonNode receipt(long farm, long zone, UUID operation) {
        return run(farm, zone, false, true,
                () -> repository.receipt(access.authorize(farm, zone, false).id(), operation, farm, zone, null)
                        .orElseThrow(() -> new CarePlanFailure(404, "not_found")));
    }

    @Override
    public JsonNode plans(long farm, long zone, UUID after, int limit) {
        return page("plans", farm, zone, after, limit, null, null);
    }

    @Override
    public JsonNode tasks(long farm, long zone, UUID after, int limit, LocalDate from, LocalDate to) {
        if (from == null || to == null || from.isAfter(to) || ChronoUnit.DAYS.between(from, to) >= 90) {
            throw CarePlanFailure.invalid("window");
        }
        return page("tasks", farm, zone, after, limit, from, to);
    }

    private JsonNode page(String kind, long farm, long zone, UUID after, int limit, LocalDate from, LocalDate to) {
        if (limit < 1 || limit > 50) {
            throw CarePlanFailure.invalid("limit");
        }
        return run(farm, zone, false, true, () -> {
            var rows = repository.page(kind, farm, zone, after, from, to, limit);
            var items = CareCommandCodec.JSON.createArrayNode();
            for (int i = 0; i < Math.min(limit, rows.size()); i++) {
                items.add(CarePlanDocuments.row(rows.get(i)));
            }
            var result = CarePlanDocuments.object().put("farmId", Long.toString(farm)).put("zoneId",
                    Long.toString(zone));
            result.set("items", items);
            result.put("hasMore", rows.size() > limit);
            if (rows.size() > limit) {
                result.put("nextAfterId", CareCursor.encode(kind, farm, zone, (UUID) rows.get(limit - 1).get("id")));
            } else {
                result.putNull("nextAfterId");
            }
            return result;
        });
    }

    @Override
    public JsonNode plan(long farm, long zone, UUID id) {
        return plan(farm, zone, id, null);
    }

    @Override
    public JsonNode plan(long farm, long zone, UUID id, UUID replacingPlanId) {
        if (zone == 0) {
            return plan(farm, resourceZone("ccp_plan", farm, id), id, replacingPlanId);
        }
        return snapshot(farm, zone, () -> {
            var plan = repository.plan(id, zone, false);
            var revision = repository.revision(CarePlanRepository.uuid(plan, "current_revision_id"));
            var result = CarePlanDocuments.object();
            result.set("head", CarePlanDocuments.row(plan));
            result.set("revision", CarePlanDocuments.row(revision));
            var tasks = CareCommandCodec.JSON.createArrayNode();
            repository.tasks(id).forEach(task -> tasks.add(CarePlanDocuments.row(task)));
            result.set("tasks", tasks);
            var scope = new CareBudgetPreview.Scope(Long.toString(access.authorize(farm, zone, false).id()),
                    Long.toString(farm), Long.toString(zone));
            var preview = new CareBudgetPreviewService(repository, ruleService, clock)
                    .plan(scope, plan, revision, replacingPlanId, () -> {
                        var draft = CarePlanRepository.json(revision, "snapshot");
                        if (draft.hasNonNull("aiContext")) {
                            if (aiSupport == null) {
                                throw CareBudgetPreviewService.failure("CPB_READ_UNAVAILABLE");
                            }
                            aiSupport.validateRead(zone, draft);
                        }
                    });
            return result.set("prospectiveBudget", CareCommandCodec.JSON.valueToTree(preview));
        });
    }

    @Override
    public JsonNode eligibility(long farm, long zone, UUID id) {
        if (zone == 0) {
            return eligibility(farm, resourceZone("ccp_task", farm, id), id);
        }
        return run(farm, zone, false, true, () -> eligibility.inspect(repository.task(id, zone, false)));
    }

    @Override
    public JsonNode reminder(long farm, long zone) {
        return run(farm, zone, false, true, () -> {
            long actor = access.authorize(farm, zone, false).id();
            var row = repository.subscription(actor, zone);
            return CarePlanDocuments.object().put("zoneId", Long.toString(zone))
                    .put("version", row.map(value -> value.get("version").toString()).orElse("0"))
                    .put("careReminders", row.map(value -> Boolean.TRUE.equals(value.get("enabled"))).orElse(false));
        });
    }

    @Override
    public JsonNode rules(long farm, long zone, UUID after, int limit) {
        if (limit < 1 || limit > 50) {
            throw CarePlanFailure.invalid("limit");
        }
        return run(farm, zone, false, true, () -> {
            var items = CareCommandCodec.JSON.createArrayNode();
            var rows = repository.rules(after, limit);
            for (int i = 0; i < Math.min(rows.size(), limit); i++) {
                var row = rows.get(i);
                var profile = repository.profile(zone);
                if (profile.isEmpty()) {
                    continue;
                }
                try {
                    ruleService.require((UUID) row.get("id"), CarePlanRepository.json(profile.get(), "snapshot"),
                            LocalDate.now(clock.withZone(CareExecutionService.ZONE)));
                } catch (CarePlanFailure unavailableOrInapplicable) {
                    continue;
                }
                items.add(CarePlanDocuments.object().put("ruleRevisionId", row.get("id").toString())
                        .put("ruleKey", row.get("rule_key").toString()).put("version", row.get("revision").toString())
                        .put("reviewState", row.get("review_state").toString()));
            }
            var result = CarePlanDocuments.object().put("hasMore", rows.size() > limit);
            result.set("items", items);
            if (rows.size() > limit) {
                result.put("nextAfterId", CareCursor.encode("rules", farm, zone, (UUID) rows.get(limit - 1).get("id")));
            } else {
                result.putNull("nextAfterId");
            }
            return result;
        });
    }

    private <T> T snapshot(long farm, long zone, Supplier<T> action) {
        access.authorize(farm, zone, false);
        if (!settings.enabled()) {
            throw new CarePlanFailure(503, "CCP_DISABLED");
        }
        var read = new TransactionTemplate(transactions.getTransactionManager());
        read.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        read.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        read.setReadOnly(true);
        read.setTimeout(10);
        try {
            return read.execute(status -> {
                access.authorize(farm, zone, false);
                return action.get();
            });
        } catch (DataAccessException | TransactionException unavailable) {
            throw new CarePlanFailure(503, "CCP_STORE_UNAVAILABLE");
        }
    }

    @Override
    public JsonNode ruleDetail(long farm, long zone, UUID id, LocalDate day) {
        return snapshot(farm, zone, () -> new CarePlanReadModels(repository, ruleService, clock).rule(zone, id, day));
    }

    @Override
    public JsonNode executions(long farm, long zone, UUID taskId) {
        return snapshot(farm, zone,
                () -> new CarePlanReadModels(repository, ruleService, clock).executions(zone, taskId));
    }

    private long resourceZone(String table, long farm, UUID id) {
        return run(farm, null, false, true,
                () -> repository
                        .one("SELECT zone_id FROM " + repository.table(table) + " WHERE id=? AND farm_id=?", id, farm)
                        .map(row -> CarePlanRepository.number(row, "zone_id"))
                        .orElseThrow(() -> new CarePlanFailure(404, "not_found")));
    }

    public void aiSupport(CareAiPlanSupport support) {
        this.aiSupport = support;
        acceptance.aiSupport(support);
    }

    public void workerStatus(CareWorkerStatus status) {
        this.workerStatus = status;
    }

}
