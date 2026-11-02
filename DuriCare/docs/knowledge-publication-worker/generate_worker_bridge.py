"""Explicit bridge from authenticated merged package A; never run at startup.

No foundation resource/generator is modified. Expected worker catalog is derived
only from the pinned A catalog and these reviewed deterministic function bodies.
Disposable tests compare actual PostgreSQL definitions with it independently.
"""
from pathlib import Path
import re,json,hashlib
root=Path(__file__).resolve().parents[2]; docs=Path(__file__).resolve().parent; dest=root/'src/main/resources/db'
source=(dest/'knowledge-publication-foundation.sql').read_text(encoding='utf8').replace('\r\n','\n')
def body(name):return re.search(r'CREATE OR REPLACE FUNCTION __SCHEMA__\.'+name+r'\(.*?AS \$kp_body\$(.*?)\$kp_body\$;',source,re.S).group(1)
def txt(name):return '\n'+(docs/name).read_text(encoding='utf8').replace('\r\n','\n')
functions={}
canonical=body('kp_canonical')
needle="  IF value ? 'chunks' THEN"
assert needle in canonical
canonical=canonical.replace(needle,"""  IF value ? 'points' AND value->>'kind'='INDEX' THEN keys:=ARRAY['kind','publicationId','jobId','runId','fence','manifestHash','fingerprintHash','points'];
  ELSIF value ? 'targetIndexRunIds' AND value->>'kind'='CLEANUP' THEN keys:=ARRAY['kind','publicationId','jobId','runId','fence','targetIndexRunIds','absent'];
  ELSIF value ? 'pointId' THEN keys:=ARRAY['pointId','chunkId','chunkHash','contentHash'];
  ELSIF value ? 'chunks' THEN""")
functions['kp_canonical']=('value jsonb','text',canonical)
guard=body('kp_guard').replace('m jsonb;','m jsonb; j record;')
event_end="  END IF; RETURN NEW;\n END IF;\n IF TG_TABLE_NAME='knowledge_publication_head'"
assert guard.count(event_end)==1
guard=guard.replace(event_end,"  END IF;\n"+txt('worker-event-guard.sql.txt')+"  RETURN NEW;\n END IF;\n IF TG_TABLE_NAME='knowledge_publication_head'",1)
start=guard.index('   -- Package A');end=guard.index('   RETURN NEW;',start)
guard=guard[:start]+"""   IF NEW.status IS DISTINCT FROM OLD.status AND NOT ((OLD.status='PENDING' AND NEW.status IN ('ACTIVE','REVOKED'))
     OR (OLD.status='ACTIVE' AND NEW.status IN ('SUPERSEDED','REVOKED')) OR (OLD.status='SUPERSEDED' AND NEW.status='REVOKED'))
    THEN RAISE EXCEPTION 'Invalid publication transition' USING ERRCODE='23514'; END IF;
   IF NEW.status='ACTIVE' AND (OLD.status<>'PENDING' OR NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication_run x
     JOIN __SCHEMA__.knowledge_publication_job y ON y.id=x.job_id WHERE x.id=NEW.accepted_run_id AND x.publication_id=NEW.id
     AND x.status='SUCCEEDED' AND y.kind='INDEX' AND y.status='SUCCEEDED' AND __SCHEMA__.kp_receipt_valid(x.id)))
    THEN RAISE EXCEPTION 'Activation requires verified run' USING ERRCODE='23514'; END IF;
   IF NOT(OLD.status='PENDING' AND NEW.status='ACTIVE') AND (NEW.accepted_run_id IS DISTINCT FROM OLD.accepted_run_id OR NEW.activated_at IS DISTINCT FROM OLD.activated_at)
    THEN RAISE EXCEPTION 'Immutable activation history' USING ERRCODE='23514'; END IF;
   IF NEW.status='ACTIVE' AND (NEW.superseded_at IS NOT NULL OR NEW.revoked_at IS NOT NULL)
    OR NEW.status='SUPERSEDED' AND NEW.superseded_at IS NULL THEN RAISE EXCEPTION 'Invalid lifecycle timestamps' USING ERRCODE='23514'; END IF;
   IF NOT(OLD.status='ACTIVE' AND NEW.status='SUPERSEDED') AND NEW.superseded_at IS DISTINCT FROM OLD.superseded_at
    OR NOT(OLD.status IN ('PENDING','ACTIVE','SUPERSEDED') AND NEW.status='REVOKED') AND NEW.revoked_at IS DISTINCT FROM OLD.revoked_at
    THEN RAISE EXCEPTION 'Immutable lifecycle history' USING ERRCODE='23514'; END IF;
"""+guard[end:]
start=guard.index(" IF TG_TABLE_NAME='knowledge_publication_job' THEN")
guard=guard[:start]+txt('job-run-guard.sql.txt')
functions['kp_guard']=('','trigger',guard)
coherent=body('kp_coherent')
coherent=coherent.replace(" IF h.active_publication_id IS NOT NULL THEN RAISE EXCEPTION 'Activation gate not installed' USING ERRCODE='23514'; END IF;", """ IF (SELECT count(*) FROM __SCHEMA__.knowledge_publication WHERE source_id=s AND status='ACTIVE')<>(CASE WHEN h.active_publication_id IS NULL THEN 0 ELSE 1 END)
  OR (h.active_publication_id IS NOT NULL AND NOT EXISTS(SELECT FROM __SCHEMA__.knowledge_publication WHERE id=h.active_publication_id AND source_id=s AND status='ACTIVE'))
  THEN RAISE EXCEPTION 'Active head mismatch' USING ERRCODE='23514'; END IF;""")
