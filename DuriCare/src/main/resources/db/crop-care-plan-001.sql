-- Explicit expansion only. Never run from startup or automatic SQL initialization.
-- Operator must set duricare.care_plan_migration='CCP-EXPAND-1' and
-- duricare.care_plan_runtime_role to the existing approved connection role.
BEGIN;
DO $gate$
BEGIN
    IF current_setting('duricare.care_plan_migration', true) IS DISTINCT FROM 'CCP-EXPAND-1'
       OR current_setting('duricare.care_plan_runtime_role', true) IS NULL THEN
        RAISE EXCEPTION 'CCP_EXPLICIT_MIGRATION_APPROVAL_REQUIRED';
    END IF;
    IF current_schema() IS NULL OR current_schema() IN ('pg_catalog','information_schema') THEN
        RAISE EXCEPTION 'CCP_INVALID_TARGET_SCHEMA';
    END IF;
    IF to_regclass(format('%I.ccp_cycle',current_schema())) IS NOT NULL THEN
        RAISE EXCEPTION 'CCP_ALREADY_EXPANDED_VERIFY_CATALOG_DO_NOT_REPLAY';
    END IF;
END $gate$;

CREATE TABLE ccp_profile_revision (
    id uuid PRIMARY KEY, zone_id bigint NOT NULL REFERENCES zone(id) ON DELETE RESTRICT,
    revision bigint NOT NULL CHECK(revision>0), tree_count integer NOT NULL CHECK(tree_count BETWEEN 1 AND 100000),
    snapshot jsonb NOT NULL CHECK(octet_length(snapshot::text)<=262144),
    snapshot_hash char(64) NOT NULL CHECK(snapshot_hash~'^[a-f0-9]{64}$'),
    created_by bigint NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    created_at timestamptz NOT NULL, UNIQUE(zone_id,revision)
);
CREATE TABLE ccp_rule_revision (
    id uuid PRIMARY KEY, rule_key varchar(160) NOT NULL, revision bigint NOT NULL CHECK(revision>0),
    artifact jsonb NOT NULL CHECK(octet_length(artifact::text)<=262144),
    artifact_hash char(64) NOT NULL CHECK(artifact_hash~'^[a-f0-9]{64}$'),
    review_state varchar(20) NOT NULL CHECK(review_state IN('NOT_APPROVED','APPROVED','WITHDRAWN')),
    review_reference text NOT NULL, valid_from date NOT NULL, valid_until date NOT NULL CHECK(valid_until>=valid_from),
    UNIQUE(rule_key,revision)
);
CREATE TABLE ccp_cycle (
    id uuid PRIMARY KEY, zone_id bigint NOT NULL REFERENCES zone(id) ON DELETE RESTRICT,
    farm_id bigint NOT NULL REFERENCES farm(id) ON DELETE RESTRICT,
    version bigint NOT NULL CHECK(version>0), start_date date NOT NULL, end_date date NOT NULL CHECK(end_date>start_date),
    profile_revision_id uuid NOT NULL REFERENCES ccp_profile_revision(id) ON DELETE RESTRICT,
    history_epoch bigint NOT NULL CHECK(history_epoch>=0), reconciled_epoch bigint NOT NULL CHECK(reconciled_epoch>=0),
    state varchar(30) NOT NULL CHECK(state IN('OPEN','NEEDS_RECONCILIATION','CLOSED')),
    document jsonb NOT NULL CHECK(octet_length(document::text)<=262144),
    UNIQUE(id,zone_id,farm_id)
);
CREATE UNIQUE INDEX ccp_one_open_cycle ON ccp_cycle(zone_id) WHERE state<>'CLOSED';
CREATE TABLE ccp_plan (
    id uuid PRIMARY KEY, zone_id bigint NOT NULL, farm_id bigint NOT NULL,
    cycle_id uuid NOT NULL, version bigint NOT NULL CHECK(version>0),
    state varchar(20) NOT NULL CHECK(state IN('DRAFT','ACTIVE','CANCELLED','SUPERSEDED')),
    current_revision_id uuid NOT NULL,
    FOREIGN KEY(cycle_id,zone_id,farm_id) REFERENCES ccp_cycle(id,zone_id,farm_id) ON DELETE RESTRICT,
    UNIQUE(id,cycle_id,zone_id,farm_id)
);
CREATE TABLE ccp_plan_revision (
    id uuid PRIMARY KEY, plan_id uuid NOT NULL REFERENCES ccp_plan(id) DEFERRABLE INITIALLY DEFERRED,
    number bigint NOT NULL CHECK(number>0),
    profile_revision_id uuid NOT NULL REFERENCES ccp_profile_revision(id),
    rule_revision_id uuid REFERENCES ccp_rule_revision(id), context_history_epoch bigint NOT NULL CHECK(context_history_epoch>=0),
    snapshot jsonb NOT NULL CHECK(octet_length(snapshot::text)<=262144),
    draft_hash char(64) NOT NULL CHECK(draft_hash~'^[a-f0-9]{64}$'),
    UNIQUE(plan_id,number), UNIQUE(id,plan_id)
);
ALTER TABLE ccp_plan ADD CONSTRAINT ccp_plan_head_fk FOREIGN KEY(current_revision_id,id)
    REFERENCES ccp_plan_revision(id,plan_id) DEFERRABLE INITIALLY DEFERRED;
