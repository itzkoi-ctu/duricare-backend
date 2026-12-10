package ctu.project.duricare.care.planning.ai.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.ai.config.CareAiSettings;
import ctu.project.duricare.care.planning.ai.repository.CareAiCatalog;
import ctu.project.duricare.care.planning.ai.repository.CareAiProposalRepository;
import ctu.project.duricare.care.planning.dto.CareActor;
import ctu.project.duricare.care.planning.dto.CareCommand;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.care.planning.service.CareAiPlanSupport;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CareBudgetPreviewService;
import ctu.project.duricare.care.planning.service.CareDraftService;
import ctu.project.duricare.care.planning.service.CarePlanDocuments;
import ctu.project.duricare.care.planning.service.CareValue;

/** Called inside the existing authorized care command transaction, before its immutable receipt is recorded. */
public final class CareAiAdoptionService implements CareAiPlanSupport {
    private final CarePlanRepository care;
    private final CareAiProposalRepository jobs;
    private final CareAiContextCollector collector;
    private final CareAiKnowledgePort knowledge;
    private final CareAiSettings settings;
    private final CareAiWeatherPort weather;
    private final CareDraftService drafts;
    private final Clock clock;
    private Supplier<String> workerState = () -> "NOT_STARTED";

    public CareAiAdoptionService(CarePlanRepository care, CareAiContextCollector collector,
            CareAiKnowledgePort knowledge, CareAiSettings settings, CareDraftService drafts, Clock clock,
            CareAiWeatherPort weather) {
        this.care = care;
        this.jobs = new CareAiProposalRepository(care);
        this.collector = collector;
        this.knowledge = knowledge;
        this.settings = settings;
        this.drafts = drafts;
        this.clock = clock;
        this.weather = weather;
    }

