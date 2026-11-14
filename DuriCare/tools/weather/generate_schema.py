"""Generate reviewed explicit SQL, never connect a DB or run migrations at startup."""
from pathlib import Path
import argparse,hashlib,json
ROOT=Path(__file__).resolve().parents[2]
parser=argparse.ArgumentParser();parser.add_argument('--source',type=Path);parser.add_argument('--output',type=Path);parser.add_argument('--check',action='store_true');args=parser.parse_args()
packet=ROOT/'docs/weather-001/c0-v2';manifest=json.loads((packet/'CONTRACT-MANIFEST.json').read_text())
assert manifest['packetSha256']=='5c9f680599d66c050e4eeda69c7ee92c662710b5d19bc7b743894b322856c0e5'
source=(args.source or packet/'SCHEMA-PROPOSAL.sql').read_text(encoding='utf-8').replace('\r\n','\n')
expected=next(x['sha256'] for x in manifest['files'] if x['path']=='SCHEMA-PROPOSAL.sql');assert hashlib.sha256(source.encode()).hexdigest()==expected,'Source differs from approved SQL proposal'
ddl='\n'.join(line for line in source.splitlines() if not line.lstrip().startswith('--')).replace('public.','__SCHEMA__.')
tables=['wx_location_version','wx_job','wx_attempt','wx_capture','wx_value_revision','wx_capture_value','wx_evidence_receipt','wx_worker_slot','wx_evidence_use','wx_query_snapshot']
sql='-- WEATHER-001 explicit expansion; generated from approved C0-v2. NEVER auto-executed.\n-- Bind reviewed lower-case __SCHEMA__, __OWNER__, __RUNTIME__ identifiers separately.\nBEGIN;\nSET LOCAL lock_timeout=\'2s\';\nSET LOCAL statement_timeout=\'30s\';\nSET LOCAL ROLE __OWNER__;\n'+ddl+'\n'
sql+='''
CREATE FUNCTION __SCHEMA__.wx_fence_guard() RETURNS trigger
LANGUAGE plpgsql SET search_path = pg_catalog AS $$
BEGIN
    IF NEW.fence_epoch < OLD.fence_epoch THEN RAISE EXCEPTION 'wx_fence_rewind'; END IF;
    IF TG_TABLE_NAME = 'wx_job' THEN
        IF NEW.version <= OLD.version THEN RAISE EXCEPTION 'wx_version_not_advanced'; END IF;
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER wx_job_fence_guard BEFORE UPDATE ON __SCHEMA__.wx_job FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.wx_fence_guard();
CREATE TRIGGER wx_slot_fence_guard BEFORE UPDATE ON __SCHEMA__.wx_worker_slot FOR EACH ROW EXECUTE FUNCTION __SCHEMA__.wx_fence_guard();
INSERT INTO __SCHEMA__.wx_worker_slot(id) VALUES (0),(1),(2),(3),(4);
GRANT USAGE ON SCHEMA __SCHEMA__ TO __RUNTIME__;
GRANT SELECT(weather_location_revision) ON __SCHEMA__.farm TO __RUNTIME__;
'''
for table in tables:sql+=f'REVOKE ALL ON __SCHEMA__.{table} FROM PUBLIC, __RUNTIME__;\nGRANT SELECT ON __SCHEMA__.{table} TO __RUNTIME__;\n'
for table in tables:
 if table!='wx_worker_slot':sql+=f'GRANT INSERT ON __SCHEMA__.{table} TO __RUNTIME__;\n'
sql+='''GRANT UPDATE(enrolled,enrollment_version) ON __SCHEMA__.wx_location_version TO __RUNTIME__;
GRANT UPDATE(next_chunk,state,version,fence_epoch,lease_owner,lease_until,next_attempt_at,started_at,finished_at,safe_error_code) ON __SCHEMA__.wx_job TO __RUNTIME__;
GRANT UPDATE(started_at,finished_at,safe_error_code,http_status,response_bytes,outcome) ON __SCHEMA__.wx_attempt TO __RUNTIME__;
GRANT UPDATE(lease_owner,lease_until,fence_epoch) ON __SCHEMA__.wx_worker_slot TO __RUNTIME__;
REVOKE ALL ON FUNCTION __SCHEMA__.wx_farm_revision_guard(), __SCHEMA__.wx_fence_guard(), __SCHEMA__.wx_expire_query_snapshots() FROM PUBLIC, __RUNTIME__;
GRANT EXECUTE ON FUNCTION __SCHEMA__.wx_expire_query_snapshots() TO __RUNTIME__;
COMMIT;
'''
out=args.output or ROOT/'src/main/resources/db/weather-history-expansion.sql';out.parent.mkdir(parents=True,exist_ok=True)
if args.check:assert out.read_bytes()==sql.encode(),'Generated SQL drift'
else:out.write_text(sql,encoding='utf-8',newline='\n')
print('Reviewed SQL generation PASS',hashlib.sha256(sql.encode()).hexdigest())
