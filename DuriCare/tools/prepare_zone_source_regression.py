"""Provision legacy-suite prerequisites only in the owned disposable cluster.

No production URL/credentials accepted. Retains databases/roles/volumes.
"""
import argparse,json,subprocess
from pathlib import Path

def main():
    p=argparse.ArgumentParser();p.add_argument('--evidence',type=Path,required=True);a=p.parse_args()
    name='duricare-zone-source-002-pg'
    info=json.loads(subprocess.check_output(['docker','inspect','--format','{{json .}}',name]))
    if info['Config']['Labels'].get('duricare.task')!='ZONE-SOURCE-002' or not info['State']['Running']:raise SystemExit('Owned disposable fixture not ready')
    def sql(text,db='duricare_zone_source_test'):
        return subprocess.check_output(['docker','exec','-i',name,'psql','-X','-qAt','-v','ON_ERROR_STOP=1','-U','test_zs_admin','-d',db],input=text.encode()).decode()
    # Deliberately fail if names already exist: do not adopt/rewrite unknown roles.
    sql("""
CREATE ROLE test_import_regression LOGIN PASSWORD 'TEST_ONLY_IMPORT_REGRESSION' NOSUPERUSER NOBYPASSRLS NOCREATEDB CREATEROLE;
CREATE ROLE test_import_browser LOGIN PASSWORD 'TEST_ONLY_IMPORT_BROWSER' NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT NOBYPASSRLS;
CREATE ROLE test_import_runtime LOGIN PASSWORD 'TEST_ONLY_IMPORT_RUNTIME' NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
CREATE ROLE anon NOLOGIN NOSUPERUSER NOCREATEROLE NOBYPASSRLS;
CREATE ROLE authenticated NOLOGIN NOSUPERUSER NOCREATEROLE NOBYPASSRLS;
GRANT anon,authenticated TO test_import_regression WITH ADMIN OPTION;
CREATE ROLE owner001_browser_reader NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
GRANT owner001_browser_reader TO anon;
GRANT owner001_browser_reader TO test_import_regression WITH ADMIN OPTION;
CREATE DATABASE knowledge_import_test OWNER test_import_regression;
CREATE ROLE test_wx_owner NOLOGIN NOSUPERUSER NOCREATEROLE NOBYPASSRLS;
CREATE ROLE test_wx_runtime LOGIN PASSWORD 'TEST_ONLY_WX_RUNTIME' NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
CREATE ROLE duricare_runtime NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
CREATE ROLE postgres LOGIN PASSWORD 'TEST_ONLY_LEGACY_POSTGRES' NOSUPERUSER NOCREATEDB CREATEROLE BYPASSRLS;
CREATE DATABASE weather_history_test OWNER test_zs_admin;
""")
    sql('GRANT ALL ON SCHEMA public TO test_import_regression;GRANT CONNECT ON DATABASE knowledge_import_test TO test_import_browser;GRANT CONNECT,CREATE ON DATABASE knowledge_import_test TO test_import_runtime;GRANT USAGE,CREATE ON SCHEMA public TO test_import_runtime;',db='knowledge_import_test')
    sql('GRANT CREATE ON DATABASE weather_history_test TO test_wx_owner,postgres;GRANT duricare_runtime TO postgres WITH ADMIN OPTION;',db='weather_history_test')
    inventory=json.loads(sql("SELECT json_build_object('roles',(SELECT json_agg(json_build_object('name',rolname,'login',rolcanlogin,'superuser',rolsuper,'createRole',rolcreaterole,'bypassRls',rolbypassrls) ORDER BY rolname) FROM pg_roles WHERE rolname IN('test_zs_admin','test_import_regression','test_import_browser','anon','authenticated','test_wx_owner','test_wx_runtime','duricare_runtime','postgres')),'databases',(SELECT json_agg(datname ORDER BY datname) FROM pg_database WHERE datname IN('duricare_zone_source_test','knowledge_import_test','weather_history_test')))::text"))
    a.evidence.parent.mkdir(parents=True,exist_ok=True)
    if a.evidence.exists():raise SystemExit('Preserve existing evidence')
    a.evidence.write_text(json.dumps({'containerId':info['Id'],'scope':'task-owned local disposable prerequisites only','inventory':inventory},indent=2)+'\n',encoding='utf-8')
    print('PASS: owned disposable regression roles/databases provisioned; no production operation')
if __name__=='__main__':main()