    @Override
    public JsonNode adopt(CareActor actor, CareCommand command) {
        CareAiCatalog.verify(care);
        var p = command.payload();
        var cycle = care.cycle(command.zoneId(), true).orElseThrow(() -> new CareAiFailure(422, "CCPA_NEEDS_INPUT"));
        CarePlanRepository.expected(cycle, CareValue.version(p, "expectedCycleVersion", false));
        var id = CareValue.uuid(p, "proposalId");
        var row = jobs.find(actor.id(), id, true).orElseThrow(() -> new CareAiFailure(404, "not_found"));
        if (CarePlanRepository.number(row, "farm_id") != command.farmId()
                || CarePlanRepository.number(row, "zone_id") != command.zoneId()) {
            throw new CareAiFailure(404, "not_found");
        }
        if ("ADOPTED".equals(row.get("state"))) {
            throw new CareAiFailure(409, "CCPA_ALREADY_ADOPTED");
        }
        if (!"VALIDATED_DRAFT".equals(row.get("state")) || row.get("expires_at") == null
                || !((Timestamp) row.get("expires_at")).toInstant().isAfter(clock.instant())) {
            throw new CareAiFailure(409, "CCPA_EXPIRED");
        }
        if (CarePlanRepository.number(row, "version") != CareValue.version(p, "expectedProposalVersion", false)
                || !row.get("result_hash").equals(CareValue.text(p, "resultHash", 64))
                || !row.get("context_hash").equals(CareValue.text(p, "contextHash", 64))) {
            throw new CareAiFailure(409, "CCPA_STALE_CONTEXT");
        }
        UUID planId = CareValue.uuid(p, "planId");
        if (CareValue.version(p, "expectedPlanVersion", true) != 0
                || care.optionalPlan(planId, command.zoneId()).isPresent()) {
            throw new CareAiFailure(409, "CCPA_STALE_CONTEXT");
        }
        JsonNode context = CarePlanRepository.json(row, "context_document");
        JsonNode result = CarePlanRepository.json(row, "result_document");
        if (!CareAiProtocol.hash("CCP-AI-CONTEXT-1", context).equals(row.get("context_hash"))
                || !CareAiProtocol.hash("CCP-AI-RESULT-1", result).equals(row.get("result_hash"))) {
            throw new CareAiFailure(503, "CCPA_SCHEMA_NOT_READY");
        }
        requireFresh(command.zoneId(), context);
        var repeated = new CareAiProposalValidator(clock).validate(result.get("candidate"), context);
        if (!repeated.get("normalizedDraft").equals(result.get("normalizedDraft"))) {
            throw new CareAiFailure(422, "CCPA_VALIDATION_FAILED");
        }
        return knowledge.admit(context.get("sources"), () -> {
            var snapshot = (ObjectNode) result.get("normalizedDraft").deepCopy();
            var profileRow = care.profile(command.zoneId()).orElseThrow();
            snapshot.put("planId", planId.toString()).put("farmId", Long.toString(command.farmId()))
                    .put("zoneId", Long.toString(command.zoneId())).put("cycleId", cycle.get("id").toString())
                    .put("profileRevisionId", profileRow.get("id").toString())
                    .put("profileHash", profileRow.get("snapshot_hash").toString())
                    .put("contextHistoryEpoch", cycle.get("history_epoch").toString())
                    .put("treesHash", drafts.treesHash(command.zoneId()));
            snapshot.set("profile", context.get("profile").deepCopy());
            var anchor = CarePlanDocuments.object().put("factsHash", context.get("factsHash").asString())
                    .put("weatherHash", context.get("weatherHash").asString())
                    .put("weatherAsOf", context.get("weatherAsOf").asString());
            var requestAnchor = (ObjectNode) context.get("request").deepCopy();
            requestAnchor.remove("objective");
            requestAnchor.remove("operationId");
            anchor.set("request", requestAnchor);
            if (context.has("revalidation")) {
                anchor.set("revalidation", context.get("revalidation").deepCopy());
            }
            var sourceAnchors = CareCommandCodec.JSON.createArrayNode();
            for (var source : context.get("sources")) {
                sourceAnchors.add(CarePlanDocuments.object().set("reference", source.get("reference").deepCopy()));
            }
            anchor.set("sources", sourceAnchors);
            snapshot.set("aiContext", anchor);
            snapshot.put("aiProposalId", id.toString()).put("aiResultHash", row.get("result_hash").toString());
            snapshot.set("ruleRevisionId", context.get("envelopeId").deepCopy());
            if (snapshot.path("numeric").asBoolean()) {
                snapshot.put("ruleArtifactHash", context.get("envelopeHash").asString());
            }
            for (var node : snapshot.get("tasks")) {
                ((ObjectNode) node).put("taskId", UUID.randomUUID().toString());
            }
            String draftHash = CareAiProtocol.hash("CCP-DRAFT-1", snapshot);
            UUID revision = UUID.randomUUID();
            care.insert("ccp_plan", Map.of("id", planId, "zone_id", command.zoneId(), "farm_id", command.farmId(),
                    "cycle_id", cycle.get("id"), "version", 1L, "current_revision_id", revision, "state", "DRAFT"));
            var revisionRow = new LinkedHashMap<String, Object>();
            revisionRow.putAll(Map.of("id", revision, "plan_id", planId, "number", 1L, "zone_id", command.zoneId(),
                    "profile_revision_id", profileRow.get("id"), "context_history_epoch", cycle.get("history_epoch"),
                    "snapshot", snapshot, "draft_hash", draftHash));
            revisionRow.put("rule_revision_id",
                    snapshot.path("numeric").asBoolean()
                            ? UUID.fromString(context.get("envelopeId").asString())
                            : null);
            care.insert("ccp_plan_revision", revisionRow);
            jobs.transition(row, "ADOPTED", clock.instant(), null, null, null);
            jobs.adopt(actor.id(), id, command.farmId(), command.zoneId(), row.get("result_hash").toString(),
                    row.get("context_hash").toString(), planId, command.operationId(), command.requestHash(),
                    clock.instant());
            return CarePlanDocuments.object().put("planId", planId.toString()).put("version", "1")
                    .put("proposalId", id.toString())
                    .put("proposalVersion", Long.toString(CarePlanRepository.number(row, "version") + 1))
                    .put("cycleVersion", cycle.get("version").toString()).put("draftHash", draftHash)
                    .put("state", "DRAFT").set("snapshot", snapshot);
        });
    }

    private void requireFresh(long zone, JsonNode context) {
        new CareAiReadChecks(collector, knowledge, weather).requireFresh(zone, context);
    }

    @Override
    public void validateRead(long zone, JsonNode snapshot) {
        if (snapshot.has("aiContext")) {
            CareAiCatalog.verify(care);
            try {
                new CareAiReadChecks(collector, knowledge, weather).validateRead(zone, snapshot.get("aiContext"));
            } catch (CareAiFailure failure) {
                throw new CarePlanFailure(failure.status(), CareBudgetPreviewService.reason(failure.getMessage()));
            }
        }
    }

    @Override
    public void validateActivation(long zone, JsonNode snapshot) {
        if (snapshot.has("aiContext")) {
            CareAiCatalog.verify(care);
            requireFresh(zone, snapshot.get("aiContext"));
            knowledge.admit(snapshot.get("aiContext").get("sources"), () -> null);
        }
    }

    public void workerState(Supplier<String> state) {
        this.workerState = state;
    }

    @Override
    public JsonNode capabilities() {
        return CarePlanDocuments.object().put("enabled", settings.enabled()).put("contractVersion", "CCP-AI-1")
                .put("workerState", workerState.get())
                .put("newAdmissionReady", settings.enabled() && !"STORE_OR_GATE_UNAVAILABLE".equals(workerState.get()))
                .put("maxWindowDays", "30").put("maxTasks", "20")
                .put("maxActorJobsPerUtcDay", Integer.toString(settings.maxActorJobsPerUtcDay()))
                .put("maxGlobalJobsPerUtcDay", "50").put("maxConcurrentJobs", "1").put("proposalTtlSeconds", "1800")
                .put("readbackWhenOff", true);
    }
}
