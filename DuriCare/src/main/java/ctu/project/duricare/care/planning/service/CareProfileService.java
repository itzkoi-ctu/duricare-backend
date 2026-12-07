package ctu.project.duricare.care.planning.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.dto.CareActor;
import ctu.project.duricare.care.planning.dto.CareCommand;
import ctu.project.duricare.care.planning.dto.Nutrients;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.farm.enums.GrowthStage;

public final class CareProfileService {
    private final CarePlanRepository repository;
    private final FertilizerDoseCalculator calculator;
    private final Clock clock;

    public CareProfileService(CarePlanRepository repository, FertilizerDoseCalculator calculator, Clock clock) {
        this.repository = repository;
        this.calculator = calculator;
        this.clock = clock;
    }

    public JsonNode set(CareActor actor, CareCommand command) {
        JsonNode p = command.payload();
        long expected = CareValue.version(p, "expectedVersion", true);
        var current = repository.profile(command.zoneId());
        long version = current.map(row -> CarePlanRepository.number(row, "revision")).orElse(0L);
        if (version != expected) {
            throw CarePlanFailure.conflict("CCP_STALE_VERSION");
        }
        long count = CareValue.version(p, "treeCount", false);
        if (count > 100000 || !CareValue.bool(p, "homogeneousConfirmed")) {
            throw new CarePlanFailure(422, "CCP_NEEDS_INPUT");
        }
        CareValue.text(p, "variety", 160);
        if (CareValue.date(p, "plantingDate").isAfter(LocalDate.now(clock.withZone(CareExecutionService.ZONE)))) {
            throw CarePlanFailure.invalid("plantingDate");
        }
        try {
            GrowthStage.valueOf(CareValue.text(p, "growthStage", 32));
        } catch (IllegalArgumentException invalid) {
            throw CarePlanFailure.invalid("growthStage");
        }
        if (!p.get("evidenceRefs").isArray() || p.get("evidenceRefs").size() > 20) {
            throw CarePlanFailure.invalid("evidenceRefs");
        }
        var cycle = repository.cycle(command.zoneId(), true);
        if (cycle.isPresent()) {
            JsonNode document = CarePlanRepository.json(cycle.get(), "document");
            if (document.hasNonNull("frozenProfile")) {
                var old = document.get("frozenProfile");
                for (String field : Set.of("treeCount", "variety", "plantingDate")) {
                    if (!old.get(field).equals(p.get(field))) {
                        throw CarePlanFailure.conflict("CCP_STALE_CONTEXT");
                    }
                }
            }
        }
        UUID id = UUID.randomUUID();
        long next = CareValue.next(version);
        var snapshot = (ObjectNode) p.deepCopy();
        snapshot.remove("expectedVersion");
        String hash = CareCommandCodec.hash("CCP-PROFILE-1\n" + CareCommandCodec.canonical(snapshot));
        repository.insert("ccp_profile_revision",
                Map.of("id", id, "zone_id", command.zoneId(), "revision", next, "tree_count", count, "snapshot",
                        snapshot, "snapshot_hash", hash, "created_by", actor.id(), "created_at", clock.instant()));
        return CarePlanDocuments.object().put("profileRevisionId", id.toString()).put("version", Long.toString(next))
                .put("profileHash", hash).set("profile", snapshot);
    }

