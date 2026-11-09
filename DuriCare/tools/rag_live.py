"""Opt-in local controlled-worker operator. No production Compose or real probe.

REAL_TEST authority is an adjacent, expiring HUMAN approval for exact record
bytes. Provisioning is a separate SETUP window; actual application-generated
UUIDs must be collected before requesting the WORKER approval. Never renew a
window or ledger on restart. Credential values are inherited only by reference.
"""
from pathlib import Path
import argparse
import copy
import hashlib
import json
import os
import re
import subprocess
import time
import uuid

COUNTERS = ('providerHttp', 'embeddingRequests', 'embeddingTexts', 'embeddingTokens', 'vectorRpc', 'vectorRest', 'apiHttp', 'documentEmbeddings', 'queryEmbeddings', 'llmHttp', 'fallbackHttp')
PROBE = 'ae0337727754568c4a6ca21b73e795290014737c402eea9cd008b2836a4cdc79'
PROBE_RESULT = '51ed2fa9372d09176e20970453cf178a2707be554440549bf45a884bce9b909a'
SHORT_HASH = 'db4d18f7df93edcc22bbcf46b1e7270ab38c42af584be4c905581e3c2fe97a90'
BASE = 'bacbff3d09136f4a0ee600a8ac23d0989ff9601b'
OLD = '4a5d9bf127175fa33d1f20d149778b01eaf45ac4'


def require(ok, code):
    if not ok:
        raise RuntimeError(code)


def sha(b):
    return hashlib.sha256(b).hexdigest()


def local(path):
    s = str(path)
    require(not s.startswith(('\\\\', '//')) and '://' not in s and not s.lower().startswith('file:'), 'LOCAL_PACKET_REQUIRED')
    return Path(path).resolve()


def load(path):
    def unique(pairs):
        d = {}
        for k, v in pairs:
            require(k not in d, 'DUPLICATE_JSON_KEY')
            d[k] = v
        return d
    data = local(path).read_bytes()
    require(len(data) <= 1048576, 'PACKET_SIZE')
    return json.loads(data.decode('utf8'), object_pairs_hook=unique)


def save(path, value):
    path.write_text(json.dumps(value, indent=2, ensure_ascii=False)+'\n', encoding='utf8')


