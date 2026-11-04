"""Deterministic explicit expansion. No database/network; pinned worker prerequisites only."""
from pathlib import Path
import re,json
root=Path(__file__).resolve().parents[2];docs=Path(__file__).parent;dest=root/'src/main/resources/db'
worker=(dest/'knowledge-publication-worker.sql').read_text(encoding='utf8')
verifier=re.search(r'\$worker_catalog\$(.*?)\$worker_catalog\$',worker,re.S).group(1)
catalog=(dest/'knowledge-publication-worker-catalog.json').read_text(encoding='utf8').strip()
query=(dest/'publication-catalog-readonly.sql').read_text(encoding='utf8').strip().replace('__FUNCTIONS__',"'kp_canonical','kp_guard','kp_coherent','kp_snapshot_valid','kp_point_id','kp_receipt_valid'")
body=(docs/'evidence-expand-body.sql.txt').read_text(encoding='utf8')
privacy=verifier[verifier.index(' FOR owned_table IN'):verifier.rindex(' RETURN NULL;')]
privacy=re.sub(r"RETURN '([^']*)';",r"RAISE EXCEPTION '\1';",privacy)
sql="""-- RAG-INT-001 explicit additive evidence expansion. Never run by startup.
-- Separate HUMAN target/backup/operator approval required; retain columns for rollback.
BEGIN;
SET LOCAL search_path=pg_catalog;
SET LOCAL lock_timeout='5s';
SET LOCAL statement_timeout='60s';
LOCK TABLE __SCHEMA__.agent_message,__SCHEMA__.alert IN ACCESS EXCLUSIVE MODE;
DO $publication_prerequisite$
DECLARE trusted boolean; actual jsonb; owned_table record; b record; f record; expected jsonb:=$expected_catalog$"""+catalog+"""$expected_catalog$::jsonb;
BEGIN
 IF '__SCHEMA__' !~ '^[a-z_][a-z0-9_]{0,62}$' THEN RAISE EXCEPTION 'Invalid evidence schema'; END IF;
 SELECT count(*)=1 AND coalesce(bool_and(md5(replace(p.prosrc,chr(13)||chr(10),chr(10)))=md5(replace($approved_worker$"""+verifier+"""$approved_worker$,chr(13)||chr(10),chr(10)))
  AND NOT p.prosecdef AND p.prokind='f' AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof
  AND p.provolatile='v' AND p.proparallel='u' AND p.pronargs=0 AND p.prorettype='text'::regtype
  AND p.prolang=(SELECT oid FROM pg_language WHERE lanname='plpgsql') AND p.proconfig=ARRAY['search_path=pg_catalog']::text[]
  AND p.proowner=current_user::regrole),false) INTO trusted
 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='__SCHEMA__' AND p.proname='kp_schema_problem';
 IF NOT trusted THEN RAISE EXCEPTION 'Untrusted corrected worker prerequisite'; END IF;
 """+query+""" INTO actual;
 IF actual IS DISTINCT FROM expected THEN RAISE EXCEPTION 'Worker prerequisite catalog drift'; END IF;
"""+privacy+"\nEND $publication_prerequisite$;\n"+body+"\nCOMMIT;\n"
(dest/'governed-evidence-expand.sql').write_text(sql,encoding='utf8',newline='\n')
print('Generated deterministic additive evidence SQL; pinned worker prerequisite and privacy/column drift checks')
