package ctu.project.duricare.care.planning.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import tools.jackson.databind.JsonNode;

import ctu.project.duricare.care.planning.dto.CareBudgetCandidate;
import ctu.project.duricare.care.planning.dto.CareBudgetPreview;
import ctu.project.duricare.care.planning.dto.Nutrients;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.repository.CareBudgetReadRepository;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;

/** Caller owns authorization and one read-only snapshot. This service never binds a rule or reserves nutrients. */
public final class CareBudgetPreviewService {
    private final CarePlanRepository store;
    private final CareRuleService rules;
    private final Clock clock;

    public CareBudgetPreviewService(CarePlanRepository store, CareRuleService rules, Clock clock) {
        this.store = store;
        this.rules = rules;
        this.clock = clock;
    }

    public CareBudgetPreview empty(CareBudgetPreview.Scope scope, CareBudgetPreview.Candidate candidate,
            String status, String reason, String operation) {
        return new CareBudgetPreview(CareBudgetPreview.VERSION, clock.instant(), status, reason, operation, null,
                scope, candidate, null, null, null, null, null, null);
    }

    public CareBudgetPreview rejected(CareBudgetPreview.Scope scope, CareBudgetPreview.Candidate candidate,
            String code, String operation) {
        String reason = reason(code);
        if (Set.of("CPB_NOT_NUMERIC", "CPB_CANDIDATE_NOT_READY").contains(reason)) {
            return empty(scope, candidate, "NOT_APPLICABLE", reason, null);
        }
        String status = Set.of("CPB_READ_LIMIT", "CPB_READ_UNAVAILABLE").contains(reason) ? "UNAVAILABLE" : "BLOCKED";
        return empty(scope, candidate, status, reason, operation);
    }

    public CareBudgetPreview plan(CareBudgetPreview.Scope scope, Map<String, Object> head,
            Map<String, Object> revision, UUID replacingId, Runnable freshness) {
        Map<String, Object> replacing = replacingId == null ? null
                : store.plan(replacingId, Long.parseLong(scope.zoneId()), false);
        var binding = new CareBudgetPreview.Candidate("PLAN_DRAFT", head.get("id").toString(),
                head.get("version").toString(), null, null, revision.get("draft_hash").toString());
        try {
            JsonNode draft = CarePlanRepository.json(revision, "snapshot");
            if (!"DRAFT".equals(head.get("state"))) {
                return empty(scope, binding, "NOT_APPLICABLE", "CPB_CANDIDATE_NOT_READY", null);
            }
            if (!draft.path("numeric").asBoolean()) {
                return empty(scope, binding, "NOT_APPLICABLE", "CPB_NOT_NUMERIC", null);
            }
            if (!CareCommandCodec.hash("CCP-DRAFT-1\n" + CareCommandCodec.canonical(draft))
                    .equals(revision.get("draft_hash"))
                    || !head.get("id").toString().equals(draft.path("planId").asString())
                    || !head.get("cycle_id").toString().equals(draft.path("cycleId").asString())
                    || !new CareDraftService(store, rules, new FertilizerDoseCalculator(), clock)
                            .treesHash(Long.parseLong(scope.zoneId())).equals(draft.path("treesHash").asString())) {
                return rejected(scope, binding, "CPB_STALE_CONTEXT", null);
            }
            Long expectedVersion = draft.has("aiContext")
                    ? CareValue.version(draft.get("aiContext").get("request"), "expectedCycleVersion", false) : null;
            var input = new CareBudgetCandidate(binding, draft, CareValue.uuid(draft, "profileRevisionId"),
                    CareValue.text(draft, "profileHash", 64), CareValue.uuid(draft, "cycleId"), expectedVersion,
                    CareValue.version(draft, "contextHistoryEpoch", true), CareValue.uuid(draft, "ruleRevisionId"),
                    CareValue.text(draft, "ruleArtifactHash", 64));
            return inspect(scope, input, replacing, freshness);
        } catch (CarePlanFailure failure) {
            return rejectFailure(scope, binding, failure, null);
        } catch (IllegalArgumentException | NullPointerException malformed) {
            return rejected(scope, binding, "CPB_UNSUPPORTED_CANDIDATE", null);
        }
    }