coherent=coherent.replace("e.actor_kind='ADMIN';","(e.actor_kind='ADMIN' OR e.action='ACTIVATED');")
coherent=coherent.replace(' RETURN NULL;\nEND',txt('worker-coherence.sql.txt')+' RETURN NULL;\nEND')
functions['kp_coherent']=('','trigger',coherent)
functions['kp_snapshot_valid']=('p_id uuid','boolean',txt('snapshot.sql.txt'))
functions['kp_point_id']=('p_id uuid, r_id uuid, c_id uuid','uuid',"""
DECLARE h text:=md5('duricare:govpub:v1:'||p_id::text||':'||r_id::text||':'||c_id::text);
BEGIN RETURN (substr(h,1,12)||'3'||substr(h,14,3)||lpad(to_hex((get_byte(decode(h,'hex'),8)&63)|128),2,'0')||substr(h,19))::uuid; END
""")
functions['kp_receipt_valid']=('r_id uuid','boolean',txt('receipt.sql.txt'))
expected=json.loads((dest/'knowledge-publication-catalog.json').read_text(encoding='utf8'))
metadata=expected['functions'][0][2:]
rows=[]
for name,(args,returns,b) in functions.items():
 row=[name,b,False,'v','u',False,False,False,'plpgsql',['search_path=pg_catalog'],args,returns];rows.append(row)
expected['functions']=sorted(rows,key=lambda x:x[0])
query=(root/'docs/knowledge-publication/catalog-query.sql.txt').read_text(encoding='utf8').strip()
oldnames="'kp_canonical','kp_guard','kp_coherent'"; names=','.join("'"+n+"'" for n in functions)
query=query.replace(oldnames,names)
oldverifier=re.search(r'\$publication_catalog\$(.*?)\$publication_catalog\$',source,re.S).group(1)
verifier=re.sub(r'\$expected\$.*?\$expected\$',lambda _: '$expected$'+json.dumps(expected,ensure_ascii=False)+'$expected$',oldverifier,flags=re.S)
verifier=verifier.replace(oldnames,names).replace("'kp_canonical','kp_guard','kp_coherent','kp_schema_problem'",names+",'kp_schema_problem'")
def authenticate(value,tag):return f"""SELECT count(*)=1 AND coalesce(bool_and(md5(replace(p.prosrc,chr(13)||chr(10),chr(10)))=md5(replace(${tag}${value}${tag}$,chr(13)||chr(10),chr(10)))
 AND NOT p.prosecdef AND p.prokind='f' AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof AND p.provolatile='v' AND p.proparallel='u'
 AND p.prolang=(SELECT oid FROM pg_language WHERE lanname='plpgsql') AND p.pronargs=0 AND p.prorettype='text'::regtype AND p.proconfig=ARRAY['search_path=pg_catalog']::text[]
 AND p.proowner=current_user::regrole),false) INTO trusted FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='__SCHEMA__' AND p.proname='kp_schema_problem';"""