CREATE TABLE ccp_task (
    id uuid PRIMARY KEY, plan_id uuid NOT NULL, plan_revision_id uuid NOT NULL,
    zone_id bigint NOT NULL, farm_id bigint NOT NULL, cycle_id uuid NOT NULL,
    version bigint NOT NULL CHECK(version>0),
    state varchar(20) NOT NULL CHECK(state IN('SCHEDULED','COMPLETED','SKIPPED','CANCELLED')),
    scheduled_date date NOT NULL, schedule_generation bigint NOT NULL CHECK(schedule_generation>0),
    approved_payload jsonb NOT NULL CHECK(octet_length(approved_payload::text)<=262144),
    reservation jsonb NOT NULL,
    FOREIGN KEY(plan_id,cycle_id,zone_id,farm_id) REFERENCES ccp_plan(id,cycle_id,zone_id,farm_id),
    FOREIGN KEY(plan_revision_id,plan_id) REFERENCES ccp_plan_revision(id,plan_id),
    UNIQUE(id,zone_id,farm_id)
);
CREATE INDEX ccp_task_zone_due ON ccp_task(zone_id,scheduled_date,id);
CREATE INDEX ccp_task_cycle_state ON ccp_task(cycle_id,state,id);
CREATE INDEX ccp_task_revision ON ccp_task(plan_revision_id,id);
CREATE INDEX ccp_plan_zone ON ccp_plan(zone_id,id);
CREATE TABLE ccp_execution (
    id uuid PRIMARY KEY, task_id uuid NOT NULL REFERENCES ccp_task(id) ON DELETE RESTRICT,
    corrects_execution_id uuid UNIQUE REFERENCES ccp_execution(id) ON DELETE RESTRICT,
    actuals jsonb NOT NULL CHECK(octet_length(actuals::text)<=262144),
    contribution jsonb NOT NULL, performed_at timestamptz NOT NULL,
    actor_id bigint NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    factual_validation varchar(40) NOT NULL,
    care_log_id bigint NOT NULL UNIQUE REFERENCES care_log(id) ON DELETE RESTRICT DEFERRABLE INITIALLY DEFERRED,
    created_at timestamptz NOT NULL
);
CREATE UNIQUE INDEX ccp_one_root_execution ON ccp_execution(task_id) WHERE corrects_execution_id IS NULL;
CREATE INDEX ccp_execution_task ON ccp_execution(task_id,id);
CREATE TABLE ccp_operation (
    actor_id bigint NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    operation_id uuid NOT NULL, farm_id bigint NOT NULL REFERENCES farm(id) ON DELETE RESTRICT,
    zone_id bigint NOT NULL REFERENCES zone(id) ON DELETE RESTRICT, kind varchar(40) NOT NULL,
    request_hash char(64) NOT NULL CHECK(request_hash~'^[a-f0-9]{64}$'),
    canonical_command bytea NOT NULL CHECK(octet_length(canonical_command)<=262144),
    exact_result jsonb NOT NULL CHECK(octet_length(exact_result::text)<=524288),
    applied_at timestamptz NOT NULL, PRIMARY KEY(actor_id,operation_id)
);
CREATE INDEX ccp_operation_scope ON ccp_operation(zone_id,actor_id,applied_at);
CREATE TABLE ccp_audit (
    id uuid PRIMARY KEY, actor_id bigint NOT NULL, operation_id uuid NOT NULL,
    zone_id bigint NOT NULL REFERENCES zone(id) ON DELETE RESTRICT,
    snapshot jsonb NOT NULL, occurred_at timestamptz NOT NULL,
    FOREIGN KEY(actor_id,operation_id) REFERENCES ccp_operation(actor_id,operation_id) DEFERRABLE INITIALLY DEFERRED
);
CREATE INDEX ccp_audit_zone ON ccp_audit(zone_id,occurred_at,id);
CREATE TABLE ccp_reminder_subscription (
    actor_id bigint NOT NULL REFERENCES app_user(id) ON DELETE RESTRICT,
    zone_id bigint NOT NULL REFERENCES zone(id) ON DELETE RESTRICT,
    enabled boolean NOT NULL DEFAULT false, version bigint NOT NULL CHECK(version>0),
    PRIMARY KEY(actor_id,zone_id)
);
CREATE TABLE ccp_reminder_outbox (
    id uuid PRIMARY KEY, actor_id bigint NOT NULL REFERENCES app_user(id),
    zone_id bigint NOT NULL REFERENCES zone(id), task_id uuid NOT NULL REFERENCES ccp_task(id),
    schedule_generation bigint NOT NULL CHECK(schedule_generation>0), local_date date NOT NULL,
    binding_generation bigint NOT NULL CHECK(binding_generation>0),
    state varchar(20) NOT NULL CHECK(state IN('QUEUED','SENDING','SENT','SUPPRESSED','UNKNOWN')),
    attempt_fence bigint NOT NULL CHECK(attempt_fence>0), claimed_until timestamptz,
    eligibility_snapshot jsonb NOT NULL, created_at timestamptz NOT NULL,
    UNIQUE(actor_id,task_id,schedule_generation,local_date)
);
CREATE INDEX ccp_reminder_due ON ccp_reminder_outbox(local_date,id) WHERE state='QUEUED';

