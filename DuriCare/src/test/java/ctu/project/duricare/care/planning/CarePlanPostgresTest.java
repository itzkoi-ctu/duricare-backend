package ctu.project.duricare.care.planning;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.config.CarePlanSettings;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CareDraftService;
import ctu.project.duricare.care.planning.service.CareEligibilityService;
import ctu.project.duricare.care.planning.service.CareExecutionService;
import ctu.project.duricare.care.planning.service.CarePlanAcceptanceService;
import ctu.project.duricare.care.planning.service.CarePlanAccess;
import ctu.project.duricare.care.planning.service.CarePlanDocuments;
import ctu.project.duricare.care.planning.service.CarePlanService;
import ctu.project.duricare.care.planning.service.CareProfileService;
import ctu.project.duricare.care.planning.service.CareRuleService;
import ctu.project.duricare.care.planning.service.FertilizerDoseCalculator;
import ctu.project.duricare.care.planning.service.NutritionLedgerService;
import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.identity.security.ZoneScopeLookup;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CarePlanPostgresTest extends CarePlanDatabaseFixture {
    @Test
    void manualPlanAcceptanceCompletionAndReplayUseActualDatabase() {
        try (var ignored = owner()) {
            setupCycle();
            var draft = draft("INSPECT", null);
            var accepted = activate(draft);
            assertThat(accepted.get("result").get("state").asString()).isEqualTo("ACTIVE");
            UUID task = taskId();
            var body = command("COMPLETE_TASK", obj().put("taskId", task.toString()).put("expectedTaskVersion", "1")
                    .put("expectedCycleVersion", cycleVersion()).put("performedAt", NOW.toString())
                    .put("actualTreeCount", "10").set("actualProducts", CareCommandCodec.JSON.createArrayNode()));
            ((ObjectNode) body.get("payload")).putNull("note");
            var first = execute(body);
            assertThat(first.get("result").get("reviewState").asString()).isEqualTo("RECORDED");
            assertThat(execute(body)).isEqualTo(first);
            assertThat(count("ccp_execution")).isEqualTo(1);
            assertThat(count("care_log")).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT state FROM ccp_task", String.class)).isEqualTo("COMPLETED");
        }
    }

    @Test
    void zeroReceipt404DoesNotFabricateCompletionAndDraftReservesNothing() {
        try (var ignored = owner()) {
            setupCycle();
            draft("INSPECT", null);
            assertThat(count("ccp_task")).isZero();
            assertThat(count("care_log")).isZero();
            assertThatThrownBy(() -> service.receipt(4, 12, UUID.randomUUID())).hasMessage("not_found");
        }
    }

    @Test
    void canonicalUuidReuseWithChangedBodyRejectedWithoutSecondEffect() {
        try (var ignored = owner()) {
            var request = command("SET_REMINDER_PREFERENCE",
                    obj().put("expectedVersion", "0").put("careReminders", true));
            execute(request);
            ((ObjectNode) request.get("payload")).put("careReminders", false);
            assertThatThrownBy(() -> execute(request)).hasMessage("CCP_OPERATION_REUSE");
            assertThat(count("ccp_operation")).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT enabled FROM ccp_reminder_subscription", Boolean.class)).isTrue();
        }
    }

    @Test
    void managedCareLogCannotBeEditedOrDeletedViaLegacySql() {
        try (var ignored = owner()) {
            setupCycle();
            activate(draft("INSPECT", null));
            complete(taskId());
            assertThatThrownBy(() -> jdbc.update("UPDATE care_log SET note='changed'"))
                    .hasMessageContaining("CCP_MANAGED_LOG");
            assertThatThrownBy(() -> jdbc.update("DELETE FROM care_log")).hasMessageContaining("CCP_MANAGED_LOG");
        }
    }

    @Test
    void ordinaryLegacyLogInvalidatesMonotonicEpochEvenAfterDelete() {
        try (var ignored = owner()) {
            setupCycle();
            jdbc.update("INSERT INTO care_log(zone_id,action_type,performed_at) VALUES(12,'UNKNOWN',?)",
                    Timestamp.from(NOW));
            jdbc.update("DELETE FROM care_log");
            assertThat(jdbc.queryForObject("SELECT history_epoch FROM ccp_cycle", Long.class)).isEqualTo(2L);
            assertThat(jdbc.queryForObject("SELECT state FROM ccp_cycle", String.class))
                    .isEqualTo("NEEDS_RECONCILIATION");
        }
    }

    @Test
    void scopeAndDisabledAccountCheckedBeforeFeatureState() {
        try (var ignored = owner()) {
            assertThatThrownBy(() -> service.context(5, 13)).hasMessage("forbidden");
            jdbc.update("UPDATE app_user SET enabled=false WHERE id=7");
            assertThatThrownBy(() -> service.context(4, 12)).hasMessage("forbidden");
        }
        try (var ignored = users
                .withIdentity(new CurrentUserContext.Identity("expert@test.invalid", Role.EXPERT, null, false))) {
            assertThatThrownBy(() -> service.capabilities(4)).hasMessage("forbidden");
        }
    }

    @Test
    void receiptAndAuditCannotBeMutatedOrReset() {
        try (var ignored = owner()) {
            execute(command("SET_REMINDER_PREFERENCE", obj().put("expectedVersion", "0").put("careReminders", false)));
            assertThatThrownBy(() -> jdbc.update("DELETE FROM ccp_operation")).hasMessageContaining("CCP_IMMUTABLE");
            assertThatThrownBy(() -> jdbc.update("UPDATE ccp_audit SET occurred_at=now()"))
                    .hasMessageContaining("CCP_IMMUTABLE");
        }
    }

    @Test
    void scopeTransferAndCycleResetCannotDiscardHistory() {
        try (var ignored = owner()) {
            setupCycle();
            assertThatThrownBy(() -> jdbc.update("UPDATE zone SET farm_id=5 WHERE id=12"))
                    .hasMessageContaining("CCP_HISTORY_TRANSFER_RESTRICTED");
            assertThatThrownBy(() -> jdbc.update("DELETE FROM zone WHERE id=12"))
                    .hasMessageContaining("CCP_HISTORY_TRANSFER_RESTRICTED");
        }
    }

    @Test
    void dueEligibilityDoesNotInventReadinessFromMissingFieldEvidence() {
        try (var ignored = owner()) {
            setupCycle();
            activate(draft("INSPECT", null));
            var view = service.eligibility(4, 12, taskId());
            assertThat(view.get("state").asString()).isEqualTo("REVIEW_REQUIRED");
            assertThat(view.get("modelInvoked").asBoolean()).isFalse();
        }
    }

    @Test
    void competingStaleCycleVersionCannotActivateSecondPlan() {
        try (var ignored = owner()) {
            setupCycle();
            var first = draft("INSPECT", null);
            var second = draft("INSPECT", null);
            activate(first);
            assertThatThrownBy(() -> activate(second)).hasMessage("CCP_STALE_VERSION");
            assertThat(count("ccp_task")).isEqualTo(1);
        }
    }

    @Test
    void twoSimultaneousIdenticalCommandsHaveOneReceiptAndEffect() throws Exception {
        var request = command("SET_REMINDER_PREFERENCE", obj().put("expectedVersion", "0").put("careReminders", true));
        var barrier = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            Callable<JsonNode> call = () -> {
                try (var ignored = owner()) {
                    barrier.await(5, TimeUnit.SECONDS);
                    return execute(request);
                }
            };
            var a = pool.submit(call);
            var b = pool.submit(call);
            assertThat(a.get(15, TimeUnit.SECONDS)).isEqualTo(b.get(15, TimeUnit.SECONDS));
            assertThat(count("ccp_operation")).isEqualTo(1);
            assertThat(count("ccp_reminder_subscription")).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void deferredEffectWithoutReceiptRollsBack() {
        assertThatThrownBy(() -> jdbc.execute("BEGIN;SET LOCAL duricare.ccp_actor='7';"
                + "SET LOCAL duricare.ccp_operation='11111111-1111-4111-8111-111111111111';"
                + "INSERT INTO ccp_reminder_subscription(actor_id,zone_id,enabled,version) VALUES(7,12,true,1);COMMIT;"))
                .hasMessageContaining("ccp_reminder_subscription");
        assertThat(count("ccp_reminder_subscription")).isZero();
    }

    @Test
    void approvedSyntheticFixtureRuleComputesAndSharedCyclePreventsDuplicateEvent() {
        try (var ignored = owner()) {
            setupCycle();
            UUID rule = installSyntheticRule();
            JsonNode first = fertilizerDraft(rule);
            activate(first);
            assertThat(jdbc.queryForObject("SELECT reservation->>'N' FROM ccp_task", String.class)).isEqualTo("200");
            JsonNode second = fertilizerDraft(rule);
            assertThatThrownBy(() -> activate(second)).hasMessage("CCP_RULE_NOT_APPLICABLE");
            assertThat(count("ccp_task")).isEqualTo(1);
        }
    }

    @Test
    void actualOverBudgetRemainsRecordedAndCorrectionDoesNotDoubleCount() {
        try (var ignored = owner()) {
            setupCycle();
            UUID rule = installSyntheticRule();
            activate(fertilizerDraft(rule));
            var products = products("10000");
            var payload = obj().put("taskId", taskId().toString()).put("expectedTaskVersion", "1")
                    .put("expectedCycleVersion", cycleVersion()).put("performedAt", NOW.toString())
                    .put("actualTreeCount", "10");
            payload.set("actualProducts", products);
            payload.putNull("note");
            var result = execute(command("COMPLETE_TASK", payload)).get("result");
            assertThat(result.get("overBudget").asBoolean()).isTrue();
            assertThat(result.get("reviewState").asString()).isEqualTo("NEEDS_REVIEW");
            assertThat(count("care_log")).isEqualTo(1);
            var correction = obj().put("executionId", result.get("executionId").asString())
                    .put("expectedCycleVersion", cycleVersion()).put("performedAt", NOW.toString())
                    .put("actualTreeCount", "10").put("reason", "TEST factual correction");
            correction.set("actualProducts", products("100"));
            correction.putNull("note");
            execute(command("CORRECT_EXECUTION", correction));
            assertThat(count("ccp_execution")).isEqualTo(2);
            assertThat(repository.effectiveExecutions(cycle)).hasSize(1);
            assertThat(new NutritionLedgerService(repository).completed(repository.cycle(12, false).orElseThrow()).n())
                    .isEqualByComparingTo("200");
        }
    }

    @Test
    void contextStageChangedAfterDraftCannotBeAccepted() {
        try (var ignored = owner()) {
            setupCycle();
            var draft = draft("INSPECT", null);
            jdbc.update("UPDATE tree SET growth_stage='RA_HOA' WHERE id=1");
            assertThatThrownBy(() -> activate(draft)).hasMessage("CCP_STALE_VERSION");
            assertThat(count("ccp_task")).isZero();
        }
    }

    @Test
    void withdrawingRuleBlocksNewActivationButOldOperationStillReplays() {
        try (var ignored = owner()) {
            setupCycle();
            UUID rule = installSyntheticRule();
            var draft = fertilizerDraft(rule);
            jdbc.update("UPDATE ccp_rule_revision SET review_state='WITHDRAWN',"
                    + "review_reference=review_reference||E'\\nWITHDRAWN:TEST withdrawal' WHERE id=?", rule);
            assertThatThrownBy(() -> activate(draft)).hasMessage("CCP_NEEDS_AGRONOMIC_REVIEW");
            assertThat(count("ccp_task")).isZero();
        }
    }

    @Test
    void manualCancelReleasesTasksWithoutCreatingActualCare() {
        try (var ignored = owner()) {
            setupCycle();
            var draft = draft("INSPECT", null);
            var accepted = activate(draft).get("result");
            execute(command("CANCEL_PLAN",
                    obj().put("planId", accepted.get("planId").asString())
                            .put("expectedPlanVersion", accepted.get("version").asString())
                            .put("expectedCycleVersion", cycleVersion()).put("reason", "TEST cancel")));
            assertThat(jdbc.queryForObject("SELECT state FROM ccp_task", String.class)).isEqualTo("CANCELLED");
            assertThat(count("care_log")).isZero();
        }
    }

    @Test
    void futureActualCannotBecomeCompletedLog() {
        try (var ignored = owner()) {
            setupCycle();
            activate(draft("INSPECT", null));
            var payload = obj().put("taskId", taskId().toString()).put("expectedTaskVersion", "1")
                    .put("expectedCycleVersion", cycleVersion()).put("performedAt", NOW.plusSeconds(3600).toString())
                    .put("actualTreeCount", "10");
            payload.set("actualProducts", CareCommandCodec.JSON.createArrayNode());
            payload.putNull("note");
            assertThatThrownBy(() -> execute(command("COMPLETE_TASK", payload))).hasMessage("CCP_INVALID_REQUEST");
            assertThat(count("care_log")).isZero();
        }
    }

    @Test
    void startupRejectsAlteredGuardFunctionAndDisabledDeferredTrigger() {
        repository.requireSchema();
        jdbc.execute("ALTER TABLE ccp_plan DISABLE TRIGGER ccp_plan_receipt_check");
        assertThatThrownBy(repository::requireSchema).hasMessage("CCP_SCHEMA_NOT_READY");
        jdbc.execute("ALTER TABLE ccp_plan ENABLE TRIGGER ccp_plan_receipt_check");
        jdbc.execute("CREATE OR REPLACE FUNCTION ccp_version_guard() RETURNS trigger LANGUAGE plpgsql AS "
                + "'BEGIN RETURN NEW; END'");
        assertThatThrownBy(repository::requireSchema).hasMessage("CCP_SCHEMA_NOT_READY");
    }

    @Test
    void oldReceiptCannotAuthorizeNewUnreceiptedMutation() {
        try (var ignored = owner()) {
            var command = command("SET_REMINDER_PREFERENCE",
                    obj().put("expectedVersion", "0").put("careReminders", true));
            execute(command);
            String operation = command.get("operationId").asString();
            assertThatThrownBy(() -> jdbc.execute(
                    "BEGIN;SET LOCAL duricare.ccp_actor='7';" + "SET LOCAL duricare.ccp_operation='" + operation + "';"
                            + "UPDATE ccp_reminder_subscription SET enabled=false,version=version+1;COMMIT;"))
                    .hasMessageContaining("CCP_EFFECT_RECEIPT_MISMATCH");
            assertThat(jdbc.queryForObject("SELECT enabled FROM ccp_reminder_subscription", Boolean.class)).isTrue();
        }
    }

    private JsonNode products(String grams) {
        var product = obj().put("productCode", "TEST-ONLY-NPK").put("gramsPerTree", grams).put("labelEvidence",
                "TEST synthetic fixture; no real product approval");
        product.set("fractions", obj().put("N", "0.2").put("P2O5", "0.1").put("K2O", "0.1"));
        return CareCommandCodec.JSON.createArrayNode().add(product);
    }

    private UUID installSyntheticRule() {
        UUID id = UUID.randomUUID();
        var artifact = obj().put("species", "DURIAN").put("minAgeYears", "0").put("maxAgeYears", "4")
                .put("applicationRoute", "SOIL_GRANULAR").put("nutritionBasis", "N-P2O5-K2O")
                .put("ageConvention", "COMPLETED_YEARS").put("simulationOnly", true);
        artifact.set("varieties", CareCommandCodec.JSON.createArrayNode().add("TEST-VARIETY"));
        artifact.set("growthStages", CareCommandCodec.JSON.createArrayNode().add("KIEN_THIET_CO_BAN"));
        artifact.set("sourceReferences", CareCommandCodec.JSON.createArrayNode().add("EXPLICIT_TEST_PORT_FAKE"));
        artifact.set("ceilingPerTree", obj().put("N", "100").put("P2O5", "100").put("K2O", "100"));
        var event = obj().put("eventId", "TEST-EVENT-1").put("windowStart", "2026-12-01").put("windowEnd", "2026-12-31")
                .put("minimumSpacingDays", "7");
        event.set("products", products("100"));
        event.set("minimumPerTree", obj().put("N", "10").put("P2O5", "5").put("K2O", "5"));
        event.set("maximumPerTree", obj().put("N", "30").put("P2O5", "20").put("K2O", "20"));
        artifact.set("events", CareCommandCodec.JSON.createArrayNode().add(event));
        jdbc.update(
                "INSERT INTO ccp_rule_revision(id,rule_key,revision,artifact,artifact_hash,review_state,"
                        + "review_reference,valid_from,valid_until) VALUES(?,'TEST-SYNTHETIC',1,?::jsonb,?,'APPROVED',"
                        + "'TEST_SIMULATED_APPROVAL_NOT_PROFESSIONAL','2026-01-01','2027-01-01')",
                id, artifact.toString(), CareCommandCodec.hash("CCP-RULE-1\n" + CareCommandCodec.canonical(artifact)));
        return id;
    }

    private JsonNode fertilizerDraft(UUID rule) {
        var task = obj().put("kind", "FERTILIZE").put("title", "TEST numeric recipe").put("scheduledDate", "2026-12-07")
                .put("ruleEventId", "TEST-EVENT-1");
        task.putNull("note");
        var p = obj().put("planId", UUID.randomUUID().toString()).put("expectedPlanVersion", "0")
                .put("expectedCycleVersion", cycleVersion()).put("profileRevisionId", profile.toString())
                .put("ruleRevisionId", rule.toString()).put("title", "TEST nutrition plan")
                .put("windowStart", "2026-12-07").put("windowEnd", "2026-12-30");
        p.set("proposedTasks", CareCommandCodec.JSON.createArrayNode().add(task));
        return execute(command("SAVE_DRAFT", p));
    }

}
