"""Offline evaluation on test classpath. Does not start the backend or read .env."""
from pathlib import Path
import argparse,json,subprocess,os,hashlib,datetime,shutil

def digest(path):return hashlib.sha256(path.read_bytes()).hexdigest()
def inputs(project):return {p.relative_to(project).as_posix():digest(p) for d in ('src/main','src/test','tools/rag_eval','docs/rag-eval-001') for p in sorted((project/d).rglob('*')) if p.is_file() and '__pycache__' not in p.parts and p.suffix!='.pyc'}|{'pom.xml':digest(project/'pom.xml')}

def run(packet,output):
 project=Path(__file__).resolve().parents[2];packet=Path(packet).resolve();output=Path(output).resolve()
 assert not (project/'.env').exists(),'Real .env forbidden'
 assert packet.is_dir() and not output.exists() and not output.is_relative_to(packet),'Existing/nested output forbidden'
 assert str(packet).startswith(str(project/'docs/rag-eval-001/fixtures')) or packet.is_relative_to(project.parent.parent.parent/'verification'),'Explicit task-local packet required'
 output.mkdir(parents=True);before=inputs(project)
 # Deliberately minimal child environment: no inherited service credentials.
 env={k:v for k,v in os.environ.items() if k.upper() in {'PATH','SYSTEMROOT','WINDIR','TEMP','TMP','USERPROFILE','JAVA_HOME','MAVEN_HOME','M2_HOME','COMSPEC','PATHEXT','PROGRAMFILES','PROGRAMFILES(X86)','LOCALAPPDATA','APPDATA'}}
 tmp=output/'tmp';tmp.mkdir();env['TEMP']=str(tmp);env['TMP']=str(tmp)
 env['JAVA_TOOL_OPTIONS']='-Dfile.encoding=UTF-8'
 mvn=shutil.which('mvn.cmd') or shutil.which('mvn');assert mvn,'Cached Maven required; no install/download'
 agent=Path.home()/'.m2/repository/net/bytebuddy/byte-buddy-agent/1.18.10/byte-buddy-agent-1.18.10.jar'
 assert agent.is_file(),'Cached startup mock agent required; no dynamic attach/download'
 args=[mvn,'-o',f'-DargLine=-Xmx1536m -javaagent:{agent}','-Dtest=EvaluationExecutionTest',f'-Drageval.packet={packet}',f'-Drageval.output={output}/results','test']
 started=datetime.datetime.now(datetime.timezone.utc).isoformat()
 with (output/'maven.log').open('wb') as log:r=subprocess.run(args,cwd=project,env=env,stdout=log,stderr=subprocess.STDOUT,timeout=900)
 after=inputs(project);receipt=dict(format='DURI-EVAL-RUN-1',startedAtUtc=started,finishedAtUtc=datetime.datetime.now(datetime.timezone.utc).isoformat(),exit=r.returncode,command=args,inputsBefore=before,inputsAfter=after,sourceUnchanged=before==after,scope='OFFLINE_TEST_CLASSPATH_NO_RUNTIME_NO_PROVIDER',realCalls=0)
 (output/'execution.json').write_text(json.dumps(receipt,indent=2)+'\n',encoding='utf8')
 for p in (project/'target/surefire-reports').glob('*EvaluationExecutionTest*'):shutil.copyfile(p,output/p.name)
 assert r.returncode==0 and before==after,'Failed; preserve output/maven.log'
 print('Offline runner PASS; raw JSON/CSV in',output/'results','quality metrics NOT RUN / UNLABELED')

if __name__=='__main__':
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--packet',required=True);p.add_argument('--output',required=True);a=p.parse_args();run(a.packet,a.output)
