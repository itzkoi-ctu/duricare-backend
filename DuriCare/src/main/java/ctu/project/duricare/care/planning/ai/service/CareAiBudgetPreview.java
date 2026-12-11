package ctu.project.duricare.care.planning.ai.service;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.Map;

import ctu.project.duricare.care.planning.dto.CareActor;
import ctu.project.duricare.care.planning.dto.CareBudgetCandidate;
import ctu.project.duricare.care.planning.dto.CareBudgetPreview;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.care.planning.service.CareBudgetPreviewService;
import ctu.project.duricare.care.planning.service.CareValue;

/** Enriches GET only, outside immutable result/context hashes and without model dispatch. */
final class CareAiBudgetPreview {
    private final CareAiContextCollector collector;
    private final CareAiReadChecks readChecks;
    private final Clock clock;

    CareAiBudgetPreview(CareAiContextCollector collector, CareAiKnowledgePort knowledge, CareAiWeatherPort weather,
            Clock clock) {
        this.collector = collector;
        this.readChecks = new CareAiReadChecks(collector, knowledge, weather);
        this.clock = clock;
    }

    CareBudgetPreview read(CareActor actor, Map<String, Object> row) {
        var scope = new CareBudgetPreview.Scope(Long.toString(actor.id()), row.get("farm_id").toString(),
                row.get("zone_id").toString());
        var binding = new CareBudgetPreview.Candidate("AI_PROPOSAL", row.get("proposal_id").toString(),
                row.get("version").toString(), (String) row.get("context_hash"), (String) row.get("result_hash"), null);
        CareBudgetPreviewService preview = collector.budgetPreview();
        try {
            if (row.get("payload_redacted_at") != null) {
                return preview.rejected(scope, binding, "CPB_REDACTED", "ADOPT_DRAFT");
            }
            if (row.get("result_document") == null) {
                return preview.empty(scope, binding, "NOT_APPLICABLE", "CPB_CANDIDATE_NOT_READY", null);
            }
            var result = CarePlanRepository.json(row, "result_document");
            var draft = result.get("normalizedDraft");
            if (draft == null || !draft.path("numeric").asBoolean()) {
                return preview.empty(scope, binding, "NOT_APPLICABLE", "CPB_NOT_NUMERIC", null);
            }
            if (!"VALIDATED_DRAFT".equals(row.get("state"))) {
                return "EXPIRED".equals(row.get("state"))
                        ? preview.rejected(scope, binding, "CPB_EXPIRED", "ADOPT_DRAFT")
                        : preview.empty(scope, binding, "NOT_APPLICABLE", "CPB_CANDIDATE_NOT_READY", null);
            }
            if (row.get("expires_at") == null
                    || !((Timestamp) row.get("expires_at")).toInstant().isAfter(clock.instant())) {
                return preview.rejected(scope, binding, "CPB_EXPIRED", "ADOPT_DRAFT");
            }
            if (row.get("context_document") == null) {
                return preview.rejected(scope, binding, "CPB_REDACTED", "ADOPT_DRAFT");
            }
            var context = CarePlanRepository.json(row, "context_document");
            var request = CarePlanRepository.json(row, "request_document");
            if (!context.path("request").equals(request)
                    || !CareAiProtocol.hash("CCP-AI-REQUEST-1", request).equals(row.get("request_hash"))
                    || !CareAiProtocol.hash("CCP-AI-CONTEXT-1", context).equals(row.get("context_hash"))
                    || !CareAiProtocol.hash("CCP-AI-RESULT-1", result).equals(row.get("result_hash"))) {
                return preview.rejected(scope, binding, "CPB_STALE_CONTEXT", "ADOPT_DRAFT");
            }
            var input = new CareBudgetCandidate(binding, draft, CareValue.uuid(context, "profileRevisionId"),
                    CareValue.text(context, "profileHash", 64), CareValue.uuid(context, "cycleId"),
                    CareValue.version(context, "cycleVersion", false),
                    CareValue.version(context, "historyEpoch", true), CareValue.uuid(context, "envelopeId"),
                    CareValue.text(context, "envelopeHash", 64));
            long zone = CarePlanRepository.number(row, "zone_id");
            return preview.inspect(scope, input, null, () -> {
                try {
                    readChecks.validateRead(zone, context);
                    var repeated = new CareAiProposalValidator(clock).validate(result.get("candidate"), context);
                    if (!repeated.get("normalizedDraft").equals(draft)) {
                        throw CareBudgetPreviewService.failure("CPB_RECIPE_INVALID");
                    }
                } catch (CareAiFailure failure) {
                    throw new CarePlanFailure(failure.status(),
                            CareBudgetPreviewService.reason(failure.getMessage()));
                }
            });
        } catch (CarePlanFailure failure) {
            if (failure.status() == 403 || failure.status() == 404) {
                throw failure;
            }
            return preview.rejected(scope, binding, failure.getMessage(), "ADOPT_DRAFT");
        } catch (IllegalArgumentException | NullPointerException malformed) {
            return preview.rejected(scope, binding, "CPB_UNSUPPORTED_CANDIDATE", "ADOPT_DRAFT");
        }
    }
}
