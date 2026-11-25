"""Capture reviewed SQL catalog only from the owned ZS disposable container. No real target support."""
from pathlib import Path
import subprocess,json,uuid,re,hashlib

ROOT=Path(__file__).resolve().parents[1]
CONTAINER='duricare-zone-source-002-pg'
def main():
 state=json.loads(subprocess.check_output(['docker','inspect','--format','{{json .}}',CONTAINER]))
 assert state['Config']['Labels'].get('duricare.task')=='ZONE-SOURCE-002'
 assert state['Config']['Labels'].get('duricare.fixture')=='disposable'
 assert state['State']['Running']
 ports=state['NetworkSettings']['Ports']['5432/tcp']
 assert len(ports)==1 and ports[0]['HostIp']=='127.0.0.1'
 out=ROOT/'target/zone-source-catalog-capture'/uuid.uuid4().hex;out.mkdir(parents=True,exist_ok=False)
 def sql(body):
  result=subprocess.run(['docker','exec','-i',CONTAINER,'psql','-X','-v','ON_ERROR_STOP=1','-A','-t','-q','-U','test_zs_admin','-d','duricare_zone_source_test'],input=body.encode('utf-8'),capture_output=True)
  with (out/'postgres.log').open('ab') as f:f.write(result.stdout+result.stderr)
  if result.returncode:raise RuntimeError(result.stderr.decode('utf-8',errors='replace'))
  return result.stdout.decode('utf-8').strip()
 suffix=uuid.uuid4().hex
 app='test_zs_catalog_'+suffix;private='test_zs_ops_'+suffix
 assert re.fullmatch(r'test_zs_catalog_[a-f0-9]{32}',app)
 guard="DO $$ BEGIN IF current_database()<>'duricare_zone_source_test' OR current_user<>'test_zs_admin' THEN RAISE EXCEPTION 'NOT_OWNED_FIXTURE'; END IF; END $$;\n"
 fixture=(ROOT/'src/test/java/ctu/project/DuriCare/device/source/SourceDatabaseFixture.java').read_text(encoding='utf-8').split('void legacy()',1)[1].split('@AfterEach',1)[0]
 literals=[json.loads(m.group(1)) for m in re.finditer(r'sql\(("(?:[^"\\]|\\.)*")\);',fixture)]
 sql(guard+'CREATE SCHEMA '+app+'; SET search_path='+app+',pg_catalog;\n'+'\n'.join(s.rstrip(';')+';' for s in literals))
 sql((ROOT/'src/main/resources/db/iot-004-expand.sql').read_text(encoding='utf-8').replace('__SCHEMA__',app))
 expansion=(ROOT/'src/main/resources/db/zone-source-expand.sql').read_text(encoding='utf-8').replace('__APP_SCHEMA__',app).replace('__RUNTIME_ROLE__','test_zs_admin').replace('duricare_source_ops',private)
 (out/'fixture-expansion.sql').write_text(expansion,encoding='utf-8',newline='\n')
 sql(expansion)
 query=(ROOT/'src/main/resources/db/zone-source-catalog-query.sql').read_text(encoding='utf-8').replace('__APP_SCHEMA__',app).replace('__SETUP_SCHEMA__',private)
 raw=sql(query).replace(private+'.','__SETUP_SCHEMA__.').replace(app+'.','__APP_SCHEMA__.').replace('search_path='+app+',','search_path=__APP_SCHEMA__,')
 snapshot=json.loads(raw)
 assert snapshot['runtimeAccess'] and snapshot['aclSafe'] and snapshot['policyRuntimeBinding'] and not snapshot['browserExposure']
 target=ROOT/'src/main/resources/db/zone-source-catalog.json'
 target.write_text(json.dumps(snapshot,ensure_ascii=False,indent=2)+'\n',encoding='utf-8',newline='\n')
 record={'scope':'owned disposable fixture; generated expected catalog, not runtime/production acceptance','containerId':state['Id'],'imageId':state['Image'],'appSchema':app,'privateSchema':private,'retained':True,'catalogSha256':hashlib.sha256(target.read_bytes()).hexdigest()}
 (out/'CAPTURE.json').write_text(json.dumps(record,indent=2)+'\n',encoding='utf-8',newline='\n')
 print(json.dumps(record))
if __name__=='__main__':main()