CREATE FUNCTION ccp_immutable_guard() RETURNS trigger LANGUAGE plpgsql AS $fn$
BEGIN RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='CCP_IMMUTABLE'; END $fn$;
CREATE FUNCTION ccp_version_guard() RETURNS trigger LANGUAGE plpgsql AS $fn$
BEGIN
    IF OLD.version=9223372036854775807 OR NEW.version<>OLD.version+1 THEN
        RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='CCP_VERSION_EXHAUSTED_OR_RESET';
    END IF;
    RETURN NEW;
END $fn$;
CREATE FUNCTION ccp_cycle_scope_guard() RETURNS trigger LANGUAGE plpgsql AS $fn$
DECLARE owner_farm bigint; profile_zone bigint;
BEGIN
    SELECT farm_id INTO owner_farm FROM zone WHERE id=NEW.zone_id FOR NO KEY UPDATE;
    SELECT zone_id INTO profile_zone FROM ccp_profile_revision WHERE id=NEW.profile_revision_id;
    IF owner_farm IS DISTINCT FROM NEW.farm_id OR profile_zone IS DISTINCT FROM NEW.zone_id
       OR NEW.end_date<>(NEW.start_date+interval '1 year')::date THEN
        RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='CCP_SCOPE_OR_CYCLE';
    END IF;
    IF TG_OP='UPDATE' AND (NEW.zone_id,NEW.farm_id,NEW.start_date,NEW.end_date)
       IS DISTINCT FROM (OLD.zone_id,OLD.farm_id,OLD.start_date,OLD.end_date) THEN
        RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='CCP_CYCLE_RESET';
    END IF;
    IF EXISTS(SELECT 1 FROM ccp_cycle c WHERE c.zone_id=NEW.zone_id AND c.id<>NEW.id
       AND c.start_date<NEW.end_date AND c.end_date>NEW.start_date) THEN
        RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='CCP_CYCLE_OVERLAP';
    END IF;
    RETURN NEW;
