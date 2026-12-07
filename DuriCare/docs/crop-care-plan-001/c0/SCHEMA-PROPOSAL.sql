-- CROP-CARE-PLAN-001, C0 ONLY. This file is deliberately non-executable.
-- Do not place in resources/init/migration directories. No database was used.
DO $refuse$ BEGIN RAISE EXCEPTION 'CCP_C0_PROPOSAL_ONLY_DO_NOT_EXECUTE'; END $refuse$;
/*
All definitions below are comments, not a migration. A reviewed implementation must
produce and test a complete explicit migration, guards, privileges and role probes.

New tables (public schema suggested, existing configured schema must be verified):
ccp_profile_revision:
 id UUID PK; zone_id BIGINT NOT NULL FK zone RESTRICT; revision BIGINT >0;
 tree_count INTEGER 1..100000; planting_date DATE; growth_stage TEXT; variety TEXT;
 homogeneous BOOLEAN; snapshot JSONB <=256KiB; hash CHAR(64); created_by BIGINT FK app_user;
 unique(zone_id,revision). Immutable; no SQL reset or UPDATE of snapshot/hash.

ccp_rule_revision:
 id UUID PK; rule_key TEXT; revision BIGINT >0; artifact JSONB <=256KiB;
 artifact_hash CHAR(64); review_state NOT_APPROVED|APPROVED|WITHDRAWN;
 review_reference TEXT; validity bounds; citations JSONB; unique(rule_key,revision).
 Immutable artifact; withdrawal is an append-only audit plus guarded status pointer.
 No automatic APPROVED seed in this contract.

ccp_cycle:
 id UUID PK; zone_id BIGINT FK zone RESTRICT; farm_id BIGINT FK farm RESTRICT;
 version BIGINT >0; start_date DATE; end_date DATE exclusive;
 profile_revision_id UUID FK ccp_profile_revision RESTRICT;
 history_epoch BIGINT >=0; reconciled_epoch BIGINT >=0;
 status OPEN|NEEDS_RECONCILIATION|CLOSED; rule budget snapshot/hash JSONB;
 one OPEN or NEEDS_RECONCILIATION cycle per Zone via partial UNIQUE index.
 No overlapping cycle intervals including CLOSED history; checked with Zone lock
 and deferred consistency guard, no extension dependency assumed.

ccp_plan:
 id UUID PK; zone_id/farm_id/cycle_id FK RESTRICT; version BIGINT >0;
 state DRAFT|ACTIVE|CANCELLED|SUPERSEDED; current_revision_id UUID;
 root/revision same-plan deferred FK and cycle/Zone/Farm consistency constraint.

ccp_plan_revision:
 id UUID PK; plan_id FK; number BIGINT>0; profile/rule revision FKs;
 context_history_epoch BIGINT>=0; snapshot JSONB <=256KiB; draft_hash CHAR(64);
 unique(plan_id,number); immutable; no receipt references point to a mutable head.

ccp_task:
 id UUID PK; plan_revision_id FK; zone_id/cycle_id FK; version BIGINT>0;
 state SCHEDULED|COMPLETED|SKIPPED|CANCELLED; scheduled_date DATE;
 schedule_generation BIGINT>0; approved_payload JSONB; reservation JSONB;
 nutrients numeric exact scale16 (proposed NUMERIC(38,16)); product grams NUMERIC(24,8).
 All nonnegative finite; technical bounds checked before arithmetic/serialization.
 Index(zone_id,scheduled_date,id), (cycle_id,state,id), (plan_revision_id,id).

ccp_execution:
 id UUID PK; task_id FK RESTRICT; corrects_execution_id nullable self FK;
 actuals JSONB; effective contribution NUMERIC(38,16) per nutrient;
 performed_at TIMESTAMPTZ; actor_id BIGINT FK app_user RESTRICT; factual_validation TEXT;
 care_log_id BIGINT FK care_log RESTRICT UNIQUE; append-only correction chain;
 unique(corrects_execution_id) for nonnull; one root execution per task partial unique.
 Effective leaf only counted; deferred no cycles and same-task correction guards.

ccp_operation:
 actor_id BIGINT FK app_user RESTRICT; operation_id UUID; zone_id/farm_id FK RESTRICT;
 PRIMARY KEY(actor_id,operation_id); kind TEXT; request_hash CHAR(64);
 canonical_command BYTEA <=256KiB; exact_result JSONB <=512KiB;
 applied_versions JSONB; applied_at TIMESTAMPTZ; immutable; no TTL.
 Deferred head/result/receipt consistency guard; no success receipt without effect.

ccp_audit:
 id UUID PK; zone_id/farm_id FK RESTRICT; operation actor/UUID FK;
 event snapshot JSONB; at TIMESTAMPTZ; append-only.
 Index(zone_id,at,id); bounded scoped cursor reads.

ccp_reminder_subscription:
 actor_id BIGINT FK app_user RESTRICT; zone_id BIGINT FK zone RESTRICT;
 enabled BOOLEAN DEFAULT false; version BIGINT>0; PK(actor_id,zone_id).
 Existing notification_subscription columns and HARD/AGENTIC kinds unchanged.

ccp_reminder_outbox:
 id UUID PK; actor_id/zone_id/task_id FK RESTRICT; schedule_generation BIGINT>0;
 local_date DATE; binding_generation BIGINT; state QUEUED|SENDING|SENT|SUPPRESSED|UNKNOWN;
 attempt_fence BIGINT>0; claimed_until TIMESTAMPTZ; eligibility_snapshot JSONB;
 UNIQUE(actor_id,task_id,schedule_generation,local_date);
 partial due index for QUEUED; no FK to alert and no fabricated Alert entity.

Legacy coordination additions required, not executed:
- CareLog mutation hooks/epoch; lock old and new Zone ascending for a move.
- Guard managed CareLog rows against legacy UPDATE/DELETE; append corrections only.
- Farm/Zone transfer/delete and Tree stage changes recheck/invalidate care contexts;
  reject transfer/delete while care history exists until a separate archive policy.
- Restrict public/browser grants, RLS where useful, explicit app role privileges.
  App auth/scoped queries remain mandatory even when connection role bypasses RLS.
- No SECURITY DEFINER search_path ambiguity; no postgres/superuser assumption.
- All runtime catalog validation read-only; no startup DDL/automatic initialization.

Historical receipt/audit/execution retention grows with use; no bounded total-Farm
storage claim. Operational disk/index/backups must be monitored with existing tools.
Exact trigger bodies/role grants and destructive deletion/retention are not approved
by this commented design. Failure to implement required invariants blocks release.
*/
