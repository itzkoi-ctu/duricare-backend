-- GOV-002 Governance v1.1 expansion. Explicit reviewed operator execution only.
-- Validate __SCHEMA__ as an existing lowercase identifier. Requires GOV-001 guards.
-- PostgreSQL 17. Stop writers; stop-on-error; ROLLBACK or close on every failure.
BEGIN;
SET LOCAL search_path=pg_catalog;
SET LOCAL lock_timeout='2s';
SET LOCAL statement_timeout='30s';
SET LOCAL idle_in_transaction_session_timeout='30s';
DO
$preflight$
BEGIN
 IF
'__SCHEMA__' !~ '^[a-z_][a-z0-9_]{0,62}$' OR to_regnamespace('__SCHEMA__') IS NULL THEN RAISE EXCEPTION 'GOV002 invalid schema';
END IF;
 IF
NOT EXISTS(SELECT FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace JOIN pg_language l ON l.oid=p.prolang
 WHERE n.nspname='__SCHEMA__' AND p.proname='kg_schema_problem' AND p.pronargs=1 AND p.proargtypes[0]='text'::regtype AND p.prorettype='text'::regtype
 AND NOT p.prosecdef AND p.prokind='f' AND l.lanname='plpgsql' AND p.proconfig=ARRAY['search_path=pg_catalog']::text[]
 AND p.proowner=(SELECT relowner FROM pg_class WHERE oid=to_regclass('__SCHEMA__.knowledge_source'))
 AND md5(replace(replace(p.prosrc,chr(13)||chr(10),chr(10)),'__SCHEMA__',repeat(chr(95),2)||'SCHEMA'||repeat(chr(95),2)))='94504e0a5a15f5cea026cdef4776d6d5') THEN RAISE EXCEPTION 'GOV002 untrusted baseline verifier';
END IF;
 IF
__SCHEMA__.kg_schema_problem('ready') IS NOT NULL THEN RAISE EXCEPTION 'GOV002 baseline guards not ready';
END IF;
 IF
NOT EXISTS(SELECT FROM pg_class WHERE oid='__SCHEMA__.knowledge_source'::regclass AND relowner=current_user::regrole) THEN RAISE EXCEPTION 'GOV002 migration requires table owner';
END IF;
 PERFORM
pg_advisory_xact_lock(hashtextextended('__SCHEMA__:GOV002',0));
END $preflight$;
CREATE TABLE IF NOT EXISTS __SCHEMA__.knowledge_review_assignment
(
    id
    uuid
    PRIMARY
    KEY,
    revision_id
    uuid
    NOT
    NULL,
    reviewer_user_id
    bigint
    NOT
    NULL,
    assigned_by
    bigint
    NOT
    NULL,
    assigned_at
    timestamptz
    NOT
    NULL,
    assignment_reason
    text
    NOT
    NULL,
    version
    bigint
    NOT
    NULL,
    status
    varchar
(
    32
) NOT NULL,closed_at timestamptz,closed_by bigint,closure_reason text,replaces_assignment_id uuid,
    CONSTRAINT kg2_assignment_revision FOREIGN KEY
(
    revision_id
) REFERENCES __SCHEMA__.knowledge_source_revision
(
    id
),
    CONSTRAINT kg2_assignment_reviewer FOREIGN KEY
(
    reviewer_user_id
) REFERENCES __SCHEMA__.app_user
(
    id
),
    CONSTRAINT kg2_assignment_actor FOREIGN KEY
(
    assigned_by
) REFERENCES __SCHEMA__.app_user
(
    id
),
    CONSTRAINT kg2_assignment_closer FOREIGN KEY
(
    closed_by
) REFERENCES __SCHEMA__.app_user
(
    id
),
    CONSTRAINT kg2_assignment_tuple UNIQUE
(
    id,
    revision_id,
    reviewer_user_id
),
    CONSTRAINT kg2_assignment_revision_tuple UNIQUE
(
    id,
    revision_id
),
    CONSTRAINT kg2_assignment_previous FOREIGN KEY
(
    replaces_assignment_id,
    revision_id
) REFERENCES __SCHEMA__.knowledge_review_assignment
(
    id,
    revision_id
),
    CONSTRAINT kg2_assignment_state CHECK
(
    status
    IN
(
    'ACTIVE',
    'COMPLETED',
    'REPLACED',
    'CANCELLED'
) AND version>=0 AND length
(
    btrim
(
    assignment_reason
)) BETWEEN 1 AND 4000
    AND
(
(
    status=
    'ACTIVE'
    AND
    closed_at
    IS
    NULL
    AND
    closed_by
    IS
    NULL
    AND
    closure_reason
    IS
    NULL
) OR
(
    status
    <>
    'ACTIVE'
    AND
    closed_at
    >=
    assigned_at
    AND
    closed_by
    IS
    NOT
    NULL
    AND
    length (
    btrim
(
    closure_reason
)) BETWEEN 1 AND 4000)))
    );
