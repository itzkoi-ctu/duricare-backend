"""Offline Maven against the exact owned loopback disposable PG; no real-target option."""
import os,subprocess,json,sys,uuid,hashlib,time,xml.etree.ElementTree as ET
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
NAME='duricare-zone-source-002-pg'
def main():
    state=json.loads(subprocess.check_output(['docker','inspect','--format','{{json .}}',NAME]))
    assert state['Id']=='c5eb6e8e3d8f45d51a31b7ce95b05abea0f4d97cc3f2b38f5884c409fbaf6b92'
    assert state['Image']=='sha256:327daa8fae7178d61f93142f146b098467b345e10997b9eb79f63bd58e5c8f3c'
    assert state['Config']['Labels'].get('duricare.task')=='ZONE-SOURCE-002' and state['Config']['Labels'].get('duricare.fixture')=='disposable'
    assert state['State']['Running'] and state['NetworkSettings']['Ports']['5432/tcp']==[{'HostIp':'127.0.0.1','HostPort':'55482'}]
    out=ROOT/'target/zone-source-runs'/uuid.uuid4().hex;out.mkdir(parents=True)
    def binding():
        paths=[ROOT/'pom.xml',ROOT/'AGENTS.md',ROOT/'SKILL.md',ROOT.parent/'AGENTS.md']
        paths += [p for area in ('src/main','src/test','tools') for p in (ROOT/area).rglob('*') if p.is_file() and '__pycache__' not in p.parts]
        return {str(p.relative_to(ROOT)) if p.is_relative_to(ROOT) else '../AGENTS.md':hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(paths)}
    before=binding();(out/'input-before.json').write_text(json.dumps(before,indent=2)+'\n',encoding='utf-8')
    env=os.environ.copy()
    # Clear inherited real credential references; only synthetic test values below.
    for key in list(env):
        if any(x in key.upper() for x in ('PASSWORD','SECRET','TOKEN','API_KEY','DB_URL','DATABASE_URL')):env.pop(key)
    env.update(IOTLAB_TEST_DB_URL='jdbc:postgresql://127.0.0.1:55482/duricare_zone_source_test',IOTLAB_TEST_DB_USERNAME='test_zs_admin',IOTLAB_TEST_DB_PASSWORD='TEST-local-zs-fixture-only',
        DB_URL='jdbc:postgresql://127.0.0.1:1/blocked',DB_USERNAME='TEST-blocked',DB_PASSWORD='TEST-blocked',JWT_SECRET='A'*43+'=',JAVA_TOOL_OPTIONS='-Dfile.encoding=UTF-8',
        IOTLAB_ENABLED='false',MQTT_ENABLED='false',ADMIN_SEED_ENABLED='false',KNOWLEDGE_INGEST_ENABLED='false',KNOWLEDGE_IMPORT_ENABLED='false',KNOWLEDGE_PUBLICATION_WORKER_ENABLED='false',KNOWLEDGE_PUBLICATION_ACTIVATION_ENABLED='false',KNOWLEDGE_GOVERNED_RETRIEVAL_ENABLED='false',
        SPRING_AI_OPENAI_API_KEY='TEST-not-a-provider-key',SPRING_AI_OPENAI_BASE_URL='http://127.0.0.1:1',TELEGRAM_ENABLED='false',
        GEMINI_API_KEY='TEST-offline-no-provider',DEEPSEEK_API_KEY='TEST-offline-no-provider',QDRANT_API_KEY='TEST-unused',QDRANT_HOST='127.0.0.1',QDRANT_PORT='1',
        MQTT_BROKER_URL='tcp://127.0.0.1:1',MQTT_USERNAME='TEST-unused',MQTT_PASSWORD='TEST-unused',MQTT_TOPIC_FILTER='durian/+/sensors',TELEGRAM_BOT_TOKEN='TEST-unused',TELEGRAM_CHAT_ID='TEST-unused',
        KNOWLEDGE_PUBLICATION_BINDINGS_ENABLED='false',AGENTIC_ALERT_ENABLED='false',WEATHER_HISTORY_ENABLED='false',WEATHER_COLLECTOR_ENABLED='false',WEATHER_BACKFILL_ENABLED='false',WEATHER_AI_EVIDENCE_ENABLED='false',
        DURICARE_LIVE_DB_TEST='false',DURICARE_LIVE_DIAGNOSTIC='false',IOTLAB_LIVE_TEST='false',IOTLAB_RECOVERY_LIVE_TEST='false',RAG_BIND_DISPOSABLE_QDRANT='false',SERVER_PORT='0')
    tests=sys.argv[1] if len(sys.argv)>1 else 'ZoneSource*Test'
    mode=sys.argv[2] if len(sys.argv)>2 else 'focused'
    if mode=='regression':env.update(IOTLAB_TEST_DB_URL='jdbc:postgresql://127.0.0.1:55482/knowledge_import_test',IOTLAB_TEST_DB_USERNAME='test_import_regression',IOTLAB_TEST_DB_PASSWORD='TEST_ONLY_IMPORT_REGRESSION')
    if mode=='weather':env.update(IOTLAB_TEST_DB_URL='jdbc:postgresql://127.0.0.1:55482/weather_history_test',WEATHER_DISPOSABLE_PG='true')
    if mode=='import-migration':env.update(IOTLAB_TEST_DB_URL='jdbc:postgresql://127.0.0.1:55482/knowledge_import_test',IOTLAB_TEST_DB_USERNAME='test_import_runtime',IOTLAB_TEST_DB_PASSWORD='TEST_ONLY_IMPORT_RUNTIME')
    cmd=['mvn.cmd' if os.name=='nt' else 'mvn','-o','-q',f'-Dtest={tests}','test']
    started=time.time()
    with (out/'maven.log').open('wb') as f:result=subprocess.run(cmd,cwd=ROOT,env=env,stdout=f,stderr=subprocess.STDOUT)
    reports=out/'surefire';reports.mkdir()
    cases=[]
    for p in (ROOT/'target/surefire-reports').glob('TEST-*.xml'):
        if p.stat().st_mtime<started-1:continue
        (reports/p.name).write_bytes(p.read_bytes())
        for c in ET.parse(p).getroot().findall('testcase'):
            status='FAIL' if c.find('failure') is not None else 'ERROR' if c.find('error') is not None else 'SKIP' if c.find('skipped') is not None else 'PASS'
            cases.append({'class':c.get('classname'),'name':c.get('name'),'status':status})
    after=binding();(out/'input-after.json').write_text(json.dumps(after,indent=2)+'\n',encoding='utf-8')
    record={'command':cmd,'mode':mode,'exitCode':result.returncode,'containerId':state['Id'],'imageId':state['Image'],'seconds':round(time.time()-started,2),'scope':'offline/owned disposable; no real providers','reports':len(list(reports.glob('*.xml'))),'sourceInputsStable':before==after,'inputCount':len(before),'summary':{k:sum(c['status']==k for c in cases) for k in ('PASS','FAIL','ERROR','SKIP')},'cases':cases}
    (out/'RESULT.json').write_text(json.dumps(record,indent=2)+'\n',encoding='utf-8')
    print(json.dumps({'out':str(out),**{k:v for k,v in record.items() if k!='cases'}}));return result.returncode or (0 if before==after and cases and not record['summary']['FAIL'] and not record['summary']['ERROR'] else 1)
if __name__=='__main__':sys.exit(main())