def authority(path, now=None):
    path = local(path)
    r = load(path)
    digest = sha(path.read_bytes())
    now = time.time() if now is None else now
    require(r['format'] == 'RAG-CONTROL-1' and r['scope'] == 'DISPOSABLE', 'RECORD_FORMAT')
    require(r['stage'] in ('SETUP', 'WORKER', 'CLEANUP', 'ROLLBACK','PREFLIGHT'), 'RECORD_STAGE')
    require(r['source']['commit'] == (OLD if r['stage'] == 'ROLLBACK' else BASE), 'SOURCE_BASE')
    for k in ('imageId',):
        require(re.fullmatch(r'sha256:[a-f0-9]{64}', r['source'][k]), 'IMAGE_ID_REQUIRED')
    for k in ('appJarSha256', 'helperJarSha256'):
        require(re.fullmatch(r'[a-f0-9]{64}', r['source'][k]), 'ARTIFACT_HASH_REQUIRED')
    p = r['policy']
    require(p == dict(ddlAuto='validate', sqlInit='never', qdrantInitializeSchema=False, ingestOnStartup=False), 'UNSAFE_POLICY')
    require(set(r['flags']) == {'api','worker','reader','activation'} and all(type(x) is bool for x in r['flags'].values()), 'FLAGS')
    limits = r['limits']
    require(limits['maxCostUsd'] == '0' and r['billing']['mode'] == 'FREE_TIER_ONLY', 'FREE_ONLY')
    require(all(type(limits[k]) is int and 0 <= limits[k] <= 10000 for k in COUNTERS), 'LIMIT_PROFILE')
    require(type(limits['wallSeconds']) is int and 0 < limits['wallSeconds'] <= 600 and type(limits['maxTokensPerText']) is int and 0 < limits['maxTokensPerText'] <= 128, 'TIME_TOKEN_LIMIT')
    if not r['flags']['worker'] and not r['flags']['reader']:
        require(all(limits[k] == 0 for k in COUNTERS[:4]), 'NON_WORKER_PROVIDER_FORBIDDEN')
    require(r['model'] == dict(id='gemini-embedding-001', revision='001', dimension=3072, distance='COSINE'), 'MODEL_PROFILE')
    t = r['target']
    require(re.fullmatch(r'duricare_rag_control_[a-z0-9_]+_test', t['dbName']), 'LOCAL_DATABASE')
    for k in ('schema', 'role', 'collection', 'legacyCollection'):
        require(re.fullmatch(r'rag_control_[a-z0-9_]{1,45}', t[k]), 'TARGET_IDENTIFIER')
    require(t['collection'] != t['legacyCollection'] and t['vectorHost'] == '127.0.0.1', 'TARGET_SCOPE')
    require(t['jdbcUrl'] == 'jdbc:postgresql://127.0.0.1:5432/'+t['dbName'], 'LOCAL_DATABASE')
    require(t['apiOrigin'] == 'http://127.0.0.1:8080' and t['vectorRestOrigin'] == 'http://127.0.0.1:6333' and t['vectorPort'] == 6334, 'LOCAL_PORT_PROFILE')
    for k in ('pgContainer', 'vectorContainer', 'appContainer', 'budgetVolume', 'dataVolume'):
        require(re.fullmatch(r'duricare-rag-live-[a-z0-9-]{4,55}', t[k]), 'OWNED_DOCKER_NAME')
    require(len({t[k] for k in ('pgContainer', 'vectorContainer', 'appContainer', 'budgetVolume', 'dataVolume')}) == 5, 'DISTINCT_TARGET_NAMES')
    for ref in r['credentials'].values():
        require(re.fullmatch(r'[A-Z][A-Z0-9_]{2,80}', ref), 'CREDENTIAL_REFERENCE_ONLY')
    require(set(r['credentials']) == {'database', 'admin', 'jwt', 'embedding', 'postgres'}, 'CREDENTIAL_REFERENCES')
    if r['scope'] == 'REAL_TEST':
        a = load(path.parent/'APPROVAL.json')
        require(a.get('status') == 'GRANTED' and a.get('approver') == 'HUMAN' and a.get('recordSha256') == digest and a.get('expiresAtEpoch', 0) > now, 'EXECUTION_NOT_AUTHORIZED')
        require(r['provider']['origin'] == 'https://generativelanguage.googleapis.com:443', 'PROVIDER_ORIGIN')
        if r['stage'] == 'WORKER':
            bpath = path.parent/'binding-acceptance.json'
            b = load(bpath)
            require(sha(bpath.read_bytes()) == r['provider']['acceptanceSha256'] and b.get('providerStatus') == 'OPERATOR_ACCEPTED' and b.get('probeRecordSha256') == PROBE and b.get('probeResultSha256') == PROBE_RESULT, 'PROVIDER_ACCEPTANCE_REQUIRED')
            require(b.get('modelId') == 'gemini-embedding-001' and b.get('metadataVersion') == '001' and b.get('dimension') == 3072 and b.get('revisionAssurance') == 'METADATA_ONLY' and b.get('inputCoverage') == 'EXACT_SHORT_FIXTURE_ONLY' and b.get('shortTextSha256') == SHORT_HASH, 'PROVIDER_ACCEPTANCE_COVERAGE')
            proof_path = path.parent/'free-tier-project.json'
            proof = load(proof_path)
            require(sha(proof_path.read_bytes()) == r['billing']['projectProofSha256'] and proof.get('usageTier') == 'FREE' and proof.get('billingEnabled') is False and proof.get('credentialReference') == r['credentials']['embedding'] and proof.get('provider') == 'GOOGLE_GENAI_DEVELOPER_API' and 0 <= now-proof.get('checkedAtEpoch', 0) <= 86400, 'PROJECT_PROOF_STALE_OR_UNKNOWN')
            require(r['fixtures'] and all(c['contentSha256'] == SHORT_HASH for f in r['fixtures'] for c in f['chunks']), 'SHORT_INPUT_ONLY')
    else:
        require(re.fullmatch(r'http://127\.0\.0\.1:[0-9]+', r['provider']['origin']), 'FAKE_LOOPBACK_ONLY')
    for c in r.get('corpus', []):
        require(sha(c['content'].encode('utf8')) == c['contentSha256'] and len(c['content'].encode('utf8')) <= 1024, 'CORPUS_HASH')
    if r['stage'] in ('WORKER', 'CLEANUP'):
        require(0 < len(r['fixtures']) <= 2, 'FIXTURE_SCOPE')
        jobs = set()
        for f in r['fixtures']:
            for k in ('sourceId', 'revisionId', 'publicationId', 'jobId'):
                uuid.UUID(f[k])
            require(f['sourceId'] != '4bac40a8-d176-4d1d-b225-2568cbb83d0e' and f['jobId'] not in jobs and f['kind'] == ('CLEANUP' if r['stage'] == 'CLEANUP' else 'INDEX'), 'FIXTURE_IDENTITY')
            jobs.add(f['jobId'])
            require(0 < len(f['chunks']) <= 4, 'FIXTURE_CHUNKS')
            for c in f['chunks']:
                uuid.UUID(c['chunkId'])
                require(sha(c['content'].encode('utf8')) == c['contentSha256'] and len(c['content'].encode('utf8')) <= 1024, 'FIXTURE_CONTENT_HASH')
    return r, digest