CREATE UNIQUE INDEX IF NOT EXISTS kg2_one_active_assignment ON __SCHEMA__.knowledge_review_assignment(revision_id) WHERE status='ACTIVE';
CREATE INDEX IF NOT EXISTS kg2_reviewer_queue ON __SCHEMA__.knowledge_review_assignment(reviewer_user_id,status,assigned_at DESC,id DESC);
CREATE INDEX IF NOT EXISTS kg2_assignment_revision_index ON __SCHEMA__.knowledge_review_assignment(revision_id);
CREATE INDEX IF NOT EXISTS kg2_assignment_actor_index ON __SCHEMA__.knowledge_review_assignment(assigned_by);
CREATE INDEX IF NOT EXISTS kg2_assignment_closer_index ON __SCHEMA__.knowledge_review_assignment(closed_by);
CREATE INDEX IF NOT EXISTS kg2_assignment_previous_index ON __SCHEMA__.knowledge_review_assignment(replaces_assignment_id);
CREATE TABLE IF NOT EXISTS __SCHEMA__.knowledge_review_decision
(
    id
    uuid
    PRIMARY
    KEY,
    assignment_id
    uuid
    NOT
    NULL,
    revision_id
    uuid
    NOT
    NULL,
    reviewer_user_id
    bigint
    NOT
    NULL,
    decided_at
    timestamptz
    NOT
    NULL,
    outcome
    varchar
(
    32
) NOT NULL,reason text NOT NULL,assessed_tier varchar
(
    32
) NOT NULL,tier_rationale text,
    conflict_of_interest_declared boolean NOT NULL,checked_source boolean NOT NULL,checked_faithfulness boolean NOT NULL,checked_applicability boolean NOT NULL,chunk_comments jsonb NOT NULL,
    CONSTRAINT kg2_decision_assignment UNIQUE
(
    assignment_id
),
    CONSTRAINT kg2_decision_revision UNIQUE
(
    revision_id
),
    CONSTRAINT kg2_decision_tuple FOREIGN KEY
(
    assignment_id,
    revision_id,
    reviewer_user_id
) REFERENCES __SCHEMA__.knowledge_review_assignment
(
    id,
    revision_id,
    reviewer_user_id
),
    CONSTRAINT kg2_decision_reviewer FOREIGN KEY
(
    reviewer_user_id
) REFERENCES __SCHEMA__.app_user
(
    id
),
    CONSTRAINT kg2_decision_revision_fk FOREIGN KEY
(
    revision_id
) REFERENCES __SCHEMA__.knowledge_source_revision
(
    id
),
    CONSTRAINT kg2_decision_values CHECK
(
    outcome
    IN
(
    'APPROVED',
    'CHANGES_REQUESTED',
    'REJECTED'
) AND assessed_tier IN
(
    'A',
    'B',
    'C',
    'D',
    'E',
    'UNKNOWN'
)
    AND NOT conflict_of_interest_declared AND length
(
    btrim
(
    reason
)) BETWEEN 1 AND 4000
    AND
(
    tier_rationale
    IS
    NULL
    OR
    length
(
    tier_rationale
)<=4000) AND
(
    assessed_tier=
    'UNKNOWN'
    OR (
    tier_rationale
    IS
    NOT
    NULL
    AND
    length (
    btrim
(
    tier_rationale
))>0))
    AND
(
    outcome
    <>
    'APPROVED'
    OR
(
    assessed_tier
    <>
    'UNKNOWN'
    AND
    tier_rationale
    IS
    NOT
    NULL
    AND
    checked_source
    AND
    checked_faithfulness
    AND
    checked_applicability
))
    AND jsonb_typeof
(
    chunk_comments
)='array' AND jsonb_array_length
(
    chunk_comments
)<=20)
    );
