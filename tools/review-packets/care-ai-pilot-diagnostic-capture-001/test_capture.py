import contextlib
import io
import json
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import time
import unittest
from unittest.mock import patch

import diagnostic_capture as d
import pilot_runtime_candidate as runtime

ACTOR = '3'
PROPOSAL = '00000000-0000-4000-8000-000000000001'
CONTAINER = 'a' * 64
SINCE = '2026-12-08T09:36:00+00:00'
LINE = ('2026-12-08T09:36:59Z WARN 1 --- [worker] c.p.d.CareAiOutputDiagnostic : '
        'Care AI output rejected: actorId=3 proposalId=' + PROPOSAL + ' version=4 epoch=1 '
        'attemptKind=COMPLETION reason=TASK_ID field=LOCAL_ID taskIndex=0 contentBytes=20 '
        'contentSha256=' + 'b' * 64)


class ParseTests(unittest.TestCase):
    def parsed(self, line=LINE):
        return d.parse(line.encode(), ACTOR, PROPOSAL)

    def test_exact_metadata(self):
        value = self.parsed()
        self.assertEqual('CAPTURED', value['status'])
        self.assertEqual('TASK_ID', value['records'][0]['reason'])
        self.assertEqual(10, len(value['records'][0]))

    def test_wrong_actor(self):
        self.assertEqual([], self.parsed(LINE.replace('actorId=3', 'actorId=4'))['records'])

    def test_wrong_proposal(self):
        self.assertEqual([], self.parsed(LINE.replace(PROPOSAL, PROPOSAL[:-1]+'2'))['records'])

    def test_wrong_logger(self):
        self.assertEqual([], self.parsed(LINE.replace('CareAiOutputDiagnostic', 'OtherLogger'))['records'])

    def test_unknown_reason(self):
        self.assertEqual([], self.parsed(LINE.replace('TASK_ID', 'NEW_REASON'))['records'])

    def test_unknown_field(self):
        self.assertEqual([], self.parsed(LINE.replace('LOCAL_ID', 'SECRET_KEY'))['records'])

    def test_index_boundaries(self):
        for i in (-1, 0, 19):
            self.assertEqual('CAPTURED', self.parsed(LINE.replace('taskIndex=0', f'taskIndex={i}'))['status'])
        for i in (-2, 20, 999):
            self.assertEqual('NOT_FOUND', self.parsed(LINE.replace('taskIndex=0', f'taskIndex={i}'))['status'])

    def test_length_digest_pair(self):
        null = LINE.replace('contentBytes=20', 'contentBytes=-1').replace('b'*64, 'UNAVAILABLE')
        self.assertEqual('CAPTURED', self.parsed(null)['status'])
        for changed in (LINE.replace('contentBytes=20', 'contentBytes=-1'),
                        LINE.replace('b'*64, 'UNAVAILABLE'),
                        LINE.replace('contentBytes=20', 'contentBytes=65537')):
            self.assertEqual('NOT_FOUND', self.parsed(changed)['status'])

    def test_long_bounds(self):
        self.assertEqual('CAPTURED', self.parsed(LINE.replace('version=4', 'version=9223372036854775807'))['status'])
        self.assertEqual('NOT_FOUND', self.parsed(LINE.replace('epoch=1', 'epoch=9223372036854775808'))['status'])

    def test_size_cap(self):
        self.assertEqual('SIZE_LIMIT', d.parse(b'x'*(d.MAX_BYTES+1), ACTOR, PROPOSAL)['status'])

    def test_no_appended_or_unrelated_secrets(self):
        sentinel = 'FAKE_PASSWORD_DO_NOT_RETAIN'
        self.assertEqual('NOT_FOUND', self.parsed(LINE+' '+sentinel)['status'])
        result = self.parsed(sentinel+'\n'+LINE+'\n'+sentinel)
        self.assertNotIn(sentinel, json.dumps(result))

    def test_truncated_and_utf8(self):
        self.assertEqual('NOT_FOUND', self.parsed(LINE[:-5])['status'])
        self.assertEqual('CAPTURED', d.parse(b'\xff\n'+LINE.encode(), ACTOR, PROPOSAL)['status'])

    def test_record_count_and_dedup(self):
        self.assertEqual(1, len(self.parsed(LINE+'\n'+LINE)['records']))
        self.assertEqual(8, len(self.parsed('\n'.join(LINE.replace('version=4', f'version={i}') for i in range(20)))['records']))

    def test_identity_rejected(self):
        for actor, proposal in [('0', PROPOSAL), ('03', PROPOSAL), ('9223372036854775808', PROPOSAL), ('3', 'invalid')]:
            with self.assertRaises(ValueError):
                d.parse(b'', actor, proposal)

    def test_java_enum_parity(self):
        source = Path(r'C:/Users/default.LAPTOP-9T9UMS3I/.codex/worktrees/care-ai-output-diagnostics-001/duricare-backend/DuriCare/src/main/java/ctu/project/duricare/care/planning/ai/service/CareAiOutputDiagnostic.java').read_text()
        for name, expected in [('Reason', d.REASONS), ('Field', d.FIELDS)]:
            body = source.split('enum '+name+' {')[1].split('}')[0].split(';')[0]
            self.assertEqual(expected, frozenset(re.findall(r'\b[A-Z_][A-Z_0-9]+\b', body)))