def draft_worker(setup_path, fixture_path, output):
    """Prepare only. Does not grant acceptance/approval, create targets or read env."""
    setup_path, fixture_path, output = local(setup_path), local(fixture_path), local(output)
    r, state = load(setup_path), load(fixture_path)
    require(r['stage'] == 'SETUP' and not output.exists(), 'NEW_WORKER_PROPOSAL_ONLY')
    revision, receipt = state['revision'], state['receipt']
    require(receipt['publication']['sourceId'] == revision['sourceId'] and receipt['publication']['revisionId'] == revision['id'] and receipt['job']['kind'] == 'INDEX', 'FIXTURE_RECEIPT_IDENTITY')
    require(revision['sourceId'] != '4bac40a8-d176-4d1d-b225-2568cbb83d0e', 'ANTIN_EXCLUDED')
    chunks = [dict(chunkId=c['chunkId'], content=c['content'], contentSha256=sha(c['content'].encode('utf8'))) for c in revision['chunks']]
    require(chunks and all(c['contentSha256'] == SHORT_HASH for c in chunks), 'SHORT_INPUT_ONLY')
    r = copy.deepcopy(r)
    r['stage'] = 'WORKER'
    require(r['target']['appContainer'].endswith('-setup') and r['target']['budgetVolume'].endswith('-setup-budget'), 'EXACT_SETUP_NAMING_REQUIRED')
    r['target']['appContainer'] = r['target']['appContainer'][:-6]+'-worker'
    r['target']['budgetVolume'] = r['target']['budgetVolume'][:-13]+'-worker-budget'
    r['limits'].update(providerHttp=4, embeddingRequests=2, embeddingTexts=2, embeddingTokens=256, vectorRpc=40, vectorRest=8, apiHttp=40)
    r['fixtures'] = [dict(sourceId=revision['sourceId'], revisionId=revision['id'], publicationId=receipt['publication']['id'], jobId=receipt['job']['id'], kind='INDEX', chunks=chunks)]
    r['fixtureReceiptSha256'] = sha(fixture_path.read_bytes())
    r['provider']['acceptanceSha256'] = sha((setup_path.parent/'binding-acceptance.json').read_bytes())
    r['billing']['projectProofSha256'] = sha((setup_path.parent/'free-tier-project.json').read_bytes())
    output.mkdir(parents=True)
    save(output/'record.json', r)
    save(output/'APPROVAL.json', dict(status='NOT_GRANTED', approver=None, recordSha256=sha((output/'record.json').read_bytes()), expiresAtEpoch=None))
    for name in ('binding-acceptance.json', 'free-tier-project.json'):
        (output/name).write_bytes((setup_path.parent/name).read_bytes())
    save(output/'READINESS.json', dict(status='PENDING_HUMAN_REVIEW', providerCalls=0, targetProvisioned=False, source='Actual SETUP receipt identities, not invented', recordSha256=sha((output/'record.json').read_bytes())))
    return r