CREATE INDEX IF NOT EXISTS kg2_decision_reviewer_index ON __SCHEMA__.knowledge_review_decision(reviewer_user_id);
DO
$functions$
DECLARE
item record; existing
record;
BEGIN
FOR item IN
SELECT *
FROM (VALUES ('kg2_assignment_guard', $guard$
BEGIN
 IF TG_OP='DELETE' THEN RAISE EXCEPTION 'Assignment history is immutable' USING ERRCODE='23514'; END IF;
 IF TG_OP='UPDATE' AND (OLD.status<>'ACTIVE' OR NEW.status='ACTIVE' OR ROW(NEW.id,NEW.revision_id,NEW.reviewer_user_id,NEW.assigned_by,NEW.assigned_at,NEW.assignment_reason,NEW.replaces_assignment_id)
 IS DISTINCT FROM ROW(OLD.id,OLD.revision_id,OLD.reviewer_user_id,OLD.assigned_by,OLD.assigned_at,OLD.assignment_reason,OLD.replaces_assignment_id)) THEN RAISE EXCEPTION 'Invalid assignment update' USING ERRCODE='23514'; END IF;
 IF TG_OP='INSERT' THEN
  IF NEW.status<>'ACTIVE' OR NOT EXISTS(SELECT FROM knowledge_source_revision r JOIN knowledge_source s ON s.id=r.source_id JOIN app_user u ON u.id=NEW.reviewer_user_id JOIN expert_profile p ON p.user_id=u.id
    WHERE r.id=NEW.revision_id AND r.status IN ('SUBMITTED','IN_REVIEW') AND s.owner_user_id<>u.id AND u.enabled AND u.role='EXPERT' AND u.farm_id IS NULL AND p.verification_status='VERIFIED') THEN RAISE EXCEPTION 'Invalid reviewer assignment' USING ERRCODE='23514'; END IF;
 END IF;
 RETURN NEW;
END $guard$
),
 ('kg2_decision_guard',$guard$
DECLARE item jsonb;
BEGIN
 IF NOT EXISTS(SELECT FROM knowledge_review_assignment a JOIN knowledge_source_revision r ON r.id=a.revision_id JOIN knowledge_source s ON s.id=r.source_id
  WHERE a.id=NEW.assignment_id AND a.revision_id=NEW.revision_id AND a.reviewer_user_id=NEW.reviewer_user_id AND a.status='ACTIVE' AND r.status='IN_REVIEW' AND r.tier_policy_version='DURI-1B-v1' AND s.owner_user_id<>NEW.reviewer_user_id)
 THEN RAISE EXCEPTION 'Invalid decision snapshot' USING ERRCODE='23514'; END IF;
 FOR item IN SELECT * FROM jsonb_array_elements(NEW.chunk_comments) LOOP
  IF jsonb_typeof(item)<>'object' OR NOT (item ? 'chunkId') OR NOT (item ? 'comment') OR (SELECT count(*) FROM jsonb_object_keys(item))<>2
  OR length(btrim(item->>'comment')) NOT BETWEEN 1 AND 4000 OR NOT EXISTS(SELECT FROM knowledge_chunk_revision WHERE revision_id=NEW.revision_id AND chunk_id=(item->>'chunkId')::uuid)
  THEN RAISE EXCEPTION 'Invalid decision chunk comment' USING ERRCODE='23514'; END IF;
 END LOOP;
 IF (SELECT count(*) FROM jsonb_array_elements(NEW.chunk_comments))<>(SELECT count(DISTINCT e->>'chunkId') FROM jsonb_array_elements(NEW.chunk_comments) e)
 THEN RAISE EXCEPTION 'Duplicate decision chunk comment' USING ERRCODE='23514'; END IF;
 RETURN NEW;
END $guard$),
 ('kg2_workflow_link',$guard$
DECLARE a knowledge_review_assignment; r knowledge_source_revision; d knowledge_review_decision;
BEGIN
 IF TG_TABLE_NAME='knowledge_review_assignment' THEN SELECT * INTO a FROM knowledge_review_assignment WHERE id=NEW.id;
 ELSE SELECT * INTO a FROM knowledge_review_assignment WHERE id=NEW.assignment_id; END IF;
 SELECT * INTO r FROM knowledge_source_revision WHERE id=a.revision_id;
 IF a.status='ACTIVE' AND r.status<>'IN_REVIEW' THEN RAISE EXCEPTION 'Active assignment requires review revision' USING ERRCODE='23514'; END IF;
 IF a.status='CANCELLED' AND (r.status<>'WITHDRAWN' OR NOT EXISTS(SELECT FROM knowledge_audit_event WHERE assignment_id=a.id AND action='WITHDRAWN' AND revision_id=r.id)) THEN RAISE EXCEPTION 'Cancellation requires withdrawal and audit' USING ERRCODE='23514'; END IF;
 IF a.status='REPLACED' AND NOT EXISTS(SELECT FROM knowledge_review_assignment WHERE replaces_assignment_id=a.id AND revision_id=r.id) THEN RAISE EXCEPTION 'Replacement missing' USING ERRCODE='23514'; END IF;
 IF a.status='COMPLETED' THEN
  SELECT * INTO d FROM knowledge_review_decision WHERE assignment_id=a.id;
  IF NOT FOUND OR r.status<>d.outcome OR NOT EXISTS(SELECT FROM knowledge_audit_event WHERE assignment_id=a.id AND revision_id=r.id AND action='DECIDED' AND actor_user_id=d.reviewer_user_id AND new_status=d.outcome)
  THEN RAISE EXCEPTION 'Completion requires decision state and audit' USING ERRCODE='23514'; END IF;
 END IF;
 IF NOT EXISTS(SELECT FROM knowledge_audit_event WHERE assignment_id=a.id AND revision_id=r.id AND action IN ('ASSIGNED','REASSIGNED') AND actor_user_id=a.assigned_by)
 THEN RAISE EXCEPTION 'Assignment requires atomic audit' USING ERRCODE='23514'; END IF;
 RETURN NULL;
END $guard$)
 ) v(name,body) LOOP
