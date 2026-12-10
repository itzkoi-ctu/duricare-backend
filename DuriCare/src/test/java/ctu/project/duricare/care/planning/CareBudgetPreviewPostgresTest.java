package ctu.project.duricare.care.planning;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.care.planning.service.CareCommandCodec;
import ctu.project.duricare.care.planning.service.CareRuleService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Real isolated PostgreSQL. All rules/products and evidence are fictional software fixtures. */
class CareBudgetPreviewPostgresTest extends CarePlanDatabaseFixture {
    private UUID installRule(boolean simulated) {
        UUID id = UUID.randomUUID();
        var artifact = obj().put("species", "DURIAN").put("minAgeYears", "0").put("maxAgeYears", "4")
                .put("applicationRoute", "SOIL_GRANULAR").put("nutritionBasis", "N-P2O5-K2O")
                .put("ageConvention", "COMPLETED_YEARS").put("simulationOnly", simulated);
        artifact.set("varieties", CareCommandCodec.JSON.createArrayNode().add("TEST-VARIETY"));
        artifact.set("growthStages", CareCommandCodec.JSON.createArrayNode().add("KIEN_THIET_CO_BAN"));
        artifact.set("sourceReferences", CareCommandCodec.JSON.createArrayNode().add("TEST_FAKE_EVIDENCE"));
        artifact.set("ceilingPerTree", CareAiTestData.nutrients("300", "200", "200"));
        var events = CareCommandCodec.JSON.createArrayNode();
        for (int i = 1; i <= 3; i++) {
            var event = obj().put("eventId", "TEST-EVENT-" + i).put("windowStart", "2026-12-01")
                    .put("windowEnd", "2026-12-31").put("minimumSpacingDays", "7");
            var product = obj().put("productCode", "TEST-NPK").put("gramsPerTree", "125")
                    .put("labelEvidence", "SOFTWARE TEST ONLY");
            product.set("fractions", CareAiTestData.nutrients("0.2", "0.2", "0.15"));
            event.set("products", CareCommandCodec.JSON.createArrayNode().add(product));
            event.set("minimumPerTree", CareAiTestData.nutrients("0", "0", "0"));
            event.set("maximumPerTree", CareAiTestData.nutrients("30", "30", "30"));
            events.add(event);
        }
        artifact.set("events", events);
        jdbc.update("INSERT INTO ccp_rule_revision(id,rule_key,revision,artifact,artifact_hash,review_state,"
                + "review_reference,valid_from,valid_until) VALUES(?,'TEST-PREVIEW',1,?::jsonb,?,'APPROVED',"
                + "'FICTIONAL SOFTWARE FIXTURE','2026-01-01','2027-01-01')", id, artifact.toString(),
                CareCommandCodec.hash("CCP-RULE-1\n" + CareCommandCodec.canonical(artifact)));
        return id;
    }

    private JsonNode save(UUID rule, int firstEvent, int taskCount) {
        var tasks = CareCommandCodec.JSON.createArrayNode();
        for (int i = 0; i < taskCount; i++) {
            tasks.add(obj().put("kind", "FERTILIZE").put("title", "TEST-only task")
                    .put("scheduledDate", "2026-12-%02d".formatted(7 + (firstEvent + i - 1) * 7))
                    .put("ruleEventId", "TEST-EVENT-" + (firstEvent + i)).putNull("note"));
        }
        var payload = obj().put("planId", UUID.randomUUID().toString()).put("expectedPlanVersion", "0")
                .put("expectedCycleVersion", cycleVersion()).put("profileRevisionId", profile.toString())
                .put("ruleRevisionId", rule.toString()).put("title", "TEST preview calendar")
                .put("windowStart", "2026-12-07").put("windowEnd", "2026-12-30").set("proposedTasks", tasks);
        return execute(command("SAVE_DRAFT", payload));
    }

    private UUID id(JsonNode draft) {
        return UUID.fromString(draft.get("result").get("planId").asString());
    }

    private JsonNode preview(JsonNode draft) {
        return service.plan(4, 12, id(draft)).get("prospectiveBudget");
    }

    private String databaseDigest() {
        var all = obj();
        for (String table : List.of("ccp_profile_revision", "ccp_cycle", "ccp_plan", "ccp_plan_revision",
                "ccp_task", "ccp_execution", "ccp_rule_revision", "ccp_operation", "ccp_audit", "care_log")) {
            all.put(table, jdbc.queryForObject("SELECT coalesce(jsonb_agg(x ORDER BY x::text),'[]'::jsonb)::text"
                    + " FROM (SELECT to_jsonb(t) x FROM " + table + " t) q", String.class));
        }
        return CareCommandCodec.hash(CareCommandCodec.canonical(all));
    }