    public CareBudgetPreview inspect(CareBudgetPreview.Scope scope, CareBudgetCandidate input,
            Map<String, Object> replacement, Runnable freshness) {
        String operation = "AI_PROPOSAL".equals(input.binding().kind()) ? "ADOPT_DRAFT"
                : replacement == null ? "ACTIVATE" : "SUPERSEDE";
        try {
            long zone = Long.parseLong(scope.zoneId());
            JsonNode draft = input.draft();
            if (!draft.path("numeric").asBoolean()) {
                return empty(scope, input.binding(), "NOT_APPLICABLE", "CPB_NOT_NUMERIC", null);
            }
            var profileRow = store.profile(zone).orElseThrow(() -> failure("CPB_PROFILE_MISMATCH"));
            JsonNode profile = CarePlanRepository.json(profileRow, "snapshot");
            var cycle = store.cycle(zone, false).orElseThrow(() -> failure("CPB_HISTORY_UNRECONCILED"));
            requireAnchors(scope, input, profileRow, profile, cycle);
            LocalDate start = CareValue.date(draft, "windowStart"), end = CareValue.date(draft, "windowEnd");
            if (start.isAfter(end) || start.isBefore(LocalDate.parse(cycle.get("start_date").toString()))
                    || !end.isBefore(LocalDate.parse(cycle.get("end_date").toString()))) {
                throw failure("CPB_DATE_NOT_APPLICABLE");
            }
            if (input.ruleRevisionId() == null) {
                throw failure("CPB_RULE_UNAVAILABLE");
            }
            var ruleRow = readRule(input.ruleRevisionId());
            JsonNode artifact = CarePlanRepository.json(ruleRow, "artifact");
            requireRuleHash(input, ruleRow, artifact);
            if (start.isBefore(LocalDate.parse(ruleRow.get("valid_from").toString()))
                    || end.isAfter(LocalDate.parse(ruleRow.get("valid_until").toString()))
                    || LocalDate.now(clock.withZone(CareExecutionService.ZONE))
                            .isAfter(LocalDate.parse(ruleRow.get("valid_until").toString()))) {
                throw failure("CPB_DATE_NOT_APPLICABLE");
            }
            rules.requireRead(input.ruleRevisionId(), profile, start);
            rules.requireRead(input.ruleRevisionId(), profile, end);
            freshness.run();
            long count = CareValue.version(profile, "treeCount", false);
            Nutrients candidate = candidateTotal(input, artifact, count, start, end);
            Nutrients ceiling = CarePlanDocuments.nutrients(artifact.get("ceilingPerTree"))
                    .times(BigDecimal.valueOf(count));
            JsonNode document = CarePlanRepository.json(cycle, "document");
            Nutrients bound = boundCeiling(input, profile, document, ceiling);
            UUID cycleId = CarePlanRepository.uuid(cycle, "id");
            CareBudgetPreview.Replacement replacing = replacement(scope, input, cycleId, replacement);
            var reads = new CareBudgetReadRepository(store);
            if (!"ADOPT_DRAFT".equals(operation) && replacement == null
                    && reads.hasOtherActive(cycleId, UUID.fromString(input.binding().id()))) {
                throw failure("CPB_REPLACEMENT_REQUIRED");
            }
            var ledger = ledger(cycle, replacement);
            Nutrients completed = ledger.completed(), reserved = ledger.reserved(), released = ledger.released();
            var calculated = new CareBudgetCalculator().calculate(completed, reserved, released, candidate, ceiling);
            var totals = new CareBudgetPreview.Totals(amounts(completed), amounts(reserved), amounts(released),
                    amounts(calculated.reservedAfterRelease()), amounts(candidate), amounts(calculated.projected()),
                    amounts(ceiling), bound == null ? null : amounts(bound));
            return new CareBudgetPreview(CareBudgetPreview.VERSION, clock.instant(), "READY", null, operation,
                    bound == null ? "UNBOUND_RULE" : "BOUND_CYCLE", scope, input.binding(),
                    new CareBudgetPreview.Profile(profileRow.get("id").toString(),
                            profileRow.get("snapshot_hash").toString(), Long.toString(count)),
                    new CareBudgetPreview.Cycle(cycleId.toString(), cycle.get("version").toString(),
                            cycle.get("history_epoch").toString(), cycle.get("reconciled_epoch").toString()),
                    new CareBudgetPreview.Rule(ruleRow.get("id").toString(), ruleRow.get("revision").toString(),
                            ruleRow.get("artifact_hash").toString(),
                            CareEnvelopeValidator.variable(artifact) ? CareEnvelopeValidator.VERSION : "CCP-RULE-1"),
                    new CareBudgetPreview.Window(start.toString(), end.toString()), replacing, totals);
        } catch (CarePlanFailure failure) {
            return rejectFailure(scope, input.binding(), failure, operation);
        } catch (IllegalArgumentException | NullPointerException malformed) {
            return rejected(scope, input.binding(), "CPB_RECIPE_INVALID", operation);
        }
    }