END $fn$;
CREATE FUNCTION ccp_legacy_care_guard() RETURNS trigger LANGUAGE plpgsql AS $fn$
DECLARE z bigint; old_z bigint; new_z bigint;
BEGIN
    IF TG_OP<>'INSERT' AND EXISTS(SELECT 1 FROM ccp_execution WHERE care_log_id=OLD.id) THEN
        RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='CCP_MANAGED_LOG';
    END IF;
    IF TG_OP='INSERT' AND EXISTS(SELECT 1 FROM ccp_execution WHERE care_log_id=NEW.id) THEN
        RETURN NEW;
    END IF;
    IF TG_OP<>'INSERT' THEN old_z:=OLD.zone_id; END IF;
    IF TG_OP<>'DELETE' THEN new_z:=NEW.zone_id; END IF;
    FOR z IN SELECT DISTINCT unnest(ARRAY[old_z,new_z]) ORDER BY 1 LOOP
        IF z IS NOT NULL THEN
            PERFORM 1 FROM zone WHERE id=z FOR NO KEY UPDATE;
            UPDATE ccp_cycle SET history_epoch=history_epoch+1,version=version+1,
                state='NEEDS_RECONCILIATION' WHERE zone_id=z AND state<>'CLOSED';
        END IF;
    END LOOP;
    IF TG_OP='DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END $fn$;
CREATE FUNCTION ccp_zone_history_guard() RETURNS trigger LANGUAGE plpgsql AS $fn$
BEGIN
    IF EXISTS(SELECT 1 FROM ccp_cycle WHERE zone_id=OLD.id)
       AND (TG_OP='DELETE' OR NEW.farm_id IS DISTINCT FROM OLD.farm_id) THEN
        RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='CCP_HISTORY_TRANSFER_RESTRICTED';
    END IF;
    IF TG_OP='DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END $fn$;
CREATE FUNCTION ccp_tree_context_guard() RETURNS trigger LANGUAGE plpgsql AS $fn$
DECLARE z bigint; old_z bigint; new_z bigint;
BEGIN
    IF TG_OP='UPDATE' AND (NEW.zone_id,NEW.growth_stage,NEW.planting_date,NEW.variety)
       IS NOT DISTINCT FROM (OLD.zone_id,OLD.growth_stage,OLD.planting_date,OLD.variety) THEN RETURN NEW; END IF;
    IF TG_OP<>'INSERT' THEN old_z:=OLD.zone_id; END IF;
    IF TG_OP<>'DELETE' THEN new_z:=NEW.zone_id; END IF;
    FOR z IN SELECT DISTINCT unnest(ARRAY[old_z,new_z]) ORDER BY 1 LOOP
        IF z IS NOT NULL THEN
            PERFORM 1 FROM zone WHERE id=z FOR NO KEY UPDATE;
            UPDATE ccp_cycle SET history_epoch=history_epoch+1,version=version+1,
                state='NEEDS_RECONCILIATION' WHERE zone_id=z AND state<>'CLOSED';
        END IF;
    END LOOP;
    IF TG_OP='DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END $fn$;
CREATE FUNCTION ccp_execution_scope_guard() RETURNS trigger LANGUAGE plpgsql AS $fn$
DECLARE t ccp_task; predecessor ccp_execution;
BEGIN
    SELECT * INTO t FROM ccp_task WHERE id=NEW.task_id;
    IF t.zone_id IS DISTINCT FROM NEW.zone_id THEN
        RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='CCP_EXECUTION_SCOPE';
    END IF;
    IF NEW.corrects_execution_id IS NOT NULL THEN
        SELECT * INTO predecessor FROM ccp_execution WHERE id=NEW.corrects_execution_id;
        IF predecessor.task_id IS DISTINCT FROM NEW.task_id OR predecessor.id=NEW.id THEN
            RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='CCP_EXECUTION_CHAIN';
        END IF;
    END IF;
    RETURN NEW;