    @Test
    void unboundPreviewUsesWholeCohortNutrientsAndNeverBindsOrReservesOnRepeatedGet() {
        try (var ignored = owner()) {
            setupCycle();
            // Explicitly update the declared homogeneous cohort through the existing command.
            var p = obj().put("expectedVersion", "1").put("treeCount", "200").put("variety", "TEST-VARIETY")
                    .put("plantingDate", "2025-01-01").put("growthStage", "KIEN_THIET_CO_BAN")
                    .put("homogeneousConfirmed", true)
                    .set("evidenceRefs", CareCommandCodec.JSON.createArrayNode().add("TEST declaration"));
            profile = UUID.fromString(execute(command("SET_PROFILE", p)).get("result")
                    .get("profileRevisionId").asString());
            execute(command("RECONCILE_CYCLE", obj().put("expectedCycleVersion", cycleVersion())
                    .put("profileRevisionId", profile.toString()).put("startDate", "2026-01-01")
                    .put("endDate", "2027-01-01").put("knownNoApplications", true).put("reviewedHistoryEpoch", "0")
                    .set("effectiveApplications", CareCommandCodec.JSON.createArrayNode())));
            var draft = save(installRule(false), 1, 1);
            String before = databaseDigest();
            var view = preview(draft);
            assertThat(view.path("status").asString()).isEqualTo("READY");
            assertThat(view.path("ceilingBasis").asString()).isEqualTo("UNBOUND_RULE");
            assertThat(view.path("operation").asString()).isEqualTo("ACTIVATE");
            assertThat(view.at("/totals/candidateTotal")).isEqualTo(CareAiTestData.nutrients("5000", "5000", "3750"));
            assertThat(view.at("/totals/ceilingTotal"))
                    .isEqualTo(CareAiTestData.nutrients("60000", "40000", "40000"));
            assertThat(view.at("/totals/boundCycleCeilingTotal").isNull()).isTrue();
            assertThat(preview(draft)).isEqualTo(view);
            assertThat(databaseDigest()).isEqualTo(before);
            assertThat(count("ccp_task")).isZero();
        }
    }

    @Test
    void replacementReleasesOnlyScheduledTargetAndRetainsCompletedContribution() {
        try (var ignored = owner()) {
            setupCycle();
            UUID rule = installRule(false);
            var old = save(rule, 1, 2);
            activate(old);
            UUID completed = jdbc.queryForObject("SELECT id FROM ccp_task WHERE scheduled_date='2026-12-07'",
                    UUID.class);
            var actual = obj().put("productCode", "TEST-NPK").put("gramsPerTree", "125")
                    .put("labelEvidence", "SOFTWARE TEST ONLY");
            actual.set("fractions", CareAiTestData.nutrients("0.2", "0.2", "0.15"));
            execute(command("COMPLETE_TASK", obj().put("taskId", completed.toString())
                    .put("expectedTaskVersion", "1").put("expectedCycleVersion", cycleVersion())
                    .put("performedAt", NOW.toString()).put("actualTreeCount", "10").putNull("note")
                    .set("actualProducts", CareCommandCodec.JSON.createArrayNode().add(actual))));
            var next = save(rule, 3, 1);
            assertThat(preview(next).path("reason").asString()).isEqualTo("CPB_REPLACEMENT_REQUIRED");
            String before = databaseDigest();
            var budget = service.plan(4, 12, id(next), id(old)).get("prospectiveBudget");
            assertThat(budget.path("status").asString()).isEqualTo("READY");
            assertThat(budget.path("operation").asString()).isEqualTo("SUPERSEDE");
            assertThat(budget.path("ceilingBasis").asString()).isEqualTo("BOUND_CYCLE");
            assertThat(budget.at("/totals/completedTotal")).isEqualTo(CareAiTestData.nutrients("250", "250", "187.5"));
            assertThat(budget.at("/totals/releasedByReplacedPlan"))
                    .isEqualTo(CareAiTestData.nutrients("250", "250", "187.5"));
            assertThat(budget.at("/totals/reservedTotalAfterRelease")).isEqualTo(CareAiTestData.nutrients("0", "0", "0"));
            assertThat(budget.at("/totals/projectedTotal")).isEqualTo(CareAiTestData.nutrients("500", "500", "375"));
            assertThat(databaseDigest()).isEqualTo(before);
        }
    }

