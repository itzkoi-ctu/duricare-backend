# Proposed care plan API

New namespace /api/v2/care. Existing /api/care-logs and /api/notifications wire shapes remain unchanged. All endpoints authenticated ADMIN/OWNER with CurrentUserContext Farm/Zone checks in service and persisted authorization recheck in each transaction. Private data Cache-Control:no-store. Do not expose schema/flag/receipt existence before resource scope checks. EXPERT 403 before resource lookup. Outside-scope known Zone 403; nonexistent resource 404 consistent with existing operational APIs. Operation reads for other actors return404; no cross-actor receipt enumeration.

| Method and suffix | Request/result |
|---|---|
| GET /capabilities?farmId= | ready/disabled, allowed actions, technical limits; scoped; no DDL |
| GET /zones/{zoneId}/context?farmId= | verified identity, profile/cycle versions, reconciliation status, rule availability, safe read dependencies |
| GET /rules?farmId=&zoneId=&afterId=&limit= | eligible reviewed rule summaries, cursor page; no rule authoring API |
| GET /plans?farmId=&zoneId=&afterId=&limit= | scoped plan summaries, limit1..50 default20; cursor opaque and scope-bound |
| GET /plans/{planId}?farmId= | current head/revisions summary and tasks; immutable snapshot hash |
| GET /tasks?farmId=&zoneId=&from=&to=&afterId=&limit= | scheduled/completed views, inclusive civil dates max90 days |
| GET /tasks/{taskId}/eligibility?farmId= | read-only latest deterministic evidence with asOf/expiry; no provider/model call |
| POST /operations | strict command union, exact receipt/result after atomic commit |
| GET /operations/{operationId}?farmId=&zoneId= | same actor/UUID receipt; 404 not proof of rollback |
| GET /zones/{zoneId}/reminder-preference?farmId= | separate care opt-in state/version |

POST commands: SET_PROFILE, RECONCILE_CYCLE, SAVE_DRAFT, ACTIVATE_PLAN, SUPERSEDE_PLAN, CANCEL_PLAN, RESCHEDULE_TASK, SKIP_TASK, COMPLETE_TASK, CORRECT_EXECUTION, SET_REMINDER_PREFERENCE. No rule approval, irrigation actuation or autonomous ACCEPT command. New operations remain out of the LLM's writable tool registry; optional future CarePlanPreviewTool may only read/explain.

Common envelope exact keys: protocol='CCP-1', operationId canonical lowercase UUID, farmId positive decimal string, zoneId positive decimal string, kind, payload. Type-specific payload whitelist enforced; reject duplicates/unknown keys, invalid UTF-8, JSON numeric tokens in decimal-string fields. Canonicalization CCP-CANON-1 defined in RECOVERY-AND-SECURITY.md. Each operation supplied actor is ignored/rejected; actor comes from auth. Hash excludes credentials and server timestamps, includes full validated command including expected versions and all content.

New IDs/version/appliedVersion are decimal strings in [1,9223372036854775807]; expectedVersion may be '0' only on explicit creation. Server-generated entity IDs UUID are canonical lowercase strings. Version per mutable aggregate advances exactly one on accepted mutation; immutable revision number positive BIGINT decimal string. Replay returns original appliedVersion/result, does not imply current state. Fail closed on BIGINT exhaustion with CCP_VERSION_EXHAUSTED (technical limit, not quota). Existing API ID/version types are not changed.

Payload requirements:
- SET_PROFILE: expectedVersion, treeCount canonical integer string, variety, plantingDate YYYY-MM-DD, growthStage exact existing wire enum, homogeneousConfirmed=true, evidenceRefs. New immutable profile revision; cycle update blocked until reviewed if numeric plans are active.
- RECONCILE_CYCLE: expectedCycleVersion, profileRevisionId, startDate/endDate, effectiveApplications[] with structured actual products/date/evidence, knownNoApplications boolean mutually exclusive with nonempty entries, reviewedHistoryEpoch. One shared cycle, no overlap; prior consumed actuals cannot be removed by this command. Reconciliation is human-declared, not expert certification.
- SAVE_DRAFT: planId UUID (client selects once for creation), expectedPlanVersion ('0' only create), expectedCycleVersion, profileRevisionId, ruleRevisionId nullable for non-fertilizer-only plan, title, windowStart/windowEnd, proposedTasks[]. Fertilizer tasks reference rule event IDs and product recipe; server computes/replaces numeric result and returns exact calculated draft and draftHash. No provider/model call. Dates chosen outside rule windows rejected; generic annual frequency cannot produce unsupported dates.
- ACTIVATE_PLAN: planId, expectedPlanVersion, expectedCycleVersion, draftHash, reviewed=true. Server revalidates scope/evidence/history/rule/amounts and snapshot equality; stale input returns409, never silently recomputes and accepts different content.
- SUPERSEDE_PLAN: oldPlanId, newDraftPlanId, expectedOldVersion, expectedNewVersion, expectedCycleVersion, draftHash, reviewed=true. Cancel unfinished tasks/release reservations/activate new tasks atomically; preserve executions.
- CANCEL_PLAN: planId, expectedPlanVersion, expectedCycleVersion, reason.
- RESCHEDULE_TASK: taskId, expectedTaskVersion, expectedCycleVersion, newScheduledDate, reason; preserve task identity, reset reminder generation and verify rule event spacing/window.
- SKIP_TASK: taskId, expectedTaskVersion, expectedCycleVersion, reason.
- COMPLETE_TASK: taskId, expectedTaskVersion, expectedCycleVersion, performedAt UTC instant, actualTreeCount, actualProducts[], note. Date not future; actual product label snapshot explicit. Truthful over-budget actual accepted with needs-review state. If actual differs in route/product applicability, retain reported event with REPORTED_NOT_VALIDATED and block further numeric decisions. Not a tool inference.
- CORRECT_EXECUTION: executionId, expectedCycleVersion, replacement actual payload, reason; append correction event. Task stays completed; unique effective execution chain and ledger recalculation.
- SET_REMINDER_PREFERENCE: expectedVersion, careReminders boolean; separate from hardAlerts/agenticAlerts. No automatic enable on plan activation.

HTTP: 200 committed operation/replay; 400 CCP_INVALID_REQUEST;401 unauthenticated;403 forbidden;404 missing/private receipt;409 CCP_STALE_VERSION, CCP_STALE_CONTEXT, CCP_OPERATION_REUSE, CCP_PLAN_STATE, CCP_CYCLE_OVERLAP, CCP_HISTORY_UNRECONCILED, CCP_BUDGET_EXCEEDED;422 CCP_NEEDS_INPUT, CCP_NEEDS_AGRONOMIC_REVIEW, CCP_RULE_NOT_APPLICABLE, CCP_INVALID_RECIPE;503 CCP_DISABLED, CCP_SCHEMA_NOT_READY, CCP_STORE_UNAVAILABLE. 200 completion with reported over-budget actual is explicit result.reviewState=NEEDS_REVIEW, not 409. Error has safe code, field errors when authorized, retryable/readbackRequired; no raw SQL/provider response.

Result receipt: operationId, kind, requestHash, appliedAt, appliedVersions object, result (exact immutable applied snapshot), resultSemantics='HISTORICAL_OPERATION'. Current GET is separately fetched. Same UUID/canonical body replay after rules withdrawn returns historical receipt only after current actor/scope authorization; does not reactivate or re-evaluate.