SELECT p.*
INTO existing
FROM pg_proc p
         JOIN pg_namespace n ON n.oid = p.pronamespace
WHERE n.nspname = '__SCHEMA__'
  AND p.proname = item.name;
IF
FOUND THEN
  IF existing.prosrc<>item.body OR existing.prosecdef OR existing.pronargs<>0 OR existing.prorettype<>'trigger'::regtype OR existing.proconfig IS DISTINCT FROM ARRAY['search_path=__SCHEMA__, pg_catalog, pg_temp']::text[] THEN RAISE EXCEPTION 'GOV002 conflicting guard';
END IF;
ELSE
  EXECUTE format('CREATE FUNCTION __SCHEMA__.%I() RETURNS trigger LANGUAGE plpgsql SECURITY INVOKER SET search_path=__SCHEMA__,pg_catalog,pg_temp AS %L',item.name,item.body);
END IF;
END LOOP;
END $functions$;
DO
$triggers$
BEGIN
 IF
NOT EXISTS(SELECT FROM pg_trigger WHERE tgrelid='__SCHEMA__.knowledge_review_assignment'::regclass AND tgname='kg2_assignment_guard') THEN
CREATE TRIGGER kg2_assignment_guard
    BEFORE INSERT OR UPDATE OR DELETE ON __SCHEMA__.knowledge_review_assignment FOR EACH ROW
EXECUTE FUNCTION __SCHEMA__.kg2_assignment_guard();
END IF;
 IF
NOT EXISTS(SELECT FROM pg_trigger WHERE tgrelid='__SCHEMA__.knowledge_review_assignment'::regclass AND tgname='kg2_assignment_no_truncate') THEN
CREATE TRIGGER kg2_assignment_no_truncate
    BEFORE TRUNCATE ON __SCHEMA__.knowledge_review_assignment FOR EACH STATEMENT EXECUTE FUNCTION __SCHEMA__.kg_immutable();
END IF;
 IF
NOT EXISTS(SELECT FROM pg_trigger WHERE tgrelid='__SCHEMA__.knowledge_review_decision'::regclass AND tgname='kg2_decision_guard') THEN
CREATE TRIGGER kg2_decision_guard
    BEFORE INSERT
    ON __SCHEMA__.knowledge_review_decision
    FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kg2_decision_guard();
END IF;
 IF
NOT EXISTS(SELECT FROM pg_trigger WHERE tgrelid='__SCHEMA__.knowledge_review_decision'::regclass AND tgname='kg2_decision_immutable') THEN
CREATE TRIGGER kg2_decision_immutable
    BEFORE UPDATE OR DELETE OR TRUNCATE ON __SCHEMA__.knowledge_review_decision FOR EACH STATEMENT
EXECUTE FUNCTION __SCHEMA__.kg_immutable();
END IF;
 IF
NOT EXISTS(SELECT FROM pg_trigger WHERE tgrelid='__SCHEMA__.knowledge_review_assignment'::regclass AND tgname='kg2_assignment_link') THEN
 CREATE
CONSTRAINT TRIGGER kg2_assignment_link AFTER INSERT OR
UPDATE ON __SCHEMA__.knowledge_review_assignment DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kg2_workflow_link();
END IF;
 IF
NOT EXISTS(SELECT FROM pg_trigger WHERE tgrelid='__SCHEMA__.knowledge_review_decision'::regclass AND tgname='kg2_decision_link') THEN
 CREATE
CONSTRAINT TRIGGER kg2_decision_link AFTER INSERT ON __SCHEMA__.knowledge_review_decision DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.kg2_workflow_link();
END IF;
END $triggers$;
DO
$privacy$
DECLARE
role_name text;
BEGIN
ALTER TABLE __SCHEMA__.knowledge_review_decision ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON __SCHEMA__.knowledge_review_decision FROM PUBLIC;
REVOKE ALL ON FUNCTION __SCHEMA__.kg2_decision_guard(),__SCHEMA__.kg2_workflow_link() FROM PUBLIC;
ALTER TABLE __SCHEMA__.knowledge_review_assignment ENABLE ROW LEVEL SECURITY;
REVOKE ALL ON __SCHEMA__.knowledge_review_assignment FROM PUBLIC;
REVOKE ALL ON FUNCTION __SCHEMA__.kg2_assignment_guard() FROM PUBLIC;
FOR role_name IN
SELECT rolname
FROM pg_roles
WHERE rolname IN ('anon', 'authenticated') LOOP
 EXECUTE format('REVOKE ALL ON __SCHEMA__.knowledge_review_assignment,__SCHEMA__.knowledge_review_decision FROM %I',role_name);