    @Test
    void unknownForeignAndSameDraftReplacementFailWithoutLeakingScope() {
        try (var ignored = owner()) {
            setupCycle();
            var draft = save(installRule(false), 1, 1);
            assertThatThrownBy(() -> service.plan(4, 12, id(draft), UUID.randomUUID())).hasMessage("not_found");
            assertThatThrownBy(() -> service.plan(5, 13, id(draft))).hasMessage("forbidden");
            assertThat(service.plan(4, 12, id(draft), id(draft)).at("/prospectiveBudget/reason").asString())
                    .isEqualTo("CPB_REPLACEMENT_MISMATCH");
        }
    }

    @Test
    void simulationOnlyRuleIsNeverPresentedAsReady() {
        try (var ignored = owner()) {
            setupCycle();
            var draft = save(installRule(true), 1, 1);
            assertThat(preview(draft).path("reason").asString()).isEqualTo("CPB_RULE_UNAVAILABLE");
        }
    }

    @Test
    void historyChangeAfterReadyStillBlocksAuthoritativeActivation() {
        try (var ignored = owner()) {
            setupCycle();
            var draft = save(installRule(false), 1, 1);
            assertThat(preview(draft).path("status").asString()).isEqualTo("READY");
            jdbc.update("INSERT INTO care_log(zone_id,action_type,performed_at) VALUES(12,'UNKNOWN',now())");
            assertThat(preview(draft).path("reason").asString()).isEqualTo("CPB_HISTORY_UNRECONCILED");
            assertThatThrownBy(() -> activate(draft)).hasMessageContaining("CCP_STALE");
            assertThat(count("ccp_task")).isZero();
        }
    }

    @Test
    void nonNumericAndActiveCandidatesHaveExplicitNotApplicableStatus() {
        try (var ignored = owner()) {
            setupCycle();
            var draft = draft("INSPECT", null);
            assertThat(preview(draft).path("reason").asString()).isEqualTo("CPB_NOT_NUMERIC");
            activate(draft);
            assertThat(preview(draft).path("status").asString()).isEqualTo("NOT_APPLICABLE");
            assertThat(preview(draft).path("reason").asString()).isEqualTo("CPB_CANDIDATE_NOT_READY");
        }
    }

    @Test
    void actualReadOnlyRepeatableReadDoesNotLockSourceAndUsesOneSnapshot() {
        try (var ignored = owner()) {
            setupCycle();
            var draft = save(installRule(false), 1, 1);
            var observed = new AtomicBoolean();
            var rules = new CareRuleService(repository, refs -> {
                assertThat(TransactionSynchronizationManager.isCurrentTransactionReadOnly()).isTrue();
                assertThat(jdbc.queryForObject("SHOW transaction_isolation", String.class)).isEqualTo("repeatable read");
                assertThat(jdbc.queryForObject("SHOW transaction_read_only", String.class)).isEqualTo("on");
                if (observed.compareAndSet(false, true)) {
                    var outside = new DriverManagerDataSource(System.getenv("IOTLAB_TEST_DB_URL"),
                            System.getenv("IOTLAB_TEST_DB_USERNAME"), System.getenv("IOTLAB_TEST_DB_PASSWORD"));
                    new JdbcTemplate(outside).update("UPDATE " + schema + ".ccp_rule_revision"
                            + " SET review_state='WITHDRAWN',review_reference=review_reference||E'\\nWITHDRAWN:TEST'");
                }
                return true;
            }, clock);
            var manager = new DataSourceTransactionManager(jdbc.getDataSource());
            var tx = new TransactionTemplate(manager);
            tx.setReadOnly(true);
            tx.setIsolationLevel(4);
            // Scoped service is already exercised above; this callback records the exact SQL snapshot boundary.
            tx.execute(status -> {
                String before = cycleVersion();
                var preview = new ctu.project.duricare.care.planning.service.CareBudgetPreviewService(repository,
                        rules, clock);
                var result = preview.plan(new ctu.project.duricare.care.planning.dto.CareBudgetPreview.Scope(
                        "7", "4", "12"), repository.plan(id(draft), 12, false),
                        repository.revision((UUID) repository.plan(id(draft), 12, false).get("current_revision_id")),
                        null, () -> { });
                assertThat(result.status()).isEqualTo("READY");
                assertThat(result.cycle().version()).isEqualTo(before);
                return null;
            });
            assertThat(observed).isTrue();
            assertThat(preview(draft).path("reason").asString()).isEqualTo("CPB_EVIDENCE_UNAVAILABLE");
            assertThatThrownBy(() -> activate(draft)).hasMessage("CCP_NEEDS_AGRONOMIC_REVIEW");
        }
    }
}
