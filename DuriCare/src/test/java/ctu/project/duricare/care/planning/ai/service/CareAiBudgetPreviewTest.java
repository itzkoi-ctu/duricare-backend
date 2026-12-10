package ctu.project.duricare.care.planning.ai.service;

import java.sql.Timestamp;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import ctu.project.duricare.care.planning.CareAiTestData;
import ctu.project.duricare.care.planning.dto.CareActor;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.care.planning.service.CareBudgetPreviewService;
import ctu.project.duricare.care.planning.service.CarePlanDocuments;
import ctu.project.duricare.care.planning.service.CareRuleService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CareAiBudgetPreviewTest {
    @ParameterizedTest
    @ValueSource(strings = {"EXPIRED", "REDACTED", "CANCELLED", "PENDING", "NONNUMERIC", "CONTEXT_HASH",
            "RESULT_HASH", "REQUEST_HASH", "REQUEST_MISMATCH"})
    void invalidCandidateCannotBecomeReadyOrCallFreshCapture(String scenario) {
        var store = mock(CarePlanRepository.class);
        var collector = mock(CareAiContextCollector.class);
        var preview = new CareBudgetPreviewService(store, mock(CareRuleService.class), CareAiTestData.CLOCK);
        when(collector.budgetPreview()).thenReturn(preview);
        var adapter = new CareAiBudgetPreview(collector, mock(CareAiKnowledgePort.class),
                (farm, now) -> CarePlanDocuments.object(), CareAiTestData.CLOCK);
        var request = CarePlanDocuments.object().put("farmId", "4");
        var context = CarePlanDocuments.object().set("request", request.deepCopy());
        var draft = CarePlanDocuments.object().put("numeric", true);
        var result = CarePlanDocuments.object().set("normalizedDraft", draft);
        Map<String, Object> row = new HashMap<>();
        row.put("proposal_id", UUID.randomUUID());
        row.put("farm_id", 4L);
        row.put("zone_id", 12L);
        row.put("version", 1L);
        row.put("state", "VALIDATED_DRAFT");
        row.put("expires_at", Timestamp.from(CareAiTestData.CLOCK.instant().plusSeconds(1800)));
        row.put("context_document", context);
        row.put("result_document", result);
        row.put("request_document", request);
        row.put("request_hash", CareAiProtocol.hash("CCP-AI-REQUEST-1", request));
        row.put("context_hash", CareAiProtocol.hash("CCP-AI-CONTEXT-1", context));
        row.put("result_hash", CareAiProtocol.hash("CCP-AI-RESULT-1", result));
        String reason;
        switch (scenario) {
            case "EXPIRED" -> {
                row.put("expires_at", Timestamp.from(CareAiTestData.CLOCK.instant()));
                reason = "CPB_EXPIRED";
            }
            case "REDACTED" -> {
                row.put("payload_redacted_at", Timestamp.from(CareAiTestData.CLOCK.instant()));
                reason = "CPB_REDACTED";
            }
            case "CANCELLED" -> {
                row.put("state", "CANCELLED");
                reason = "CPB_CANDIDATE_NOT_READY";
            }
            case "PENDING" -> {
                row.remove("result_document");
                reason = "CPB_CANDIDATE_NOT_READY";
            }
            case "NONNUMERIC" -> {
                draft.put("numeric", false);
                reason = "CPB_NOT_NUMERIC";
            }
            case "CONTEXT_HASH" -> {
                row.put("context_hash", "f".repeat(64));
                reason = "CPB_STALE_CONTEXT";
            }
            case "RESULT_HASH" -> {
                row.put("result_hash", "f".repeat(64));
                reason = "CPB_STALE_CONTEXT";
            }
            case "REQUEST_HASH" -> {
                row.put("request_hash", "f".repeat(64));
                reason = "CPB_STALE_CONTEXT";
            }
            default -> {
                request.put("farmId", "5");
                reason = "CPB_STALE_CONTEXT";
            }
        }
        var view = adapter.read(new CareActor(7L, "OWNER", 4L, 0L, "owner@test.invalid"), row);
        assertThat(view.status()).isNotEqualTo("READY");
        assertThat(view.reason()).isEqualTo(reason);
        assertThat(view.totals()).isNull();
        verify(collector, never()).capture(anyLong(), any());
    }
}