EXECUTE format('REVOKE ALL ON FUNCTION __SCHEMA__.kg2_decision_guard(),__SCHEMA__.kg2_workflow_link() FROM %I',
               role_name);
EXECUTE format('REVOKE ALL ON FUNCTION __SCHEMA__.kg2_assignment_guard() FROM %I', role_name);
END LOOP;
END $privacy$;
-- Read-only verifier is inspected by Java before invocation. Never repairs catalogs.
DO
$verifier$
DECLARE
body text := $kg2_body$
DECLARE
contract constant jsonb := $contract${
  "columns": [
    {
      "table_name": "knowledge_review_assignment",
      "name": "id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "revision_id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "reviewer_user_id",
      "type": "bigint",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "assigned_by",
      "type": "bigint",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "assigned_at",
      "type": "timestamp with time zone",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "assignment_reason",
      "type": "text",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "version",
      "type": "bigint",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "status",
      "type": "character varying(32)",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "closed_at",
      "type": "timestamp with time zone",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "closed_by",
      "type": "bigint",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "closure_reason",
      "type": "text",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "replaces_assignment_id",
      "type": "uuid",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "assignment_id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "revision_id",
      "type": "uuid",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "reviewer_user_id",
      "type": "bigint",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "decided_at",
      "type": "timestamp with time zone",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "outcome",
      "type": "character varying(32)",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "reason",
      "type": "text",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "assessed_tier",
      "type": "character varying(32)",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "tier_rationale",
      "type": "text",
      "not_null": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "conflict_of_interest_declared",
      "type": "boolean",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "checked_source",
      "type": "boolean",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "checked_faithfulness",
      "type": "boolean",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "checked_applicability",
      "type": "boolean",
      "not_null": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "chunk_comments",
      "type": "jsonb",
      "not_null": true
    }
  ],
  "constraints": [
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_actor",
      "definition": "FOREIGN KEY (assigned_by) REFERENCES __SCHEMA__.app_user(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_closer",
      "definition": "FOREIGN KEY (closed_by) REFERENCES __SCHEMA__.app_user(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_link",
      "definition": "TRIGGER DEFERRABLE INITIALLY DEFERRED"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_previous",
      "definition": "FOREIGN KEY (replaces_assignment_id, revision_id) REFERENCES __SCHEMA__.knowledge_review_assignment(id, revision_id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_reviewer",
      "definition": "FOREIGN KEY (reviewer_user_id) REFERENCES __SCHEMA__.app_user(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision",
      "definition": "FOREIGN KEY (revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision_tuple",
      "definition": "UNIQUE (id, revision_id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_state",
      "definition": "CHECK ((((status)::text = ANY ((ARRAY['ACTIVE'::character varying, 'COMPLETED'::character varying, 'REPLACED'::character varying, 'CANCELLED'::character varying])::text[])) AND (version >= 0) AND ((length(btrim(assignment_reason)) >= 1) AND (length(btrim(assignment_reason)) <= 4000)) AND ((((status)::text = 'ACTIVE'::text) AND (closed_at IS NULL) AND (closed_by IS NULL) AND (closure_reason IS NULL)) OR (((status)::text <> 'ACTIVE'::text) AND (closed_at >= assigned_at) AND (closed_by IS NOT NULL) AND ((length(btrim(closure_reason)) >= 1) AND (length(btrim(closure_reason)) <= 4000))))))"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_tuple",
      "definition": "UNIQUE (id, revision_id, reviewer_user_id)"
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "knowledge_review_assignment_pkey",
      "definition": "PRIMARY KEY (id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_assignment",
      "definition": "UNIQUE (assignment_id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_link",
      "definition": "TRIGGER DEFERRABLE INITIALLY DEFERRED"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_reviewer",
      "definition": "FOREIGN KEY (reviewer_user_id) REFERENCES __SCHEMA__.app_user(id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_revision",
      "definition": "UNIQUE (revision_id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_revision_fk",
      "definition": "FOREIGN KEY (revision_id) REFERENCES __SCHEMA__.knowledge_source_revision(id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_tuple",
      "definition": "FOREIGN KEY (assignment_id, revision_id, reviewer_user_id) REFERENCES __SCHEMA__.knowledge_review_assignment(id, revision_id, reviewer_user_id)"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_values",
      "definition": "CHECK ((((outcome)::text = ANY ((ARRAY['APPROVED'::character varying, 'CHANGES_REQUESTED'::character varying, 'REJECTED'::character varying])::text[])) AND ((assessed_tier)::text = ANY ((ARRAY['A'::character varying, 'B'::character varying, 'C'::character varying, 'D'::character varying, 'E'::character varying, 'UNKNOWN'::character varying])::text[])) AND (NOT conflict_of_interest_declared) AND ((length(btrim(reason)) >= 1) AND (length(btrim(reason)) <= 4000)) AND ((tier_rationale IS NULL) OR (length(tier_rationale) <= 4000)) AND (((assessed_tier)::text = 'UNKNOWN'::text) OR ((tier_rationale IS NOT NULL) AND (length(btrim(tier_rationale)) > 0))) AND (((outcome)::text <> 'APPROVED'::text) OR (((assessed_tier)::text <> 'UNKNOWN'::text) AND (tier_rationale IS NOT NULL) AND checked_source AND checked_faithfulness AND checked_applicability)) AND (jsonb_typeof(chunk_comments) = 'array'::text) AND (jsonb_array_length(chunk_comments) <= 20)))"
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "knowledge_review_decision_pkey",
      "definition": "PRIMARY KEY (id)"
    }
  ],
  "indexes": [
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_actor_index",
      "definition": "CREATE INDEX kg2_assignment_actor_index ON __SCHEMA__.knowledge_review_assignment USING btree (assigned_by)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_closer_index",
      "definition": "CREATE INDEX kg2_assignment_closer_index ON __SCHEMA__.knowledge_review_assignment USING btree (closed_by)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_previous_index",
      "definition": "CREATE INDEX kg2_assignment_previous_index ON __SCHEMA__.knowledge_review_assignment USING btree (replaces_assignment_id)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision_index",
      "definition": "CREATE INDEX kg2_assignment_revision_index ON __SCHEMA__.knowledge_review_assignment USING btree (revision_id)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_revision_tuple",
      "definition": "CREATE UNIQUE INDEX kg2_assignment_revision_tuple ON __SCHEMA__.knowledge_review_assignment USING btree (id, revision_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_tuple",
      "definition": "CREATE UNIQUE INDEX kg2_assignment_tuple ON __SCHEMA__.knowledge_review_assignment USING btree (id, revision_id, reviewer_user_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_one_active_assignment",
      "definition": "CREATE UNIQUE INDEX kg2_one_active_assignment ON __SCHEMA__.knowledge_review_assignment USING btree (revision_id) WHERE ((status)::text = 'ACTIVE'::text)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_reviewer_queue",
      "definition": "CREATE INDEX kg2_reviewer_queue ON __SCHEMA__.knowledge_review_assignment USING btree (reviewer_user_id, status, assigned_at DESC, id DESC)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "knowledge_review_assignment_pkey",
      "definition": "CREATE UNIQUE INDEX knowledge_review_assignment_pkey ON __SCHEMA__.knowledge_review_assignment USING btree (id)",
      "is_unique": true,
      "is_primary": true
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_assignment",
      "definition": "CREATE UNIQUE INDEX kg2_decision_assignment ON __SCHEMA__.knowledge_review_decision USING btree (assignment_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_reviewer_index",
      "definition": "CREATE INDEX kg2_decision_reviewer_index ON __SCHEMA__.knowledge_review_decision USING btree (reviewer_user_id)",
      "is_unique": false,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_revision",
      "definition": "CREATE UNIQUE INDEX kg2_decision_revision ON __SCHEMA__.knowledge_review_decision USING btree (revision_id)",
      "is_unique": true,
      "is_primary": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "knowledge_review_decision_pkey",
      "definition": "CREATE UNIQUE INDEX knowledge_review_decision_pkey ON __SCHEMA__.knowledge_review_decision USING btree (id)",
      "is_unique": true,
      "is_primary": true
    }
  ],
  "triggers": [
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_guard",
      "bits": 31,
      "function": "kg2_assignment_guard",
      "deferrable": false,
      "initially_deferred": false
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_link",
      "bits": 21,
      "function": "kg2_workflow_link",
      "deferrable": true,
      "initially_deferred": true
    },
    {
      "table_name": "knowledge_review_assignment",
      "name": "kg2_assignment_no_truncate",
      "bits": 34,
      "function": "kg_immutable",
      "deferrable": false,
      "initially_deferred": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_guard",
      "bits": 7,
      "function": "kg2_decision_guard",
      "deferrable": false,
      "initially_deferred": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_immutable",
      "bits": 58,
      "function": "kg_immutable",
      "deferrable": false,
      "initially_deferred": false
    },
    {
      "table_name": "knowledge_review_decision",
      "name": "kg2_decision_link",
      "bits": 5,
      "function": "kg2_workflow_link",
      "deferrable": true,
      "initially_deferred": true
    }
  ],
  "functions": [
    {
      "name": "kg2_assignment_guard",
      "hash": "89163a844159e8e304284d4fd4696d69"
    },
    {
      "name": "kg2_decision_guard",
      "hash": "e7a60a8f960f8e823b34032f31cac039"
    },
    {
      "name": "kg2_workflow_link",
      "hash": "d0c045992afaae002c8a52d236be39f3"
    }
  ]
}$contract$;
 t
