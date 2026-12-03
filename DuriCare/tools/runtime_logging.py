"""Prepare bounded logging in existing files. Default is read-only; never restarts services."""
import argparse
import copy
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import uuid

LOGGING = {'driver': 'json-file', 'options': {'max-size': '10m', 'max-file': '3'}}
RUNTIME = Path('/opt/duricare/runtime-config/compose.knowledge.yml')
POSTGRES = Path('/opt/duricare-postgres-rehearsal-001/compose.rehearsal.yml')
BACKUPS = Path('/opt/duricare/runtime-efficiency-001')


class Refused(Exception):
    pass


def sha(data):
    return hashlib.sha256(data).hexdigest()


def with_logging(config, service):
    candidate = copy.deepcopy(config)
    if not isinstance(candidate.get('services', {}).get(service), dict):
        raise Refused('SERVICE_MISSING')
    candidate['services'][service]['logging'] = copy.deepcopy(LOGGING)
    return candidate


def compose(path):
    result = subprocess.run(['docker', 'compose', '--project-directory', str(POSTGRES.parent),
                             '-f', str(path), 'config', '--format', 'json'],
                            capture_output=True, check=True)
    return json.loads(result.stdout)


def write_private(path, data):
    with path.open('xb') as handle:
        handle.write(data)
    os.chmod(path, 0o600)


def run(apply=False, expected_runtime=None, expected_postgres=None):
    for path in (RUNTIME, POSTGRES):
        if not path.is_file() or path.is_symlink():
            raise Refused('SOURCE_FILE')
    original = {RUNTIME: RUNTIME.read_bytes(), POSTGRES: POSTGRES.read_bytes()}
    runtime = with_logging(json.loads(original[RUNTIME]), 'backend')
    pg_before = compose(POSTGRES)
    pg_after = with_logging(pg_before, 'postgres')
    # Compare resolved Compose semantics. YAML input may be emitted as JSON/YAML 1.2.
    with tempfile.TemporaryDirectory(prefix='duricare-logging-preview-') as temporary:
        os.chmod(temporary, 0o700)
        preview = Path(temporary) / 'postgres.json'
        write_private(preview, json.dumps(pg_after).encode())
        if compose(preview) != pg_after:
            raise Refused('POSTGRES_RENDER_CHANGED')
    hashes = {str(path): sha(raw) for path, raw in original.items()}
    if not apply:
        return {'status': 'LOGGING_PREFLIGHT_NO_CONFIGURATION_CHANGE', 'sourceHashes': hashes,
                'logging': LOGGING, 'restarts': 0, 'databaseWrites': 0}
    if not all(re.fullmatch('[a-f0-9]{64}', value or '') for value in (expected_runtime, expected_postgres)):
        raise Refused('EXACT_REVIEWED_HASHES_REQUIRED')
    if sha(original[RUNTIME]) != expected_runtime or sha(original[POSTGRES]) != expected_postgres:
        raise Refused('SOURCE_CHANGED_REVIEW_AGAIN')
    if os.geteuid() != 0:
        raise Refused('ROOT_REQUIRED')
    # Recheck immediately before mutation; never touch a changed file or a source symlink.
    if any(path.is_symlink() or path.read_bytes() != original[path] for path in original):
        raise Refused('SOURCE_CHANGED_REVIEW_AGAIN')
    if BACKUPS.exists() and (BACKUPS.is_symlink() or not BACKUPS.is_dir()):
        raise Refused('BACKUP_ROOT')
    BACKUPS.mkdir(mode=0o700, exist_ok=True)
    os.chmod(BACKUPS, 0o700)
    record = BACKUPS / uuid.uuid4().hex
    record.mkdir(mode=0o700)
    new = {RUNTIME: json.dumps(runtime, indent=2).encode() + b'\n',
           POSTGRES: json.dumps(pg_after, indent=2).encode() + b'\n'}
    receipt = {'status': 'CONFIGURATION_UPDATE_IN_PROGRESS', 'written': [], 'restarts': 0,
               'note': 'Configuration only. Existing containers keep their current log driver until a separately approved recreation.'}
    for index, path in enumerate(original):
        write_private(record / (str(index) + '.original'), original[path])
    try:
        for path, data in new.items():
            if path.is_symlink() or path.read_bytes() != original[path]:
                raise Refused('SOURCE_CHANGED_DURING_UPDATE')
            temporary = path.with_name(path.name + '.logging-' + record.name)
            write_private(temporary, data)
            os.replace(temporary, path)
            receipt['written'].append(str(path))
        receipt['status'] = 'LOGGING_FILES_PREPARED_RECREATION_NOT_RUN'
        receipt['newHashes'] = {str(path): sha(data) for path, data in new.items()}
        return receipt
    finally:
        write_private(record / 'receipt.json', json.dumps(receipt, indent=2).encode() + b'\n')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apply-config-only', action='store_true')
    parser.add_argument('--expected-runtime-sha256')
    parser.add_argument('--expected-postgres-sha256')
    args = parser.parse_args()
    try:
        print(json.dumps(run(args.apply_config_only, args.expected_runtime_sha256, args.expected_postgres_sha256)))
    except (Refused, OSError, ValueError, subprocess.SubprocessError) as error:
        print(json.dumps({'status': 'REFUSED_OR_FAILED', 'code': str(error) if isinstance(error, Refused)
                          else type(error).__name__, 'rawErrorsWithheld': True,
                          'doNotRerunBlindly': True, 'restarts': 0}))
        raise SystemExit(2)


if __name__ == '__main__':
    main()
