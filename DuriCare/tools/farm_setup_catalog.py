"""Generate the reviewed readiness catalog only on the owned disposable fixture.

No real DB URLs, credentials, environment files, app startup or production paths.
Creates a fresh private schema/runtime role; retains them as fixture evidence.
"""
from pathlib import Path
import argparse,json,subprocess,uuid

def main():
    args=argparse.ArgumentParser();args.add_argument('--owned-disposable-container',required=True)
    opt=args.parse_args();name=opt.owned_disposable_container
    if name!='duricare-farm-setup-001-pg':raise SystemExit('Refuse non-fixture container')
    def docker(*a,input=None):return subprocess.check_output(['docker',*a],input=input,stderr=subprocess.PIPE).decode()
    labels=json.loads(docker('inspect','--format','{{json .Config.Labels}}',name))
    if labels.get('duricare.task')!='FARM-SETUP-001' or labels.get('duricare.fixture')!='disposable':raise SystemExit('Fixture ownership mismatch')
    root=Path(__file__).resolve().parents[1]/'src/main/resources/db'
    schema='test_fs_catalog_'+uuid.uuid4().hex;role='test_fs_role_'+uuid.uuid4().hex
    expansion=(root/'farm-setup-expand.sql').read_text(encoding='utf-8').replace('__SETUP_SCHEMA__',schema).replace('__RUNTIME_ROLE__',role)
    query=(root/'farm-setup-catalog-query.sql').read_text(encoding='utf-8').replace('__SETUP_SCHEMA__',schema)
    def sql(text):return docker('exec','-i',name,'psql','-X','-qAt','-v','ON_ERROR_STOP=1','-U','test_admin','-d','duricare_farm_setup_test',input=text.encode())
    sql('CREATE ROLE '+role+' NOLOGIN NOCREATEROLE NOBYPASSRLS;\n'+expansion)
    catalog=json.loads(sql('SET search_path=pg_catalog;\n'+query).replace(schema+'.','__SETUP_SCHEMA__.'))
    path=root/'farm-setup-catalog.json'
    if path.exists():
        if json.loads(path.read_bytes())!=catalog:raise SystemExit('Catalog drift; preserve existing resource and review exact delta')
    else:path.write_text(json.dumps(catalog,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'status':'PASS','container':name,'fixtureSchema':schema,'fixtureRole':role,'catalog':str(path)}))
if __name__=='__main__':main()