oid; owner_id
oid; item
jsonb; tab
text; actual
record; role_row
record;
BEGIN
 owner_id
:=(SELECT relowner FROM pg_class WHERE oid=to_regclass('__SCHEMA__.knowledge_source'));
 FOREACH
tab IN ARRAY ARRAY['knowledge_review_assignment','knowledge_review_decision'] LOOP
  t:=to_regclass(format('%I.%I','__SCHEMA__',tab));
  IF
t IS NULL OR NOT EXISTS(SELECT FROM pg_class WHERE oid=t AND relkind='r' AND relowner=owner_id AND relrowsecurity AND NOT relforcerowsecurity AND NOT relispartition) THEN RETURN 'missing or incompatible workflow table';
END IF;
  IF
EXISTS(SELECT FROM pg_policy WHERE polrelid=t) THEN RETURN 'unreviewed workflow policy';
END IF;
  IF
EXISTS(SELECT FROM pg_class WHERE oid=t AND EXISTS(SELECT FROM aclexplode(coalesce(relacl,acldefault('r',relowner))) WHERE grantee=0)) THEN RETURN 'public table privilege';
END IF;
FOR role_row IN SELECT role_catalog.oid,role_catalog.rolname,role_catalog.rolsuper FROM pg_roles role_catalog WHERE role_catalog.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,role_catalog.oid,'MEMBER')) LOOP
   IF role_row.rolsuper OR pg_has_role(role_row.oid,owner_id,'MEMBER') OR has_table_privilege(role_row.oid,t,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER,MAINTAIN') OR has_any_column_privilege(role_row.oid,t,'SELECT,INSERT,UPDATE,REFERENCES') THEN RETURN 'browser table privilege';
END IF;
END LOOP;
  IF
(
SELECT count(*)
FROM pg_attribute
WHERE attrelid = t
  AND attnum > 0
  AND NOT attisdropped)<>(SELECT count(*) FROM jsonb_array_elements(contract->'columns') e WHERE e->>'table_name'=tab) THEN RETURN 'unexpected workflow column';
END IF;
  IF
EXISTS(SELECT FROM pg_constraint c WHERE c.conrelid=t AND NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'constraints') e WHERE e->>'table_name'=tab AND e->>'name'=c.conname)) THEN RETURN 'unexpected workflow constraint';
END IF;
  IF
