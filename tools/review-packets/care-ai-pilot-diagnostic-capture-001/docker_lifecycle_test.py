"""Local only: synthetic stdout, no network/provider/DB and no existing volumes."""
import datetime
import hashlib
import json
from pathlib import Path
import subprocess
import uuid

import diagnostic_capture as d
from test_capture import ACTOR, PROPOSAL, LINE

ROOT = Path(__file__).resolve().parent
NAME = 'duricare-diagnostic-fixture-' + uuid.uuid4().hex[:12]
LABEL = 'care-ai-diagnostic-capture-001'
IMAGE = 'eclipse-temurin:17-jre-jammy'


def run(args):
    result = subprocess.run(args, capture_output=True, timeout=15)
    if result.returncode:
        raise RuntimeError('DOCKER_COMMAND_FAILED_DETAILS_WITHHELD')
    return result.stdout


before = run(['docker','ps','-a','--no-trunc','--format','{{.ID}}']).split()
volumes_before = run(['docker','volume','ls','--format','{{.Name}}']).split()
cid = None
report = {'scope':'LOCAL_SYNTHETIC_DOCKER_LOG_LIFECYCLE', 'providerCalls':0,
          'databaseWrites':0, 'productionChanges':0}
try:
    since = datetime.datetime.now(datetime.timezone.utc).isoformat()
    cid = run(['docker','create','--pull=never','--name',NAME,'--label','duricare.task='+LABEL,
               '--network','none','--read-only','--memory','64m','--pids-limit','32',
               '--log-driver','json-file','--log-opt','max-size=1m','--log-opt','max-file=1',
               '--env','DIAGNOSTIC_TEST_LINE='+LINE,IMAGE,
               '/bin/sh','-c','printf "%s\\n" "$DIAGNOSTIC_TEST_LINE"']).decode().strip()
    info = json.loads(run(['docker','inspect',cid]))[0]
    assert info['Config']['Labels']['duricare.task'] == LABEL
    assert info['HostConfig']['NetworkMode'] == 'none' and info['Mounts'] == []
    run(['docker','start',cid]); run(['docker','wait',cid])
    result = d.capture(cid, ACTOR, PROPOSAL, since)
    assert result['status'] == 'CAPTURED'
    saved = ROOT/'DOCKER-SYNTHETIC-CAPTURE.json'
    d.save_capture(saved,result)
    # Recheck exact ownership immediately before removing this newly-created fixture.
    info = json.loads(run(['docker','inspect',cid]))[0]
    assert info['Id'] == cid and info['Name'] == '/'+NAME
    assert info['Config']['Labels']['duricare.task'] == LABEL and info['Mounts'] == []
    run(['docker','rm',cid])
    after_removal = d.capture(cid, ACTOR, PROPOSAL, since)
    assert after_removal['status'] == 'READ_FAILED'
    digest = hashlib.sha256(saved.read_bytes()).hexdigest()
    d.save_capture(saved,after_removal)
    assert hashlib.sha256(saved.read_bytes()).hexdigest() == digest
    assert before == run(['docker','ps','-a','--no-trunc','--format','{{.ID}}']).split()
    assert volumes_before == run(['docker','volume','ls','--format','{{.Name}}']).split()
    report.update(status='PASS', capturedBeforeRemoval=True, survivesRemoval=True,
                  emptyAfterRemovalDoesNotOverwrite=True, existingContainersPreserved=True,
                  volumesPreserved=True, noMounts=True, network='none', containerRemoved=True,
                  snapshotSha256=digest)
    cid = None
finally:
    if cid:
        info = json.loads(run(['docker','inspect',cid]))[0]
        assert info['Config']['Labels']['duricare.task'] == LABEL and info['Mounts'] == []
        run(['docker','rm','-f',cid])
    (ROOT/'DOCKER-LIFECYCLE.json').write_text(json.dumps(report,indent=2))
print(json.dumps(report))