    private Map<String, Object> readRule(UUID id) {
        try {
            return store.rule(id);
        } catch (CarePlanFailure failure) {
            if (failure.status() == 404) {
                throw failure("CPB_RULE_UNAVAILABLE");
            }
            throw failure;
        }
    }

    private Ledger ledger(Map<String, Object> cycle, Map<String, Object> replacement) {
        try {
            Nutrients completed = new NutritionLedgerService(store).completed(cycle);
            Nutrients reserved = Nutrients.ZERO, released = Nutrients.ZERO;
            for (var row : store.reserved(CarePlanRepository.uuid(cycle, "id"))) {
                Nutrients amount = CarePlanDocuments.nutrients(CarePlanRepository.json(row, "reservation"));
                reserved = reserved.plus(amount);
                if (replacement != null && row.get("plan_id").equals(replacement.get("id"))) {
                    released = released.plus(amount);
                }
            }
            return new Ledger(completed, reserved, released);
        } catch (CarePlanFailure failure) {
            throw failure("CCP_HISTORY_UNRECONCILED".equals(failure.getMessage())
                    ? "CPB_READ_LIMIT" : "CPB_LEDGER_INCOMPLETE");
        } catch (IllegalArgumentException | NullPointerException malformed) {
            throw failure("CPB_LEDGER_INCOMPLETE");
        }
    }

    private record Ledger(Nutrients completed, Nutrients reserved, Nutrients released) {
    }

    private static void requireAnchors(CareBudgetPreview.Scope scope, CareBudgetCandidate input,
            Map<String, Object> profileRow, JsonNode profile, Map<String, Object> cycle) {
        if (!profileRow.get("id").equals(input.profileRevisionId())
                || !profileRow.get("snapshot_hash").equals(input.profileHash())
                || !profileRow.get("id").equals(cycle.get("profile_revision_id"))
                || !profile.path("homogeneousConfirmed").asBoolean(false)) {
            throw failure("CPB_PROFILE_MISMATCH");
        }
        if (!cycle.get("id").equals(input.cycleId()) || !scope.farmId().equals(cycle.get("farm_id").toString())
                || !scope.zoneId().equals(cycle.get("zone_id").toString())
                || input.expectedCycleVersion() != null
                        && CarePlanRepository.number(cycle, "version") != input.expectedCycleVersion()) {
            throw failure("CPB_STALE_CONTEXT");
        }
        if (!"OPEN".equals(cycle.get("state"))
                || !cycle.get("history_epoch").equals(cycle.get("reconciled_epoch"))
                || CarePlanRepository.number(cycle, "history_epoch") != input.historyEpoch()) {
            throw failure("CPB_HISTORY_UNRECONCILED");
        }
    }

    private static void requireRuleHash(CareBudgetCandidate input, Map<String, Object> row, JsonNode artifact) {
        boolean variable = CareEnvelopeValidator.variable(artifact);
        if (!variable && artifact.has("schemaVersion")
                && !"CCP-RULE-1".equals(artifact.get("schemaVersion").asString())) {
            throw failure("CPB_UNSUPPORTED_CANDIDATE");
        }
        String prefix = variable ? "CCP-ENVELOPE-2\n" : "CCP-RULE-1\n";
        String currentHash = CareCommandCodec.hash(prefix + CareCommandCodec.canonical(artifact));
        if (!input.ruleArtifactHash().equals(row.get("artifact_hash"))
                || !currentHash.equals(row.get("artifact_hash"))) {
            throw failure("CPB_RULE_MISMATCH");
        }
        if (!"APPROVED".equals(row.get("review_state"))) {
            throw failure("CPB_EVIDENCE_UNAVAILABLE");
        }
        if (artifact.path("simulationOnly").asBoolean(false)) {
            throw failure("CPB_RULE_UNAVAILABLE");
        }
    }

