"""Offline Maven + owned loopback PostgreSQL only; no real credentials/providers.

Records raw compiled-input hashes before/after and fresh named JUnit XML results.
Does not provision/start/stop containers, install dependencies, stage or publish.
"""
from pathlib import Path
from datetime import datetime,timezone
import argparse,hashlib,json,os,shutil,subprocess,time,xml.etree.ElementTree as ET

def main():
    p=argparse.ArgumentParser();p.add_argument('--suite',choices=['focused','regression','weather','import-migration','owner-migration','http'],required=True);p.add_argument('--evidence',type=Path,required=True)
    a=p.parse_args();root=Path(__file__).resolve().parents[1];out=a.evidence.resolve()
    if out.exists():raise SystemExit('Preserve prior evidence: choose a new evidence directory')
    state=json.loads(subprocess.check_output(['docker','inspect','--format','{{json .}}','duricare-farm-setup-001-pg']))
    labels=state['Config'].get('Labels',{})
    if labels.get('duricare.task')!='FARM-SETUP-001' or labels.get('duricare.fixture')!='disposable' or not state['State']['Running']:raise SystemExit('Owned fixture not ready')
    bindings=state['NetworkSettings']['Ports'].get('5432/tcp') or []
    if len(bindings)!=1 or bindings[0]['HostIp']!='127.0.0.1':raise SystemExit('Refuse non-loopback or ambiguous fixture binding')
    subprocess.run(['docker','exec','duricare-farm-setup-001-pg','pg_isready','-U','test_admin','-d','duricare_farm_setup_test'],check=True,stdout=subprocess.DEVNULL)
    port=int(bindings[0]['HostPort']);out.mkdir(parents=True)
    def binding():
        inputs=[root/'pom.xml',root/'AGENTS.md',root/'SKILL.md',root.parent/'AGENTS.md']
        inputs.extend(f for area in ['src/main','src/test'] for f in (root/area).rglob('*') if f.is_file())
        return {str(f.relative_to(root)) if f.is_relative_to(root) else '../AGENTS.md':hashlib.sha256(f.read_bytes()).hexdigest() for f in sorted(inputs)}
    before=binding();(out/'input-before.json').write_text(json.dumps(before,indent=2)+'\n',encoding='utf-8')
    env=os.environ.copy();env.update({
      'IOTLAB_TEST_DB_URL':f'jdbc:postgresql://127.0.0.1:{port}/duricare_farm_setup_test','IOTLAB_TEST_DB_USERNAME':'test_admin','IOTLAB_TEST_DB_PASSWORD':'TEST-local-fixture-only',
      'DB_URL':'jdbc:postgresql://127.0.0.1:1/forbidden_real_database','DB_USERNAME':'TEST-unused','DB_PASSWORD':'TEST-unused','SERVER_PORT':'0',
      'GEMINI_API_KEY':'TEST-offline-no-provider','DEEPSEEK_API_KEY':'TEST-offline-no-provider','QDRANT_API_KEY':'TEST-unused','QDRANT_HOST':'127.0.0.1','QDRANT_PORT':'1',
      'MQTT_BROKER_URL':'tcp://127.0.0.1:1','MQTT_USERNAME':'TEST-unused','MQTT_PASSWORD':'TEST-unused','MQTT_TOPIC_FILTER':'durian/+/sensors',
      'TELEGRAM_BOT_TOKEN':'TEST-unused','TELEGRAM_CHAT_ID':'TEST-unused',
      'KNOWLEDGE_PUBLICATION_WORKER_ENABLED':'false','KNOWLEDGE_PUBLICATION_ACTIVATION_ENABLED':'false','KNOWLEDGE_GOVERNED_RETRIEVAL_ENABLED':'false',
      'KNOWLEDGE_PUBLICATION_BINDINGS_ENABLED':'false','KNOWLEDGE_IMPORT_ENABLED':'false','IOTLAB_ENABLED':'false','AGENTIC_ALERT_ENABLED':'false',
      'WEATHER_HISTORY_ENABLED':'false','WEATHER_COLLECTOR_ENABLED':'false','WEATHER_BACKFILL_ENABLED':'false','WEATHER_AI_EVIDENCE_ENABLED':'false'})
    # Never inherit a live-test opt-in. Weather opts into its owned disposable DB only.
    for key in ['DURICARE_LIVE_DB_TEST','DURICARE_LIVE_DIAGNOSTIC','IOTLAB_LIVE_TEST','IOTLAB_RECOVERY_LIVE_TEST','RAG_BIND_DISPOSABLE_QDRANT']:
        env[key]='false'
    database='duricare_farm_setup_test'
    if a.suite in ['regression','owner-migration']:
        database='knowledge_import_test';env.update({'IOTLAB_TEST_DB_USERNAME':'test_import_regression','IOTLAB_TEST_DB_PASSWORD':'TEST_ONLY_IMPORT_REGRESSION'})
    elif a.suite=='import-migration':
        database='knowledge_import_test';env.update({'IOTLAB_TEST_DB_USERNAME':'test_import_runtime','IOTLAB_TEST_DB_PASSWORD':'TEST_ONLY_IMPORT_RUNTIME'})
    elif a.suite=='weather':
        database='weather_history_test';env['WEATHER_DISPOSABLE_PG']='true'
    env['IOTLAB_TEST_DB_URL']=f'jdbc:postgresql://127.0.0.1:{port}/{database}'
    tests={'focused':'FarmSetupRulesTest,FarmSetupStartupTest,FarmSetupIntegrationTest,FarmSetupHttpSmokeTest','http':'FarmSetupHttpSmokeTest',
      'regression':'!DuriCareApplicationTests,!FarmSetup*,!*Capture,!Weather*IntegrationTest',
      'weather':'Weather*IntegrationTest','import-migration':'ImportMigrationIntegrationTest','owner-migration':'OwnerMigrationTest'}[a.suite]
    command=['mvn.cmd' if os.name=='nt' else 'mvn','-o','-q','-Dtest='+tests,'test']
    started=time.time()
    with (out/'maven.log').open('wb') as log:result=subprocess.run(command,cwd=root,env=env,stdout=log,stderr=subprocess.STDOUT)
    after=binding();(out/'input-after.json').write_text(json.dumps(after,indent=2)+'\n',encoding='utf-8')
    rows=[];xmlDir=out/'junit';xmlDir.mkdir()
    for f in (root/'target/surefire-reports').glob('TEST-*.xml'):
        if f.stat().st_mtime<started-1:continue
        shutil.copyfile(f,xmlDir/f.name)
        doc=ET.parse(f).getroot()
        simple=(doc.get('name') or '').split('.')[-1]
        # A prior interrupted JVM may have flushed XML after this run started.
        # Count only classes selected by this invocation, never a stale excluded suite.
        if a.suite=='regression' and (simple=='DuriCareApplicationTests' or simple.startswith('FarmSetup') or simple.endswith('Capture') or (simple.startswith('Weather') and simple.endswith('IntegrationTest'))):continue
        if a.suite=='weather' and not (simple.startswith('Weather') and simple.endswith('IntegrationTest')):continue
        if a.suite=='focused' and simple not in {'FarmSetupRulesTest','FarmSetupStartupTest','FarmSetupIntegrationTest','FarmSetupHttpSmokeTest'}:continue
        if a.suite=='http' and simple!='FarmSetupHttpSmokeTest':continue
        if a.suite=='import-migration' and simple!='ImportMigrationIntegrationTest':continue
        if a.suite=='owner-migration' and simple!='OwnerMigrationTest':continue
        for case in doc.findall('testcase'):
            status='FAIL' if case.find('failure') is not None else 'ERROR' if case.find('error') is not None else 'SKIP' if case.find('skipped') is not None else 'PASS'
            rows.append({'class':case.get('classname'),'name':case.get('name'),'status':status,'seconds':case.get('time')})
    summary={k:sum(x['status']==k for x in rows) for k in ['PASS','FAIL','ERROR','SKIP']}
    for name in ['farm-setup-http-smoke.json','farm-setup-fixture-inventory.json']:
        f=root/'target'/name
        if f.exists() and f.stat().st_mtime>=started-1:shutil.copyfile(f,out/name)
    record={'suite':a.suite,'database':database,'atUtc':datetime.now(timezone.utc).isoformat(),'command':command,'exitCode':result.returncode,'containerId':state['Id'],'imageId':state['Image'],
      'sourceInputsStable':before==after,'sourceInputCount':len(before),'summary':summary,'cases':rows,'externalServices':'mocked/disabled; no real credentials used','fixtureScope':'owned disposable loopback PostgreSQL only'}
    (out/'RESULT.json').write_text(json.dumps(record,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({k:record[k] for k in ['suite','exitCode','sourceInputsStable','sourceInputCount','summary']}))
    raise SystemExit(result.returncode or (0 if rows and before==after and summary['FAIL']==0 and summary['ERROR']==0 else 1))
if __name__=='__main__':main()