def draft_rollback(worker_path, artifacts_path, output):
    worker_path, output = local(worker_path), local(output)
    r, artifacts = load(worker_path), load(artifacts_path)
    require(r['stage'] == 'WORKER' and not output.exists(), 'NEW_ROLLBACK_PROPOSAL_ONLY')
    old = next(x for x in artifacts['images'] if x['label'] == 'rollback')
    require(old['appJarSha256'] == '0817acbab65dbd2fef039050f75a83a6c9e6c66c3d5cafbaf744d1235ac629ba', 'IMMUTABLE_OLD_JAR')
    r = copy.deepcopy(r)
    r['stage'] = 'ROLLBACK'
    r['source'] = dict(commit=OLD, **{k: old[k] for k in ('imageId', 'appJarSha256', 'helperJarSha256')})
    require(r['target']['appContainer'].endswith('-worker') and r['target']['budgetVolume'].endswith('-worker-budget'), 'EXACT_WORKER_NAMING_REQUIRED')
    r['target']['appContainer'] = r['target']['appContainer'][:-7]+'-rollback'
    r['target']['budgetVolume'] = r['target']['budgetVolume'][:-14]+'-rollback-budget'
    r['limits'].update({k: 0 for k in COUNTERS})
    r['limits']['apiHttp'] = 4
    output.mkdir(parents=True)
    save(output/'record.json', r)
    save(output/'APPROVAL.json', dict(status='NOT_GRANTED', approver=None, recordSha256=sha((output/'record.json').read_bytes()), expiresAtEpoch=None))
    return r