    private Nutrients candidateTotal(CareBudgetCandidate input, JsonNode artifact, long count,
            LocalDate start, LocalDate end) {
        JsonNode tasks = input.draft().get("tasks");
        int max = "AI_PROPOSAL".equals(input.binding().kind()) ? 20 : 100;
        CareEnvelopeValidator.boundedArray(tasks, max, false);
        Nutrients total = Nutrients.ZERO;
        int numeric = 0;
        for (JsonNode task : tasks) {
            LocalDate day = CareValue.date(task, "scheduledDate");
            if (day.isBefore(start) || day.isAfter(end)
                    || day.isBefore(LocalDate.now(clock.withZone(CareExecutionService.ZONE)))) {
                throw failure("CPB_DATE_NOT_APPLICABLE");
            }
            Nutrients amount = CarePlanDocuments.nutrients(task.get("reservation"));
            String kind = CareValue.text(task, "kind", 32);
            if ("FERTILIZE".equals(kind)) {
                numeric++;
                if (!input.ruleRevisionId().toString().equals(task.path("ruleRevisionId").asString())
                        || CareValue.version(task, "treeCount", false) != count) {
                    throw failure("CPB_RULE_MISMATCH");
                }
                rules.validateTask(artifact, task, day);
                var calculated = new FertilizerDoseCalculator()
                        .calculate(CarePlanDocuments.products(task.get("products")), count);
                if (!CarePlanDocuments.nutrients(calculated.total()).equals(task.get("reservation"))
                        || !CarePlanDocuments.nutrients(calculated.perTree()).equals(task.get("perTreeNutrients"))
                        || !CareValue.plain(calculated.totalProductGrams())
                                .equals(task.path("totalProductGrams").asString())) {
                    throw failure("CPB_RECIPE_INVALID");
                }
                if (!CareEnvelopeValidator.variable(artifact)) {
                    JsonNode event = rules.event(artifact, task.path("ruleEventId").asString(), day);
                    if (!event.get("products").equals(task.get("products"))
                            || CarePlanDocuments.nutrients(event.get("minimumPerTree")).exceeds(calculated.perTree())
                            || calculated.perTree().exceeds(CarePlanDocuments.nutrients(event.get("maximumPerTree")))) {
                        throw failure("CPB_RECIPE_INVALID");
                    }
                }
            } else if (!Set.of("IRRIGATION_CHECK", "INSPECT", "OTHER").contains(kind)
                    || amount.exceeds(Nutrients.ZERO)) {
                throw failure("CPB_RECIPE_INVALID");
            }
            total = total.plus(amount);
        }
        if (numeric == 0 || !CarePlanDocuments.nutrients(total).equals(input.draft().get("reservationTotal"))) {
            throw failure("CPB_RECIPE_INVALID");
        }
        return total;
    }

    private static Nutrients boundCeiling(CareBudgetCandidate input, JsonNode profile, JsonNode document,
            Nutrients ceiling) {
        boolean bound = document.hasNonNull("ruleRevisionId");
        if (!bound) {
            if (document.hasNonNull("ceilingTotal")) {
                throw failure("CPB_RULE_MISMATCH");
            }
            return null;
        }
        if (!input.ruleRevisionId().toString().equals(document.get("ruleRevisionId").asString())
                || !document.hasNonNull("ceilingTotal")
                || !CarePlanDocuments.nutrients(ceiling).equals(document.get("ceilingTotal"))) {
            throw failure("CPB_RULE_MISMATCH");
        }
        if (!profile.equals(document.get("frozenProfile"))) {
            throw failure("CPB_PROFILE_MISMATCH");
        }
        return ceiling;
    }