    public JsonNode reconcile(CareCommand command) {
        JsonNode p = command.payload();
        var existing = repository.cycle(command.zoneId(), true);
        long expected = CareValue.version(p, "expectedCycleVersion", true);
        if (existing.isPresent()) {
            CarePlanRepository.expected(existing.get(), expected);
        } else if (expected != 0) {
            throw CarePlanFailure.conflict("CCP_STALE_VERSION");
        }
        UUID profileId = CareValue.uuid(p, "profileRevisionId");
        var profile = repository.profile(profileId, command.zoneId());
        if (!repository.profile(command.zoneId()).orElseThrow().get("id").equals(profileId)) {
            throw CarePlanFailure.conflict("CCP_STALE_CONTEXT");
        }
        LocalDate start = CareValue.date(p, "startDate"), end = CareValue.date(p, "endDate");
        if (!start.plusYears(1).equals(end)) {
            throw CarePlanFailure.invalid("endDate");
        }
        long epoch = existing.map(row -> CarePlanRepository.number(row, "history_epoch")).orElse(0L);
        if (epoch != CareValue.version(p, "reviewedHistoryEpoch", true)) {
            throw CarePlanFailure.conflict("CCP_HISTORY_UNRECONCILED");
        }
        JsonNode applications = p.get("effectiveApplications");
        if (!applications.isArray() || applications.size() > 100
                || CareValue.bool(p, "knownNoApplications") != applications.isEmpty()) {
            throw CarePlanFailure.invalid("effectiveApplications");
        }
        Nutrients baseline = Nutrients.ZERO;
        var ids = new HashSet<UUID>();
        for (JsonNode application : applications) {
            CareCommandCodec.exact(application,
                    Set.of("applicationId", "performedDate", "treeCount", "products", "evidenceReference"));
            if (!ids.add(CareValue.uuid(application, "applicationId"))) {
                throw CarePlanFailure.invalid("applicationId");
            }
            LocalDate day = CareValue.date(application, "performedDate");
            if (day.isBefore(start) || !day.isBefore(end)
                    || day.isAfter(LocalDate.now(clock.withZone(CareExecutionService.ZONE)))) {
                throw CarePlanFailure.invalid("performedDate");
            }
            CareValue.text(application, "evidenceReference", 2000);
            baseline = baseline.plus(calculator.calculate(CarePlanDocuments.products(application.get("products")),
                    CareValue.version(application, "treeCount", false)).total());
        }
        ObjectNode document = existing.map(row -> (ObjectNode) CarePlanRepository.json(row, "document").deepCopy())
                .orElseGet(CarePlanDocuments::object);
        if (document.has("baselineTotal")
                && CarePlanDocuments.nutrients(document.get("baselineTotal")).exceeds(baseline)) {
            throw CarePlanFailure.conflict("CCP_HISTORY_UNRECONCILED");
        }
        if (document.hasNonNull("frozenProfile")) {
            var frozen = document.get("frozenProfile");
            var proposed = CarePlanRepository.json(profile, "snapshot");
            for (String field : Set.of("treeCount", "variety", "plantingDate")) {
                if (!frozen.get(field).equals(proposed.get(field))) {
                    throw CarePlanFailure.conflict("CCP_STALE_CONTEXT");
                }
            }
        }
        document.set("baselineTotal", CarePlanDocuments.nutrients(baseline));
        document.set("baselineApplications", applications.deepCopy());
        document.put("baselineHumanDeclared", true);
        UUID cycleId = existing.map(row -> CarePlanRepository.uuid(row, "id")).orElseGet(UUID::randomUUID);
        long next = CareValue.next(expected);
        var values = new LinkedHashMap<String, Object>();
        values.put("version", next);
        values.put("profile_revision_id", profileId);
        values.put("history_epoch", epoch);
        values.put("reconciled_epoch", epoch);
        values.put("state", "OPEN");
        values.put("document", document);
        if (existing.isEmpty()) {
            values.putAll(Map.of("id", cycleId, "zone_id", command.zoneId(), "farm_id", command.farmId(), "start_date",
                    start, "end_date", end));
            repository.insert("ccp_cycle", values);
        } else {
            if (!existing.get().get("start_date").toString().equals(start.toString())
                    || !existing.get().get("end_date").toString().equals(end.toString())) {
                throw CarePlanFailure.conflict("CCP_CYCLE_OVERLAP");
            }
            repository.update("ccp_cycle", cycleId, values);
        }
        return CarePlanDocuments.object().put("cycleId", cycleId.toString()).put("version", Long.toString(next))
                .put("historyEpoch", Long.toString(epoch)).put("state", "OPEN")
                .set("baselineTotal", CarePlanDocuments.nutrients(baseline));
    }
}
