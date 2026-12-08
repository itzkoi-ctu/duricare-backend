"""Bounded, metadata-only capture; no network, application requests or model calls."""
import datetime
import json
import os
from pathlib import Path
import queue
import re
import subprocess
import threading

MAX_BYTES = 2 * 1024 * 1024
MAX_SECONDS = 3
MAX_LONG = 9223372036854775807
REASONS = frozenset('''EMPTY_BODY BODY_SIZE INVALID_UTF8 JSON_SYNTAX DEPTH_LIMIT ARRAY_LIMIT
TEXT_LIMIT TEXT_CHARACTERS SCALAR_TYPE OBJECT_FIELDS FIELD_VALUE ARRAY_SHAPE SCHEMA_VERSION
DISPOSITION TASK_ID REQUESTED_KIND EVIDENCE_EMPTY EVIDENCE_UNKNOWN NONNUMERIC_FIELDS DATE_WINDOW
DOMAIN_VALIDATION PROVIDER_CHOICES PROVIDER_FINISH PROVIDER_MODEL PROVIDER_MESSAGE
PROVIDER_CONTENT_SIZE PROVIDER_RESPONSE_UNREADABLE'''.split())
FIELDS = frozenset('''DOCUMENT UNKNOWN_FIELD SCHEMA_VERSION DISPOSITION SUMMARY LIMITATIONS
MISSING_INPUTS TASKS TASK LOCAL_ID KIND TITLE SCHEDULED_DATE ENVELOPE_ID EVENT_CONSTRAINT_ID
PRODUCTS PRODUCT_ID GRAMS_PER_TREE REASON EVIDENCE_HANDLES PRECONDITIONS PROVIDER_ENVELOPE'''.split())
UUID = r'[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}'
LINE = re.compile(
    r'[^\r\n]{0,512}\bCareAiOutputDiagnostic\s+:\s+Care AI output rejected: '
    r'actorId=([1-9][0-9]{0,18}) proposalId=(' + UUID + r') '
    r'version=(0|[1-9][0-9]{0,18}) epoch=(0|[1-9][0-9]{0,18}) '
    r'attemptKind=COMPLETION reason=([A-Z_]{1,40}) field=([A-Z_]{1,40}) '
    r'taskIndex=(-1|[0-9]|1[0-9]) contentBytes=(-1|0|[1-9][0-9]{0,4}) '
    r'contentSha256=([0-9a-f]{64}|UNAVAILABLE)'
)


def identity(actor, proposal):
    if not isinstance(actor, str) or not re.fullmatch(r'[1-9][0-9]{0,18}', actor):
        raise ValueError('IDENTITY_INVALID')
    if int(actor) > MAX_LONG or not isinstance(proposal, str) or not re.fullmatch(UUID, proposal):
        raise ValueError('IDENTITY_INVALID')


def parse(raw, actor, proposal):
    identity(actor, proposal)
    if len(raw) > MAX_BYTES:
        return {'status': 'SIZE_LIMIT', 'records': []}
    records = []
    for line in raw.decode('utf-8', errors='replace').splitlines():
        match = LINE.fullmatch(line)
        if not match:
            continue
        a, p, version, epoch, reason, field, index, length, digest = match.groups()
        if (a, p) != (actor, proposal) or reason not in REASONS or field not in FIELDS:
            continue
        if max(int(a), int(version), int(epoch)) > MAX_LONG or int(length) > 65536:
            continue
        if (length == '-1') != (digest == 'UNAVAILABLE'):
            continue
        record = dict(actorId=a, proposalId=p, version=version, epoch=epoch,
                      attemptKind='COMPLETION', reason=reason, field=field,
                      taskIndex=int(index), contentBytes=int(length), contentSha256=digest)
        if record not in records:
            records.append(record)
        # A bounded pilot has one completion; ambiguous metadata is retained up to this cap.
        if len(records) == 8:
            break
    return {'status': 'CAPTURED' if records else 'NOT_FOUND', 'records': records}