EXISTS(SELECT FROM pg_index i JOIN pg_class k ON k.oid=i.indexrelid WHERE i.indrelid=t AND NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'indexes') e WHERE e->>'table_name'=tab AND e->>'name'=k.relname)) THEN RETURN 'unexpected workflow index';
END IF;
  IF
EXISTS(SELECT FROM pg_trigger g WHERE g.tgrelid=t AND NOT g.tgisinternal AND NOT EXISTS(SELECT FROM jsonb_array_elements(contract->'triggers') e WHERE e->>'table_name'=tab AND e->>'name'=g.tgname)) THEN RETURN 'unexpected workflow trigger';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'columns') LOOP IF NOT EXISTS(SELECT FROM pg_attribute a WHERE a.attrelid=to_regclass(format('%I.%I','__SCHEMA__',item->>'table_name')) AND a.attname=item->>'name'
    AND format_type(a.atttypid,a.atttypmod)=item->>'type' AND a.attnotnull=(item->>'not_null')::boolean AND a.attnum>0 AND NOT a.attisdropped AND a.attgenerated='' AND a.attidentity=''
    AND NOT EXISTS(SELECT FROM pg_attrdef d WHERE d.adrelid=a.attrelid AND d.adnum=a.attnum)) THEN RETURN 'workflow column drift';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'constraints') LOOP IF NOT EXISTS(SELECT FROM pg_constraint c WHERE c.conrelid=to_regclass(format('%I.%I','__SCHEMA__',item->>'table_name')) AND c.conname=item->>'name' AND c.convalidated AND c.conislocal AND c.coninhcount=0 AND pg_get_constraintdef(c.oid,false)=item->>'definition') THEN RETURN 'workflow constraint drift';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'indexes') LOOP IF NOT EXISTS(SELECT FROM pg_index i JOIN pg_class c ON c.oid=i.indexrelid WHERE i.indrelid=to_regclass(format('%I.%I','__SCHEMA__',item->>'table_name')) AND c.relname=item->>'name'
   AND i.indisvalid AND i.indisready AND i.indislive AND i.indisunique=(item->>'is_unique')::boolean AND i.indisprimary=(item->>'is_primary')::boolean AND NOT i.indnullsnotdistinct AND pg_get_indexdef(i.indexrelid)=item->>'definition') THEN RETURN 'workflow index drift';
END IF;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'functions') LOOP
SELECT p.*, l.lanname
INTO actual
FROM pg_proc p
         JOIN pg_namespace n ON n.oid = p.pronamespace
         JOIN pg_language l ON l.oid = p.prolang
WHERE n.nspname = '__SCHEMA__'
  AND p.proname = item ->>'name';