END $fn$;
CREATE FUNCTION ccp_execution_log_consistency() RETURNS trigger LANGUAGE plpgsql AS $fn$
DECLARE z bigint; actual_time timestamptz;
BEGIN
    SELECT zone_id,performed_at INTO z,actual_time FROM care_log WHERE id=NEW.care_log_id;
    IF z IS DISTINCT FROM (SELECT zone_id FROM ccp_task WHERE id=NEW.task_id)
       OR actual_time IS DISTINCT FROM NEW.performed_at THEN
        RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='CCP_EXECUTION_LOG_MISMATCH';
    END IF;
    RETURN NULL;
END $fn$;

CREATE TRIGGER ccp_profile_immutable BEFORE UPDATE OR DELETE ON ccp_profile_revision
    FOR EACH ROW EXECUTE FUNCTION ccp_immutable_guard();
CREATE TRIGGER ccp_revision_immutable BEFORE UPDATE OR DELETE ON ccp_plan_revision
    FOR EACH ROW EXECUTE FUNCTION ccp_immutable_guard();
CREATE TRIGGER ccp_execution_immutable BEFORE UPDATE OR DELETE ON ccp_execution
    FOR EACH ROW EXECUTE FUNCTION ccp_immutable_guard();
CREATE TRIGGER ccp_operation_immutable BEFORE UPDATE OR DELETE ON ccp_operation
    FOR EACH ROW EXECUTE FUNCTION ccp_immutable_guard();
CREATE TRIGGER ccp_audit_immutable BEFORE UPDATE OR DELETE ON ccp_audit
    FOR EACH ROW EXECUTE FUNCTION ccp_immutable_guard();
CREATE TRIGGER ccp_cycle_version BEFORE UPDATE ON ccp_cycle FOR EACH ROW EXECUTE FUNCTION ccp_version_guard();
CREATE TRIGGER ccp_plan_version BEFORE UPDATE ON ccp_plan FOR EACH ROW EXECUTE FUNCTION ccp_version_guard();
CREATE TRIGGER ccp_task_version BEFORE UPDATE ON ccp_task FOR EACH ROW EXECUTE FUNCTION ccp_version_guard();
CREATE TRIGGER ccp_subscription_version BEFORE UPDATE ON ccp_reminder_subscription
    FOR EACH ROW EXECUTE FUNCTION ccp_version_guard();
CREATE TRIGGER ccp_cycle_scope BEFORE INSERT OR UPDATE ON ccp_cycle
    FOR EACH ROW EXECUTE FUNCTION ccp_cycle_scope_guard();
CREATE TRIGGER ccp_legacy_care BEFORE INSERT OR UPDATE OR DELETE ON care_log
    FOR EACH ROW EXECUTE FUNCTION ccp_legacy_care_guard();
CREATE TRIGGER ccp_zone_history BEFORE UPDATE OR DELETE ON zone
    FOR EACH ROW EXECUTE FUNCTION ccp_zone_history_guard();
CREATE TRIGGER ccp_tree_context BEFORE INSERT OR UPDATE OR DELETE ON tree
    FOR EACH ROW EXECUTE FUNCTION ccp_tree_context_guard();
CREATE TRIGGER ccp_execution_scope BEFORE INSERT ON ccp_execution
    FOR EACH ROW EXECUTE FUNCTION ccp_execution_scope_guard();
CREATE CONSTRAINT TRIGGER ccp_execution_log_match AFTER INSERT ON ccp_execution
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION ccp_execution_log_consistency();


