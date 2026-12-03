import copy
import importlib.util
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('logging_operator', Path(__file__).with_name('runtime_logging.py'))
operator = importlib.util.module_from_spec(spec)
spec.loader.exec_module(operator)


class LoggingOperator(unittest.TestCase):
    def setUp(self):
        self.temporary = tempfile.TemporaryDirectory()
        self.root = Path(self.temporary.name)
        self.runtime = self.root / 'runtime.json'
        self.pg = self.root / 'postgres.yml'
        self.runtime.write_text(json.dumps({'services': {'backend': {'environment': {'DB_PASSWORD': 'TEST-only'}, 'networks': ['private']}}}))
        self.pg.write_text('fixture YAML; consumed by mocked Compose only')
        self.config = {'name': 'existing', 'services': {'postgres': {'image': 'pinned', 'volumes': ['production-data'], 'networks': ['private']}}}
        self.patches = [patch.object(operator, 'RUNTIME', self.runtime), patch.object(operator, 'POSTGRES', self.pg),
                        patch.object(operator, 'BACKUPS', self.root / 'private-backups'), patch.object(operator, 'compose', side_effect=self.compose)]
        for item in self.patches:
            item.start()

    def tearDown(self):
        for item in reversed(self.patches):
            item.stop()
        self.temporary.cleanup()

    def compose(self, path):
        return copy.deepcopy(self.config) if path == self.pg else json.loads(path.read_text())

    def test_default_preflight_never_writes_sources_or_backup(self):
        before = [self.runtime.read_bytes(), self.pg.read_bytes()]
        result = operator.run()
        self.assertEqual(result['status'], 'LOGGING_PREFLIGHT_NO_CONFIGURATION_CHANGE')
        self.assertEqual(before, [self.runtime.read_bytes(), self.pg.read_bytes()])
        self.assertFalse((self.root / 'private-backups').exists())
        self.assertNotIn('TEST-only', json.dumps(result))

    def test_only_logging_projection_changes(self):
        candidate = operator.with_logging(self.config, 'postgres')
        candidate['services']['postgres'].pop('logging')
        self.assertEqual(candidate, self.config)

    def test_apply_requires_exact_hashes(self):
        for first, second in [(None, None), ('0' * 64, '0' * 64)]:
            with self.assertRaises(operator.Refused):
                operator.run(True, first, second)
        self.assertFalse((self.root / 'private-backups').exists())

    def test_ambiguous_compose_render_refused_before_mutation(self):
        with patch.object(operator, 'compose', side_effect=[self.config, {}]):
            with self.assertRaisesRegex(operator.Refused, 'POSTGRES_RENDER_CHANGED'):
                operator.run()

    @unittest.skipIf(os.name == 'nt', 'Real POSIX file permissions/atomic replacement are exercised in the Linux fixture.')
    def test_apply_preserves_db_configuration_and_records_private_originals(self):
        runtime = self.runtime.read_bytes()
        pg = self.pg.read_bytes()
        with patch.object(operator.os, 'geteuid', return_value=0):
            result = operator.run(True, operator.sha(runtime), operator.sha(pg))
        self.assertEqual(result['status'], 'LOGGING_FILES_PREPARED_RECREATION_NOT_RUN')
        self.assertEqual(result['restarts'], 0)
        self.assertEqual(json.loads(self.runtime.read_text())['services']['backend']['environment']['DB_PASSWORD'], 'TEST-only')
        backup = next((self.root / 'private-backups').iterdir())
        self.assertEqual((backup / '0.original').read_bytes(), runtime)
        self.assertEqual((backup / '1.original').read_bytes(), pg)
        self.assertEqual(self.runtime.stat().st_mode & 0o777, 0o600)


if __name__ == '__main__':
    unittest.main()