class Operator:
    def __init__(self, record, state):
        self.record_path = local(record)
        self.state_path = local(state)
        self.r, self.hash = authority(self.record_path)
        self.out = self.state_path.parent
        self.out.mkdir(parents=True, exist_ok=True)
        self.state = load(self.state_path) if self.state_path.exists() else {'containers': [], 'volumes': [], 'target': self.r['target'], 'provisionRecordSha256': self.hash}
        require(all(self.state['target'][k] == v for k, v in self.r['target'].items() if k not in ('appContainer', 'budgetVolume')), 'TARGET_DRIFT')
        self.serial = len(list(self.out.glob('operation-*.json')))

    def refresh(self):
        _, h = authority(self.record_path)
        require(h == self.hash, 'RECORD_DRIFT')

    def docker(self, *args, secret_input=None, timeout=120, env=None):
        # No inspect .Config.Env, env-file, host network, published port or pull.
        if not getattr(self, 'engine_verified', False) and args[:2] != ('context', 'inspect'):
            self.local_engine()
        result = subprocess.run(['docker', '--context', 'desktop-linux', *args], input=secret_input, env=env, capture_output=True, timeout=timeout)
        self.serial += 1
        save(self.out/f'operation-{self.serial:04}.json', {'command': list(args), 'exit': result.returncode, 'stdin': 'REDACTED' if secret_input is not None else None})
        require(result.returncode == 0, 'DOCKER_'+str(args[0])+'_FAILED; output withheld to protect operator credentials')
        return result.stdout.decode('utf8', errors='replace')

    def checkpoint(self):
        save(self.state_path, self.state)

    def local_engine(self):
        endpoint = self.docker('context', 'inspect', 'desktop-linux', '--format', '{{.Endpoints.docker.Host}}').strip()
        require(endpoint.startswith('npipe://') and 'dockerDesktopLinuxEngine' in endpoint, 'LOCAL_DOCKER_DESKTOP_ONLY')
        self.engine_verified = True

    def credential_env(self, purposes):
        self.refresh()
        env = os.environ.copy()
        refs = []
        for purpose in purposes:
            ref = self.r['credentials'][purpose]
            require(env.get(ref), 'MISSING_CREDENTIAL_REFERENCE:'+ref)
            refs += ['--env', ref]
        return refs, env

    def identity(self, name):
        require(re.fullmatch(r'duricare-rag-live-[a-z0-9-]{4,70}', name), 'FOREIGN_CONTAINER_NAME')
        data = self.docker('inspect', '--format', '{{.Id}}|{{index .Config.Labels "duricare.control"}}|{{.HostConfig.NetworkMode}}', name).strip().split('|')
        require(len(data) == 3, 'DOCKER_IDENTITY')
        return dict(name=name, id=data[0], recordSha256=data[1], network=data[2])

    def owned(self, name):
        entry = next((x for x in self.state['containers'] if x['name'] == name), None)
        require(entry is not None and self.identity(name) == entry, 'FOREIGN_CONTAINER_OR_ID_DRIFT')
        return entry

    def create(self, name, args):
        self.refresh()
        require(name not in self.docker('ps', '-a', '--format', '{{.Names}}').splitlines(), 'TARGET_ALREADY_EXISTS')
        self.docker('create', '--name', name, '--label', 'duricare.control='+self.hash, *args)
        self.state['containers'].append(self.identity(name))
        self.checkpoint()

    def volume(self, name):
        self.refresh()
        require(name not in self.docker('volume', 'ls', '--format', '{{.Name}}').splitlines(), 'VOLUME_ALREADY_EXISTS')
        self.docker('volume', 'create', '--label', 'duricare.control='+self.hash, name)
        self.state['volumes'].append(dict(name=name, recordSha256=self.hash))
        self.checkpoint()

    def sql(self, statement):
        self.refresh()
        self.namespace()
        return self.docker('exec', '--interactive', self.r['target']['pgContainer'], 'psql', '-X', '-q', '-A', '-t', '-v', 'ON_ERROR_STOP=1', '-U', 'postgres', '-d', self.r['target']['dbName'], secret_input=statement.encode('utf8'))

    def namespace(self):
        pg = self.owned(self.r['target']['pgContainer'])
        require(pg['network'] == ('none' if self.r['scope'] == 'DISPOSABLE' else 'bridge'), 'SCOPE_NETWORK_MISMATCH')
        return pg

    def provision(self):
        self.refresh()
        require(self.r['stage'] == 'SETUP' and not self.state['containers'] and not self.state['volumes'], 'NEW_SETUP_ONLY')
        self.local_engine()
        t = self.r['target']
        # Immutable local images are checked before creating a target.
        for image in (self.r['source']['imageId'], self.r['docker']['postgresImageId'], self.r['docker']['vectorImageId']):
            require(re.fullmatch(r'sha256:[a-f0-9]{64}', image), 'IMMUTABLE_LOCAL_IMAGE')
            require(self.docker('image', 'inspect', '--format', '{{.Id}}', image).strip() == image, 'IMAGE_ID_DRIFT')
        ref = self.r['credentials']['postgres']
        require(os.environ.get(ref), 'POSTGRES_CREDENTIAL_REFERENCE_MISSING')
        env = os.environ.copy()
        env['POSTGRES_PASSWORD'] = os.environ[ref]
        self.volume(t['dataVolume'])
        # fake scope has no external route; REAL_TEST bridge is approved only in
        # its exact SETUP record. No ports are published to the Windows host.
        network = 'none' if self.r['scope'] == 'DISPOSABLE' else 'bridge'
        require(self.r['docker']['networkMode'] == network, 'NETWORK_PROFILE')
        self.refresh()
        require(t['pgContainer'] not in self.docker('ps', '-a', '--format', '{{.Names}}').splitlines(), 'TARGET_ALREADY_EXISTS')
        self.docker('create', '--name', t['pgContainer'], '--label', 'duricare.control='+self.hash, '--network', network, '--env', 'POSTGRES_PASSWORD', '--env', 'POSTGRES_DB='+t['dbName'], '--mount', 'type=volume,src='+t['dataVolume']+',dst=/var/lib/postgresql/data', self.r['docker']['postgresImageId'], env=env)
        self.state['containers'].append(self.identity(t['pgContainer']))
        self.checkpoint()
        self.docker('start', t['pgContainer'])
        deadline = time.monotonic()+30
        while time.monotonic() < deadline:
            try:
                if 'accepting connections' in self.docker('exec', t['pgContainer'], 'pg_isready', '-h', '127.0.0.1', '-U', 'postgres', '-d', t['dbName']) and self.docker('exec', t['pgContainer'], 'cat', '/proc/1/comm').strip() == 'postgres':
                    break
            except RuntimeError:
                pass
            time.sleep(.3)
        else:
            raise RuntimeError('LOCAL_PG_NOT_READY')
        password = os.environ.get(self.r['credentials']['database'])
        require(password and '\n' not in password and '\r' not in password, 'DATABASE_CREDENTIAL_REFERENCE_MISSING')
        self.sql("CREATE ROLE "+t['role']+" LOGIN PASSWORD '"+password.replace("'", "''")+"' NOSUPERUSER NOBYPASSRLS CREATEROLE; CREATE ROLE anon NOLOGIN; CREATE ROLE authenticated NOLOGIN; GRANT anon,authenticated TO "+t['role']+" WITH ADMIN OPTION; ALTER DATABASE "+t['dbName']+" OWNER TO "+t['role']+"; GRANT ALL ON SCHEMA public TO "+t['role']+";")
        self.create(t['vectorContainer'], ['--network', 'container:'+t['pgContainer'], '--env', 'QDRANT__TELEMETRY_DISABLED=true', self.r['docker']['vectorImageId']])
        self.docker('start', t['vectorContainer'])

    def java(self, command, mode=None, body=None, detached=False):
        self.refresh()
        t = self.r['target']
        self.namespace()
        v = next((v for v in self.state['volumes'] if v['name'] == t['budgetVolume']), None)
        require(v is not None and self.docker('volume', 'inspect', '--format', '{{index .Labels "duricare.control"}}', t['budgetVolume']).strip() == v['recordSha256'], 'BUDGET_VOLUME_NOT_OWNED')
        purposes = ['database', 'admin', 'jwt']
        if self.r['scope'] == 'REAL_TEST' and self.r['stage'] == 'WORKER':
            purposes.append('embedding')
        refs, _ = self.credential_env(purposes)
        name = t['appContainer'] if detached else 'duricare-rag-live-helper-'+self.hash[:12]+'-'+str(self.serial+1)
        args = ['--network', 'container:'+t['pgContainer'], *refs, '--mount', 'type=bind,src='+str(self.record_path.parent)+',dst=/packet,readonly', '--mount', 'type=volume,src='+t['budgetVolume']+',dst=/control', '--entrypoint', 'java', self.r['source']['imageId'], '-Xms64m', '-Xmx384m', '-Dloader.path=/app/worker-control.jar', '-Dloader.main=ctu.project.DuriCare.knowledge.governance.'+command, '-cp', '/app/app.jar', 'org.springframework.boot.loader.launch.PropertiesLauncher', '/packet/'+self.record_path.name]
        if mode is not None:
            args.append(mode)
        if body is not None:
            args.insert(0, '--interactive')
        self.create(name, args)
        if detached:
            self.docker('start', name)
            return self.owned(name)
        result = self.docker('start', '--attach', *(('--interactive',) if body is not None else ()), name, secret_input=None if body is None else json.dumps(body, ensure_ascii=False).encode('utf8'))
        marker = 'RAG_LIVE_RESULT '
        line = next((x for x in reversed(result.splitlines()) if x.startswith(marker)), None)
        require(line is not None, 'HELPER_RESULT_MISSING')
        receipt = json.loads(line[len(marker):])
        save(self.out/f'helper-{self.serial:04}-{mode}.json', receipt)
        return receipt['result']

    def init_budget(self):
        self.refresh()
        t = self.r['target']
        if not any(v['name']==t['budgetVolume'] for v in self.state['volumes']):
            self.volume(t['budgetVolume'])
        # This isolated root helper only changes ownership of the newly created
        # task volume, then exits; it cannot open a network or application DB.
        name = 'duricare-rag-live-owner-'+self.hash[:12]
        self.create(name, ['--network', 'none', '--user', '0:0', '--mount', 'type=volume,src='+t['budgetVolume']+',dst=/control', '--entrypoint', 'chown', self.r['source']['imageId'], '10001:10001', '/control'])
        self.docker('start', '--attach', name)
        return self.java('LiveFixture', 'init-ledger')

    def restrict_role(self):
        self.refresh()
        require(self.r['stage'] == 'SETUP', 'SETUP_ROLE_RESTRICTION_ONLY')
        return self.sql('ALTER ROLE '+self.r['target']['role']+' NOCREATEROLE;')

    def preflight(self):
        self.refresh()
        require(self.r['stage'] in ('WORKER', 'CLEANUP', 'ROLLBACK'), 'WORKER_PREFLIGHT_STAGE')
        t = self.r['target']
        for name in (t['pgContainer'], t['vectorContainer']):
            self.owned(name)
        rows = self.sql("BEGIN READ ONLY; SET LOCAL statement_timeout='5s'; SELECT json_build_object('role',rolname,'super',rolsuper,'bypass',rolbypassrls,'createRole',rolcreaterole) FROM pg_roles WHERE rolname='"+t['role']+"'; SELECT json_build_object('id',j.id,'sourceId',p.source_id,'publicationId',p.id,'revisionId',p.revision_id,'kind',j.kind,'status',j.status,'claimCount',j.claim_count) FROM "+t['schema']+".knowledge_publication_job j JOIN "+t['schema']+".knowledge_publication p ON p.id=j.publication_id ORDER BY j.created_at; SELECT json_build_object('pid',pid,'user',usename,'applicationName',application_name,'state',state) FROM pg_stat_activity WHERE datname=current_database() AND pid<>pg_backend_pid(); COMMIT;")
        parsed = [json.loads(x) for x in rows.splitlines() if x.startswith('{')]
        role = next(x for x in parsed if 'role' in x)
        require(role['role'] == t['role'] and not role['super'] and not role['bypass'] and not role['createRole'], 'RUNTIME_ROLE_NOT_RESTRICTED')
        jobs = [x for x in parsed if 'claimCount' in x]
        expected = {f['jobId']: f for f in self.r['fixtures']}
        publications = {f['publicationId'] for f in self.r['fixtures']}
        for j in jobs:
            require(j['sourceId'] != '4bac40a8-d176-4d1d-b225-2568cbb83d0e', 'ANTIN_EXCLUDED')
            require(j['publicationId'] in publications, 'FOREIGN_PUBLICATION')
            if j['status'] in ('QUEUED', 'RETRY_WAIT', 'RUNNING', 'WAITING_GATE'):
                require(j['id'] in expected, 'FOREIGN_ELIGIBLE_JOB')
                require(all(j[k] == expected[j['id']][k] for k in ('sourceId', 'publicationId', 'revisionId', 'kind')), 'QUEUE_IDENTITY_DRIFT')
        require(set(expected).issubset({j['id'] for j in jobs}), 'APPROVED_JOB_MISSING')
        require(not any('pid' in x for x in parsed), 'OTHER_DATABASE_WRITER_OR_READER_PRESENT')
        self.admission_snapshot()
        result = {'recordSha256': self.hash, 'observedTarget': t, 'dockerIdentities': self.state['containers'], 'roleAndQueue': parsed, 'providerCalls': 0}
        save(self.out/f'preflight-{self.hash[:12]}.json', result)
        return result

    def admission_snapshot(self):
        t = self.r['target']
        schema = t['schema']
        value = json.loads(self.sql("BEGIN READ ONLY; SET LOCAL statement_timeout='5s'; SELECT json_build_object('active',(SELECT count(*) FROM "+schema+".knowledge_publication WHERE status='ACTIVE'),'admittedMessages',(SELECT count(*) FROM "+schema+".agent_message WHERE knowledge_evidence IS NOT NULL),'admittedAlerts',(SELECT count(*) FROM "+schema+".alert WHERE knowledge_evidence IS NOT NULL)); COMMIT;").strip())
        require(all(n == 0 for n in value.values()), 'ACTIVE_OR_ADMITTED_EVIDENCE')
        save(self.out/f'admission-{self.serial:04}.json', value)
        return value

    def stop(self):
        # Stop is deliberately available after expiry, using the saved exact
        # IDs/labels. It reads no credentials and does not touch retained data.
        t = self.r['target']
        self.owned(t['appContainer'])
        return self.docker('stop', '--time', '15', t['appContainer'], timeout=30)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('command', choices=['check', 'provision', 'init-budget', 'bootstrap', 'start', 'restrict-role', 'preflight', 'prepare', 'publish', 'draft-worker', 'draft-rollback', 'verify', 'cleanup-verify', 'canaries', 'revoke', 'stop'])
    parser.add_argument('--record', required=True)
    parser.add_argument('--state', required=True)
    parser.add_argument('--input', help='Synthetic prior helper receipt only; never a credential file')
    parser.add_argument('--output', help='New worker proposal directory for draft-worker only')
    args = parser.parse_args()
    if args.command == 'draft-worker':
        require(args.input and args.output, 'FIXTURE_INPUT_AND_NEW_OUTPUT_REQUIRED')
        draft_worker(args.record, args.input, args.output)
        print(json.dumps({'status':'PENDING_HUMAN_REVIEW','providerCalls':0}))
        return
    if args.command == 'draft-rollback':
        require(args.input and args.output, 'ARTIFACT_MANIFEST_AND_NEW_OUTPUT_REQUIRED')
        draft_rollback(args.record, args.input, args.output)
        print(json.dumps({'status':'NOT_GRANTED','providerCalls':0}))
        return
    # A stop after expiry must not invoke authority() or load credentials.
    if args.command == 'stop':
        op = object.__new__(Operator)
        op.record_path = local(args.record)
        op.r = load(op.record_path)
        op.state_path = local(args.state)
        op.state = load(op.state_path)
        require(all(op.state['target'][k] == v for k, v in op.r['target'].items() if k not in ('appContainer', 'budgetVolume')), 'TARGET_DRIFT')
        op.hash = sha(op.record_path.read_bytes())
        op.out = op.state_path.parent
        op.serial = len(list(op.out.glob('operation-*.json')))
        op.stop()
        return
    op = Operator(args.record, args.state)
    if args.command == 'check':
        print(json.dumps({'recordSha256': op.hash, 'stage': op.r['stage'], 'authority': 'GRANTED' if op.r['scope'] == 'REAL_TEST' else 'DISPOSABLE_ONLY', 'providerCalls': 0}))
        return
    if args.command == 'provision':
        op.provision()
    elif args.command == 'init-budget':
        op.init_budget()
    elif args.command == 'restrict-role':
        op.restrict_role()
    elif args.command == 'preflight':
        op.preflight()
    elif args.command == 'start':
        require(op.r['stage'] != 'SETUP' or not any(op.r['limits'][k] for k in COUNTERS[:4]), 'SETUP_NO_PROVIDER')
        if op.r['stage'] != 'SETUP':
            op.preflight()
        op.java('LiveRuntime', detached=True)
    else:
        body = load(local(args.input)) if args.input else None
        result = op.java('LiveFixture', args.command, body)
        if args.command in ('verify', 'cleanup-verify'):
            op.admission_snapshot()
        save(op.out/('last-'+args.command+'.json'), result)


if __name__ == '__main__':
    try:
        main()
    except Exception as failure:
        # RuntimeError messages are controlled codes; subprocess/JSON/IO
        # messages can contain sensitive operator input and are not displayed.
        print(json.dumps({'status': 'REFUSED', 'code': str(failure) if isinstance(failure, RuntimeError) else type(failure).__name__}))
        raise SystemExit(2)