def bounded_process(args, seconds=MAX_SECONDS, limit=MAX_BYTES):
    """Keep at most limit+1 bytes, kill/reap child on deadline or overflow."""
    try:
        process = subprocess.Popen(args, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                   stdin=subprocess.DEVNULL)
    except Exception:
        return 'READ_FAILED', b''
    completed = queue.Queue(maxsize=1)

    def read():
        chunks, total = [], 0
        try:
            while total <= limit:
                chunk = process.stdout.read(min(4096, limit + 1 - total))
                if not chunk:
                    break
                chunks.append(chunk)
                total += len(chunk)
            completed.put(('SIZE_LIMIT' if total > limit else 'READ', b''.join(chunks)))
        except Exception:
            completed.put(('READ_FAILED', b''))

    reader = threading.Thread(target=read, daemon=True)
    reader.start()
    try:
        status, raw = completed.get(timeout=seconds)
        if status != 'READ':
            return status, b''
        try:
            code = process.wait(timeout=0.2)
        except subprocess.TimeoutExpired:
            return 'TIMEOUT', b''
        return ('READ', raw) if code == 0 else ('READ_FAILED', b'')
    except queue.Empty:
        return 'TIMEOUT', b''
    finally:
        if process.poll() is None:
            process.kill()
        try:
            process.wait(timeout=0.5)
        except subprocess.TimeoutExpired:
            pass
        reader.join(timeout=0.5)
        if not reader.is_alive():
            process.stdout.close()


def capture(container, actor, proposal, since, reader=bounded_process):
    identity(actor, proposal)
    if not re.fullmatch(r'[0-9a-f]{64}', container):
        raise ValueError('CONTAINER_INVALID')
    if not re.fullmatch(r'\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(?:\.\d{1,9})?(?:Z|\+00:00)', since):
        raise ValueError('WINDOW_INVALID')
    status, raw = reader(['docker', 'logs', '--since', since, '--tail', '2000', container])
    result = parse(raw, actor, proposal) if status == 'READ' else {'status': status, 'records': []}
    return {**result, 'actorId': actor, 'proposalId': proposal, 'containerId': container,
            'observedUtc': datetime.datetime.now(datetime.timezone.utc).isoformat(),
            'rawLogsSaved': False}


def save_capture(path, result):
    """Canonicalize through the same parser; never serialize caller-supplied extras."""
    path = Path(path)
    safe = {'status': result['status'], 'records': [], 'rawLogsSaved': False}
    if safe['status'] not in {'CAPTURED', 'NOT_FOUND', 'TIMEOUT', 'SIZE_LIMIT', 'READ_FAILED'}:
        raise ValueError('STATUS_INVALID')
    identity(result['actorId'], result['proposalId'])
    safe.update(actorId=result['actorId'], proposalId=result['proposalId'])
    if not re.fullmatch(r'[0-9a-f]{64}', result['containerId']):
        raise ValueError('CONTAINER_INVALID')
    safe['containerId'] = result['containerId']
    # Reconstruct fixed log grammar to validate even synthetic/injected capture records.
    for record in result.get('records', [])[:8]:
        keys = ('actorId', 'proposalId', 'version', 'epoch', 'attemptKind', 'reason',
                'field', 'taskIndex', 'contentBytes', 'contentSha256')
        line = 'CareAiOutputDiagnostic : Care AI output rejected: ' + ' '.join(
            k + '=' + str(record.get(k, '')) for k in keys)
        validated = parse(line.encode(), safe['actorId'], safe['proposalId'])
        safe['records'].extend(validated['records'])
    if (safe['status'] == 'CAPTURED') != bool(safe['records']):
        raise ValueError('RECORD_STATUS_MISMATCH')
    safe['observedUtc'] = datetime.datetime.now(datetime.timezone.utc).isoformat()
    if path.exists():
        prior = json.loads(path.read_text())
        if (prior.get('actorId'), prior.get('proposalId')) != (safe['actorId'], safe['proposalId']):
            raise ValueError('EXISTING_IDENTITY_MISMATCH')
        if prior.get('status') == 'CAPTURED':
            return  # Watchdog/already-OFF must not erase a successful pre-removal capture.
    temp = path.with_suffix('.tmp')
    fd = os.open(temp, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
    with os.fdopen(fd, 'w', encoding='utf-8') as output:
        json.dump(safe, output, indent=2)
        output.flush()
        os.fsync(output.fileno())
    os.replace(temp, path)


def before_restore(root, container):
    """Best effort only: a capture failure never prevents original OFF recovery."""
    try:
        root = Path(root)
        contract = json.loads((root / 'contract.json').read_text())
        window = json.loads((root / 'window-attempt.json').read_text())
        result = capture(container['Id'], contract['expectedActorId'],
                         contract['request']['operationId'], window['startedUtc'])
        save_capture(root / 'diagnostic-capture.json', result)
        return result['status']
    except Exception:
        return 'CAPTURE_FAILED_RECOVERY_CONTINUES'