sql=f"""-- RAG-PUB-001B explicit worker bridge. Review only; execute solely with separate target authorization.
-- Activation/reader remain unavailable in the application runtime; this is not a release gate approval.
BEGIN;
SET LOCAL lock_timeout='5s';
SET LOCAL statement_timeout='60s';
LOCK TABLE __SCHEMA__.knowledge_publication_head,__SCHEMA__.knowledge_publication,__SCHEMA__.knowledge_publication_job,__SCHEMA__.knowledge_publication_run,__SCHEMA__.knowledge_publication_event IN ACCESS EXCLUSIVE MODE;
DO $preflight$ DECLARE trusted boolean; BEGIN
 IF '__SCHEMA__' !~ '^[a-z_][a-z0-9_]{{0,62}}$' OR current_user::regrole<>(SELECT relowner FROM pg_class WHERE oid='__SCHEMA__.knowledge_source'::regclass)
  THEN RAISE EXCEPTION 'Invalid schema or owner'; END IF;
 {authenticate(oldverifier,'foundation_verifier')}
 IF NOT trusted THEN {authenticate(verifier,'worker_verifier')} END IF;
 IF NOT trusted THEN RAISE EXCEPTION 'Untrusted publication bridge prerequisite'; END IF;
 IF __SCHEMA__.kp_schema_problem() IS NOT NULL THEN RAISE EXCEPTION 'Publication bridge prerequisite drift'; END IF;
 -- Fail rather than overwrite an unknown helper on first installation.
 IF EXISTS(SELECT FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='__SCHEMA__'
  AND p.proname IN ('kp_snapshot_valid','kp_point_id','kp_receipt_valid')) THEN
  {authenticate(verifier,'repeat_verifier')}
  IF NOT trusted THEN RAISE EXCEPTION 'Unexpected existing worker helpers'; END IF;
 END IF;
END $preflight$;
"""
for name,(args,returns,b) in functions.items():sql+=f'CREATE OR REPLACE FUNCTION __SCHEMA__.{name}({args}) RETURNS {returns} LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS $worker_body${b}$worker_body$;\n'
sql+=f'CREATE OR REPLACE FUNCTION __SCHEMA__.kp_schema_problem() RETURNS text LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS $worker_catalog${verifier}$worker_catalog$;\n'
for name,(args,_,_) in functions.items():
 signature=', '.join(x.strip().split()[-1] for x in args.split(',')) if args else ''
 sql+=f'REVOKE ALL ON FUNCTION __SCHEMA__.{name}({signature}) FROM PUBLIC;\n'
sql+="""DO $privacy$ DECLARE f record; b record; BEGIN
FOR f IN SELECT p.oid::regprocedure identity FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='__SCHEMA__' AND p.proname IN ("""+names+""",'kp_schema_problem') LOOP
 FOR b IN SELECT rolname FROM pg_roles WHERE rolname IN ('anon','authenticated') LOOP EXECUTE format('REVOKE ALL ON FUNCTION %s FROM %I',f.identity,b.rolname); END LOOP;
END LOOP;
IF __SCHEMA__.kp_schema_problem() IS NOT NULL THEN RAISE EXCEPTION 'Worker bridge catalog verification failed: %',__SCHEMA__.kp_schema_problem(); END IF;
END $privacy$;
COMMIT;
"""
(dest/'knowledge-publication-worker.sql').write_text(sql,encoding='utf8',newline='\n')
(dest/'knowledge-publication-worker-catalog.json').write_text(json.dumps(expected,ensure_ascii=False,separators=(',',':'))+'\n',encoding='utf8')
(docs/'worker-catalog-query.sql.txt').write_text(query+'\n',encoding='utf8')
print('Generated explicit worker bridge; original A resources unchanged')
