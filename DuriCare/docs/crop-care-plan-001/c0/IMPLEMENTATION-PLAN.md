# Proposed implementation work packages

Use feature-first layered modular monolith at ctu.project.duricare.care.planning with controller/dto/service/repository/entity/config/worker as responsibilities require, not a new microservice or global repository/service bucket. Follow Java17, explicit imports, constructor injection, immutable records, new entities Getter/Setter, narrow contracts and existing I<Name>Service where meaningful. No package rename/refactor outside touched seams. Wire enums/public keys remain stable.

BE-A domain/manual: CarePlanController, CareOperationController; DTO records and strict CareCommandCodec; ICarePlanService/CarePlanService; CarePlanRepository/CareOperationRepository; profile/cycle/plan/revision/task/execution entities; scope and CareHistoryEpoch coordination. Controllers do no math/SQL and never return entities. Exact names provisional until implementation review; no artificial interface per helper.

BE-B nutrition: FertilizerRule (immutable), FertilizerDoseCalculator (pure BigDecimal), NutritionLedgerService and rule applicability service; narrow FarmContextLookup and GovernedRuleEvidenceLookup ports with adapters to verified existing services. No dependency on controller or repository nested DTO. Reuse knowledge validity gates, not duplicate RAG ranking/publication logic. Signed executable recipe distinct from citation publication approval.

BE-C lifecycle: CarePlanAcceptanceService, CareExecutionService, append-only audit/receipt/managed-log transaction and legacy mutation integration; update exact architecture exception lists only if a reviewed seam truly requires one. Build architecture checker and actual compile/JUnit separately.

BE-D due work: deterministic CareEligibilityService and CareReminderWorker; narrow private binding lookup contract through notification, separate CareReminderRepository/outbox; no misuse of NotificationRouter.route requiring alertId and HARD/AGENTIC. Reuse transport/timeouts through a supported adapter; changes must remain scoped and unit/integration tested.

FE-A design then calendar/profile/reconciliation/manual schedule; FE-B numeric draft/acceptance/task actual/correction/recovery; FE-C reminder option and history. All use exact same packet SHA and shared docs revision. No frontend implementation in this C0.

Test gates: pure arithmetic/date/serialization vectors; real isolated PostgreSQL atomicity and competing commands; Spring route/auth/CSRF; legacy CareLog CRUD and managed guards; new/old image compatibility; worker cancellation/restart/binding version races; actual FE async and two-tab conflicts; field agronomic review separate. No provider credentials copied into test env. Application startup must be isolated from default MQTT/DDL/background provider work.

Use tools/check_java_architecture.py from the current implementation baseline; source checker PASS alone cannot establish OOP/SOLID/semantic correctness. Record exact named results, not broad historical totals. Worktree/index/evidence invariants before/after. Full candidate patch including untracked files -> human review -> explicit commit/push; PR creation/merge human-only.