IF
NOT FOUND THEN RETURN 'workflow function missing';
END IF;
  IF
actual.pronargs<>0 OR actual.prorettype<>'trigger'::regtype OR actual.prosecdef OR actual.prokind<>'f' OR actual.lanname<>'plpgsql' OR actual.proowner<>owner_id
   OR actual.proconfig IS DISTINCT FROM ARRAY['search_path=__SCHEMA__, pg_catalog, pg_temp']::text[]
   OR md5(replace(replace(actual.prosrc,chr(13)||chr(10),chr(10)),'__SCHEMA__',repeat(chr(95),2)||'SCHEMA'||repeat(chr(95),2)))<>item->>'hash' THEN RETURN 'workflow function drift';
END IF;
  IF
EXISTS(SELECT FROM aclexplode(coalesce(actual.proacl,acldefault('f',actual.proowner))) WHERE grantee=0) THEN RETURN 'public function privilege';
END IF;
FOR role_row IN SELECT role_catalog.oid,role_catalog.rolname,role_catalog.rolsuper FROM pg_roles role_catalog WHERE role_catalog.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,role_catalog.oid,'MEMBER')) LOOP
   IF has_function_privilege(role_row.oid,actual.oid,'EXECUTE') THEN RETURN 'browser function privilege';
END IF;
END LOOP;
END LOOP;
FOR item IN
SELECT *
FROM jsonb_array_elements(contract -> 'triggers') LOOP IF NOT EXISTS(SELECT FROM pg_trigger t JOIN pg_proc p ON p.oid=t.tgfoid WHERE t.tgrelid=to_regclass(format('%I.%I','__SCHEMA__',item->>'table_name'))
   AND t.tgname=item->>'name' AND t.tgtype=(item->>'bits')::int AND t.tgenabled IN ('O','A') AND t.tgqual IS NULL AND t.tgnargs=0 AND t.tgattr=''::int2vector
   AND t.tgdeferrable=(item->>'deferrable')::boolean AND t.tginitdeferred=(item->>'initially_deferred')::boolean AND t.tgparentid=0 AND t.tgoldtable IS NULL AND t.tgnewtable IS NULL
   AND p.pronamespace='__SCHEMA__'::regnamespace AND p.proname=item->>'function' AND p.pronargs=0) THEN RETURN 'workflow trigger drift';
END IF;
END LOOP;
RETURN NULL;
END $kg2_body$; actual
record;
BEGIN
SELECT p.*
INTO actual
FROM pg_proc p
         JOIN pg_namespace n ON n.oid = p.pronamespace
WHERE n.nspname = '__SCHEMA__'
  AND p.proname = 'kg2_schema_problem';
IF
FOUND THEN
  IF actual.prosrc<>body OR actual.prosecdef OR actual.prokind<>'f' OR actual.proowner<>current_user::regrole OR actual.prolang<>(SELECT oid FROM pg_language WHERE lanname='plpgsql') OR actual.proisstrict OR actual.proretset OR actual.proleakproof OR actual.provolatile<>'v' OR actual.pronargs<>0 OR actual.prorettype<>'text'::regtype OR actual.proconfig IS DISTINCT FROM ARRAY['search_path=pg_catalog']::text[] THEN RAISE EXCEPTION 'GOV002 conflicting verifier';
END IF;
ELSE EXECUTE format('CREATE FUNCTION __SCHEMA__.kg2_schema_problem() RETURNS text LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS %L',body);
END IF;
END $verifier$;
REVOKE ALL ON FUNCTION __SCHEMA__.kg2_schema_problem() FROM PUBLIC;
DO
$verifier_privacy$
DECLARE
r record; f
oid:='__SCHEMA__.kg2_schema_problem()'::regprocedure;
BEGIN
FOR r IN
SELECT oid, rolname
FROM pg_roles
WHERE rolname IN ('anon', 'authenticated') LOOP
 EXECUTE format('REVOKE ALL ON FUNCTION __SCHEMA__.kg2_schema_problem() FROM %I',r.rolname);
IF
has_function_privilege(r.oid,f,'EXECUTE') THEN RAISE EXCEPTION 'GOV002 inherited verifier privilege';
END IF;
END LOOP;
 IF EXISTS(SELECT FROM (SELECT role_catalog.oid,role_catalog.rolname,role_catalog.rolsuper FROM pg_roles role_catalog WHERE role_catalog.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,role_catalog.oid,'MEMBER'))) browser WHERE has_function_privilege(browser.oid,f,'EXECUTE')) THEN RAISE EXCEPTION 'GOV002 indirect verifier privilege'; END IF;
END $verifier_privacy$;
DO
$verify$
BEGIN IF __SCHEMA__.kg2_schema_problem() IS NOT NULL THEN RAISE EXCEPTION 'GOV002 verification failed: %',__SCHEMA__.kg2_schema_problem();
END IF;
END $verify$;
COMMIT;