    private CareBudgetPreview.Replacement replacement(CareBudgetPreview.Scope scope, CareBudgetCandidate input,
            UUID cycleId, Map<String, Object> row) {
        if (row == null) {
            return null;
        }
        if ("AI_PROPOSAL".equals(input.binding().kind()) || !"ACTIVE".equals(row.get("state"))
                || !cycleId.equals(row.get("cycle_id")) || !scope.farmId().equals(row.get("farm_id").toString())
                || row.get("id").toString().equals(input.binding().id())) {
            throw failure("CPB_REPLACEMENT_MISMATCH");
        }
        var revision = store.revision(CarePlanRepository.uuid(row, "current_revision_id"));
        return new CareBudgetPreview.Replacement(row.get("id").toString(), row.get("version").toString(),
                revision.get("draft_hash").toString());
    }

    private CareBudgetPreview rejectFailure(CareBudgetPreview.Scope scope, CareBudgetPreview.Candidate candidate,
            CarePlanFailure failure, String operation) {
        if (failure.status() == 403 || failure.status() == 404) {
            throw failure;
        }
        return rejected(scope, candidate, failure.getMessage(), operation);
    }

    private static CareBudgetPreview.Amounts amounts(Nutrients value) {
        String n = CareValue.plain(value.n()), p = CareValue.plain(value.p2o5()), k = CareValue.plain(value.k2o());
        String pattern = "(0|[1-9][0-9]{0,18})(\\.[0-9]{0,15}[1-9])?";
        if (!n.matches(pattern) || !p.matches(pattern) || !k.matches(pattern)) {
            throw failure("CPB_LEDGER_INCOMPLETE");
        }
        return new CareBudgetPreview.Amounts(n, p, k);
    }

    public static CarePlanFailure failure(String code) {
        return new CarePlanFailure(422, code);
    }

    public static String reason(String code) {
        if (code != null && Set.of("CPB_NOT_NUMERIC", "CPB_CANDIDATE_NOT_READY", "CPB_EXPIRED", "CPB_REDACTED",
                "CPB_STALE_CONTEXT", "CPB_PROFILE_MISMATCH", "CPB_HISTORY_UNRECONCILED", "CPB_LEDGER_INCOMPLETE",
                "CPB_RULE_UNAVAILABLE", "CPB_RULE_MISMATCH", "CPB_EVIDENCE_UNAVAILABLE", "CPB_DATE_NOT_APPLICABLE",
                "CPB_REPLACEMENT_REQUIRED", "CPB_REPLACEMENT_MISMATCH", "CPB_BUDGET_EXCEEDED", "CPB_RECIPE_INVALID",
                "CPB_READ_LIMIT", "CPB_READ_UNAVAILABLE", "CPB_UNSUPPORTED_CANDIDATE").contains(code)) {
            return code;
        }
        return switch (code == null ? "" : code) {
            case "CCP_BUDGET_EXCEEDED" -> "CPB_BUDGET_EXCEEDED";
            case "CCP_HISTORY_UNRECONCILED" -> "CPB_HISTORY_UNRECONCILED";
            case "CCPA_EXPIRED" -> "CPB_EXPIRED";
            case "CCPA_NO_APPROVED_ENVELOPE" -> "CPB_RULE_UNAVAILABLE";
            case "CCP_STALE_CONTEXT", "CCPA_STALE_CONTEXT", "CCP_STALE_VERSION" -> "CPB_STALE_CONTEXT";
            case "CCP_RULE_NOT_APPLICABLE", "CCPA_WINDOW_OUTSIDE_CYCLE" -> "CPB_DATE_NOT_APPLICABLE";
            case "CCP_NEEDS_AGRONOMIC_REVIEW", "CCPA_EVIDENCE_UNAVAILABLE" -> "CPB_EVIDENCE_UNAVAILABLE";
            case "CCPA_NEEDS_INPUT", "CCP_NEEDS_INPUT" -> "CPB_LEDGER_INCOMPLETE";
            case "CCPA_SCHEMA_NOT_READY", "CCP_SCHEMA_NOT_READY" -> "CPB_READ_UNAVAILABLE";
            default -> "CPB_RECIPE_INVALID";
        };
    }
}