-- Bind domain effects to a NEW immutable receipt in this transaction. A forged/reused
-- historical receipt cannot satisfy this check. Legacy history invalidation is the
-- one narrow exception; it may only advance the epoch, version and review state.
ALTER TABLE ccp_operation ADD COLUMN command_txid xid8 NOT NULL DEFAULT pg_current_xact_id();
CREATE FUNCTION ccp_stamp_operation() RETURNS trigger LANGUAGE plpgsql AS $fn$
DECLARE actor text:=current_setting('duricare.ccp_actor',true);
        operation text:=current_setting('duricare.ccp_operation',true);
BEGIN
    IF TG_TABLE_NAME='ccp_cycle' AND TG_OP='UPDATE' THEN
      IF NEW.history_epoch=OLD.history_epoch+1 AND NEW.reconciled_epoch=OLD.reconciled_epoch
         AND NEW.document=OLD.document AND NEW.profile_revision_id=OLD.profile_revision_id
         AND NEW.state='NEEDS_RECONCILIATION' THEN
        NEW.command_actor_id:=OLD.command_actor_id;
        NEW.command_operation_id:=OLD.command_operation_id;
        RETURN NEW;
      END IF;
    END IF;
    IF actor IS NULL OR actor='' OR operation IS NULL OR operation='' THEN
        RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='CCP_OPERATION_CONTEXT_REQUIRED';
    END IF;
    NEW.command_actor_id:=actor::bigint;
    NEW.command_operation_id:=operation::uuid;
    RETURN NEW;
END $fn$;
CREATE FUNCTION ccp_effect_receipt_guard() RETURNS trigger LANGUAGE plpgsql AS $fn$
BEGIN
    IF TG_TABLE_NAME='ccp_cycle' AND TG_OP='UPDATE' THEN
      IF NEW.history_epoch=OLD.history_epoch+1 AND NEW.reconciled_epoch=OLD.reconciled_epoch
         AND NEW.document=OLD.document AND NEW.profile_revision_id=OLD.profile_revision_id
         AND NEW.state='NEEDS_RECONCILIATION' THEN
        RETURN NULL;
      END IF;
    END IF;
    IF NOT EXISTS(SELECT 1 FROM ccp_operation o WHERE o.actor_id=NEW.command_actor_id
       AND o.operation_id=NEW.command_operation_id AND o.command_txid=pg_current_xact_id()
       AND o.zone_id=NEW.zone_id) THEN
        RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='CCP_EFFECT_RECEIPT_MISMATCH';
    END IF;
    RETURN NULL;
END $fn$;
DO $binding$
DECLARE n text;
BEGIN
    FOREACH n IN ARRAY ARRAY['ccp_profile_revision','ccp_cycle','ccp_plan','ccp_plan_revision',
                            'ccp_task','ccp_execution','ccp_reminder_subscription'] LOOP
        -- Immutable revision/execution rows carry Zone explicitly for deferred scope validation.
        IF n='ccp_plan_revision' OR n='ccp_execution' THEN
            EXECUTE format('ALTER TABLE %I ADD COLUMN zone_id bigint NOT NULL REFERENCES zone(id)',n);
        END IF;
        EXECUTE format('ALTER TABLE %I ADD COLUMN command_actor_id bigint NOT NULL, '
            'ADD COLUMN command_operation_id uuid NOT NULL, ADD CONSTRAINT %I '
            'FOREIGN KEY(command_actor_id,command_operation_id) REFERENCES ccp_operation(actor_id,operation_id) '
            'DEFERRABLE INITIALLY DEFERRED',n,n||'_receipt_fk');
        EXECUTE format('CREATE TRIGGER %I BEFORE INSERT OR UPDATE ON %I FOR EACH ROW '
            'EXECUTE FUNCTION ccp_stamp_operation()',n||'_stamp',n);
        EXECUTE format('CREATE CONSTRAINT TRIGGER %I AFTER INSERT OR UPDATE ON %I '
            'DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION ccp_effect_receipt_guard()',
            n||'_receipt_check',n);
    END LOOP;
END $binding$;