class CaptureTests(unittest.TestCase):
    def capture(self, reader=lambda args: ('READ', LINE.encode())):
        return d.capture(CONTAINER, ACTOR, PROPOSAL, SINCE, reader)

    def test_docker_arguments(self):
        def reader(args):
            self.assertEqual(['docker','logs','--since',SINCE,'--tail','2000',CONTAINER], args)
            return 'READ', LINE.encode()
        self.assertEqual('CAPTURED', self.capture(reader)['status'])

    def test_invalid_container_window(self):
        for container, since in [('bad', SINCE), (CONTAINER, '--all')]:
            with self.assertRaises(ValueError):
                d.capture(container, ACTOR, PROPOSAL, since)

    def test_failure_statuses(self):
        for status in ('TIMEOUT', 'SIZE_LIMIT', 'READ_FAILED'):
            self.assertEqual([], self.capture(lambda args: (status,b'FAKE_SECRET'))['records'])

    def test_sidecar_drops_extras(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp)/'capture.json'
            value = self.capture()
            value['secret'] = 'FAKE_SECRET'
            value['records'][0]['secret'] = 'FAKE_SECRET'
            d.save_capture(path, value)
            self.assertNotIn('FAKE_SECRET', path.read_text())

    def test_preserve_capture_after_removal(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp)/'capture.json'
            d.save_capture(path, self.capture())
            before = path.read_bytes()
            d.save_capture(path, self.capture(lambda args: ('READ_FAILED', b'')))
            self.assertEqual(before, path.read_bytes())

    def test_existing_identity_not_overwritten(self):
        with tempfile.TemporaryDirectory() as tmp:
            path = Path(tmp)/'capture.json'
            d.save_capture(path, self.capture())
            result = self.capture(lambda args: ('READ_FAILED', b''))
            result['actorId'] = '4'
            with self.assertRaises(ValueError):
                d.save_capture(path, result)

    def test_reject_forged_metadata(self):
        with tempfile.TemporaryDirectory() as tmp:
            value = self.capture()
            value['records'][0]['reason'] = 'ARBITRARY_SECRET'
            with self.assertRaises(ValueError):
                d.save_capture(Path(tmp)/'capture.json', value)

    def test_real_child_timeout(self):
        start = time.monotonic()
        status, raw = d.bounded_process([sys.executable,'-c','import time;time.sleep(10)'], seconds=.2)
        self.assertEqual(('TIMEOUT', b''), (status, raw))
        self.assertLess(time.monotonic()-start, 2)

    def test_real_child_overflow(self):
        status, raw = d.bounded_process([sys.executable,'-c','import sys;sys.stdout.write("x"*10000);sys.stdout.flush()'], limit=100)
        self.assertEqual(('SIZE_LIMIT', b''), (status, raw))

    def test_real_child_stderr(self):
        status, raw = d.bounded_process([sys.executable,'-c','import sys;sys.stderr.write("fixture");sys.stderr.flush()'])
        self.assertEqual(('READ', b'fixture'), (status, raw))

    def test_real_child_nonzero(self):
        self.assertEqual(('READ_FAILED',b''), d.bounded_process([sys.executable,'-c','raise SystemExit(2)']))

    def test_before_restore_bad_files(self):
        with tempfile.TemporaryDirectory() as tmp:
            self.assertEqual('CAPTURE_FAILED_RECOVERY_CONTINUES', d.before_restore(tmp, {'Id':CONTAINER}))

    def test_before_restore_persists_safe_capture(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root/'contract.json').write_text(json.dumps({'expectedActorId':ACTOR,'request':{'operationId':PROPOSAL}}))
            (root/'window-attempt.json').write_text(json.dumps({'startedUtc':SINCE}))
            with patch.object(d,'capture',return_value=self.capture()) as collector:
                self.assertEqual('CAPTURED',d.before_restore(root,{'Id':CONTAINER}))
                collector.assert_called_once_with(CONTAINER,ACTOR,PROPOSAL,SINCE)
            self.assertEqual('CAPTURED',json.loads((root/'diagnostic-capture.json').read_text())['status'])

    def test_before_restore_save_failure_returns(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            (root/'contract.json').write_text(json.dumps({'expectedActorId':ACTOR,'request':{'operationId':PROPOSAL}}))
            (root/'window-attempt.json').write_text(json.dumps({'startedUtc':SINCE}))
            with patch.object(d,'capture',return_value=self.capture()), patch.object(d,'save_capture',side_effect=OSError('FAKE_SECRET')):
                self.assertEqual('CAPTURE_FAILED_RECOVERY_CONTINUES',d.before_restore(root,{'Id':CONTAINER}))


class RestoreTests(unittest.TestCase):
    def simulate(self, capture_failure=False, already_off=False, drift=False):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            before = {'CROP_CARE_AI_ENABLED':'false','CROP_CARE_REMINDERS_ENABLED':'false'}
            (root/'runtime-env.before.json').write_text(json.dumps(before))
            events=[]
            initial = dict(before, CROP_CARE_AI_ENABLED='true') if not already_off else before
            def container(env):
                return {'Id':CONTAINER,'Image':'sha256:pinned','State':{'Running':True},
                        'Config':{'Env':[k+'='+v for k,v in env.items()]}}
            first = container(initial)
            if drift:
                first['Image']='sha256:other'
            def collect(*args):
                events.append('capture')
                if capture_failure:
                    raise OSError('FAKE_SECRET')
            with patch.multiple(runtime, ROOT=root,
                 save=lambda name,value:(root/name).write_text(json.dumps(value)),
                 load=lambda name: {'imageId':'sha256:pinned','image':'pinned'} if name=='plan.json' else before,
                 files_unchanged=lambda plan: None,
                 containers=unittest.mock.Mock(side_effect=[first,container(before)]),
                 before_restore=collect, compose=lambda on: ['compose'],
                 run=lambda args,**kwargs:events.append('recreate'), wait_health=lambda:{'csrf':200}):
                if drift:
                    with self.assertRaises(AssertionError): runtime.restore('TEST')
                else:
                    self.assertEqual('PILOT_RESTORED_OFF', runtime.restore('TEST')['status'])
            return events

    def test_capture_before_recreate(self):
        self.assertEqual(['capture','recreate'], self.simulate())

    def test_capture_exception_never_blocks_off(self):
        self.assertEqual(['capture','recreate'], self.simulate(capture_failure=True))

    def test_already_off_no_new_capture(self):
        self.assertEqual([], self.simulate(already_off=True))

    def test_image_drift_preserved(self):
        self.assertEqual([], self.simulate(drift=True))

    def test_cli_unbound(self):
        proc = subprocess.run([sys.executable,'-B',str(Path(runtime.__file__)),'on'], capture_output=True)
        self.assertEqual(2,proc.returncode)
        self.assertIn(b'NOT_AUTHORIZED_FOR_LIVE',proc.stdout)

    def test_command_and_window_unbound(self):
        with self.assertRaises(RuntimeError): runtime.run(['docker','ps'])
        with self.assertRaises(RuntimeError): runtime.open_window()

    def test_environment_drift_guard(self):
        with self.assertRaises(AssertionError):
            runtime.validate_env({'CROP_CARE_AI_ENABLED':'false','OTHER':'unchanged'},
                                 {'CROP_CARE_AI_ENABLED':'true','OTHER':'changed'},True)

    def test_missing_executable_safe(self):
        self.assertEqual(('READ_FAILED',b''),d.bounded_process(['nonexistent-duricare-diagnostic-fixture-exe']))


if __name__ == '__main__':
    suite = unittest.defaultTestLoader.loadTestsFromModule(sys.modules[__name__])
    report = unittest.TextTestRunner(verbosity=2).run(suite)
    Path(__file__).with_name('OFFLINE-TESTS.json').write_text(json.dumps({
        'tests':report.testsRun,'failures':len(report.failures),'errors':len(report.errors),
        'skipped':len(report.skipped),'providerCalls':0,'productionChanges':0,
        'scope':'synthetic parser, local subprocesses and restore doubles; not application acceptance'},indent=2))
    raise SystemExit(not report.wasSuccessful())