CREATE FUNCTION ccp_revision_scope_guard() RETURNS trigger LANGUAGE plpgsql AS $fn$
BEGIN
    IF NEW.zone_id IS DISTINCT FROM (SELECT zone_id FROM ccp_plan WHERE id=NEW.plan_id)
       OR NEW.zone_id IS DISTINCT FROM (SELECT zone_id FROM ccp_profile_revision WHERE id=NEW.profile_revision_id) THEN
        RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='CCP_REVISION_SCOPE';
    END IF;
    RETURN NULL;
END $fn$;
CREATE CONSTRAINT TRIGGER ccp_revision_scope AFTER INSERT ON ccp_plan_revision
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION ccp_revision_scope_guard();

CREATE FUNCTION ccp_rule_artifact_guard() RETURNS trigger LANGUAGE plpgsql AS $fn$
BEGIN
    IF TG_OP='DELETE' OR NEW.id<>OLD.id OR NEW.rule_key<>OLD.rule_key OR NEW.revision<>OLD.revision
       OR NEW.artifact<>OLD.artifact OR NEW.artifact_hash<>OLD.artifact_hash
       OR NEW.valid_from<>OLD.valid_from OR NEW.valid_until<>OLD.valid_until
       OR OLD.review_state='WITHDRAWN' OR NEW.review_state<>'WITHDRAWN'
       OR left(NEW.review_reference,length(OLD.review_reference)+11)<>OLD.review_reference||E'\nWITHDRAWN:'
       OR length(NEW.review_reference)<=length(OLD.review_reference)+11 THEN
        RAISE EXCEPTION USING ERRCODE='23514', MESSAGE='CCP_RULE_IMMUTABLE';
    END IF;
    RETURN NEW;
END $fn$;
CREATE TRIGGER ccp_rule_immutable BEFORE UPDATE OR DELETE ON ccp_rule_revision
    FOR EACH ROW EXECUTE FUNCTION ccp_rule_artifact_guard();
DO $paths$
DECLARE n text;
BEGIN
    FOR n IN SELECT p.proname FROM pg_proc p JOIN pg_namespace ns ON ns.oid=p.pronamespace
        WHERE ns.nspname=current_schema() AND p.proname LIKE 'ccp_%' LOOP
        EXECUTE format('ALTER FUNCTION %I.%I() SET search_path TO %I,pg_catalog',current_schema(),n,current_schema());
        EXECUTE format('REVOKE ALL ON FUNCTION %I.%I() FROM PUBLIC',current_schema(),n);
    END LOOP;
END $paths$;

DO $privileges$
DECLARE role_name text:=current_setting('duricare.care_plan_runtime_role'); object_name text;
BEGIN
    IF NOT EXISTS(SELECT 1 FROM pg_roles WHERE rolname=role_name) THEN RAISE EXCEPTION 'CCP_ROLE_NOT_FOUND'; END IF;
    FOR object_name IN SELECT tablename FROM pg_tables
        WHERE schemaname=current_schema() AND tablename LIKE 'ccp_%' LOOP
        EXECUTE format('REVOKE ALL ON TABLE %I.%I FROM PUBLIC',current_schema(),object_name);
        EXECUTE format('GRANT SELECT,INSERT,UPDATE ON TABLE %I.%I TO %I',current_schema(),object_name,role_name);
        IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='anon') THEN
            EXECUTE format('REVOKE ALL ON TABLE %I.%I FROM anon',current_schema(),object_name);
        END IF;
        IF EXISTS(SELECT 1 FROM pg_roles WHERE rolname='authenticated') THEN
            EXECUTE format('REVOKE ALL ON TABLE %I.%I FROM authenticated',current_schema(),object_name);
        END IF;
    END LOOP;
    EXECUTE format('REVOKE UPDATE ON TABLE %I.ccp_rule_revision FROM %I',current_schema(),role_name);
    -- Rule artifacts are installed/withdrawn by a separately reviewed operator packet, not this runtime API.
    EXECUTE format('REVOKE INSERT ON TABLE %I.ccp_rule_revision FROM %I',current_schema(),role_name);
END $privileges$;
COMMIT;
