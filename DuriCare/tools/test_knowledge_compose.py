import contextlib
import copy
import importlib.util
import io
import json
from pathlib import Path
import subprocess
import sys
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location('kc', Path(__file__).with_name('knowledge_compose.py'))
kc = importlib.util.module_from_spec(spec)
spec.loader.exec_module(kc)
IMAGE = 'duricare-backend:release-123'


def fixture():
    env = dict(SPRING_JPA_HIBERNATE_DDL_AUTO='validate', SPRING_SQL_INIT_MODE='never',
               QDRANT_INITIALIZE_SCHEMA='false', KNOWLEDGE_INGEST_ON_STARTUP='false',
               KNOWLEDGE_IMPORT_ENABLED='true', KNOWLEDGE_PUBLICATION_API_ENABLED='true',
               KNOWLEDGE_PUBLICATION_BINDINGS_ENABLED='true', KNOWLEDGE_GOVERNED_RETRIEVAL_ENABLED='true',
               KNOWLEDGE_IMPORT_ADMISSION_CONNECTION_MODE='DIRECT',
               KNOWLEDGE_PUBLICATION_WORKER_ENABLED='false', KNOWLEDGE_PUBLICATION_ACTIVATION_ENABLED='false',
               KNOWLEDGE_PUBLICATION_BINDINGS_MANIFEST_SHA256='a'*64,
               KNOWLEDGE_PUBLICATION_BINDINGS_MANIFEST_LOCATION='file:///etc/duricare/rag/acceptance.json',
               KNOWLEDGE_IMPORT_PRIVATE_ROOT='/private', KNOWLEDGE_IMPORT_ADMISSION_TOPOLOGY_FILE='/config/topology.json',
               QDRANT_COLLECTION_NAME='matched_successor')
    return {'services': {'backend': {'image': IMAGE, 'environment': env,
      'entrypoint':['java','-Xms256m','-Xmx1g','-jar','/app/app.jar'],
      'volumes':[{'source':'/opt/duricare/rag-binding/acceptance.json','target':'/etc/duricare/rag/acceptance.json','read_only':True},
                 {'source':'/host/private','target':'/private','read_only':False},
                 {'source':'/host/topology.json','target':'/config/topology.json','read_only':True}]}}}


class Validation(unittest.TestCase):
    def test_restored_reader_profile(self):
        kc.validate(fixture(), IMAGE)

    def test_auto_profile(self):
        f=fixture();f['services']['backend']['environment'].update(KNOWLEDGE_PUBLICATION_WORKER_ENABLED='true',KNOWLEDGE_PUBLICATION_ACTIVATION_ENABLED='true')
        kc.validate(f,IMAGE)

    def test_required_safety_settings_fail_closed(self):
        for key in ['SPRING_JPA_HIBERNATE_DDL_AUTO','SPRING_SQL_INIT_MODE','QDRANT_INITIALIZE_SCHEMA',
                    'KNOWLEDGE_IMPORT_ENABLED','KNOWLEDGE_PUBLICATION_BINDINGS_ENABLED','KNOWLEDGE_GOVERNED_RETRIEVAL_ENABLED',
                    'KNOWLEDGE_IMPORT_ADMISSION_CONNECTION_MODE','KNOWLEDGE_INGEST_ON_STARTUP']:
            with self.subTest(key=key):
                f=fixture();del f['services']['backend']['environment'][key]
                with self.assertRaises(kc.Refused):kc.validate(f,IMAGE)

    def test_missing_explicit_gate(self):
        f=fixture();del f['services']['backend']['environment']['KNOWLEDGE_PUBLICATION_WORKER_ENABLED']
        with self.assertRaises(kc.Refused):kc.validate(f,IMAGE)

    def test_activation_without_worker(self):
        f=fixture();f['services']['backend']['environment']['KNOWLEDGE_PUBLICATION_ACTIVATION_ENABLED']='true'
        with self.assertRaises(kc.Refused):kc.validate(f,IMAGE)

    def test_original_unproven_collection(self):
        f=fixture();f['services']['backend']['environment']['QDRANT_COLLECTION_NAME']='duricare_knowledge'
        with self.assertRaises(kc.Refused):kc.validate(f,IMAGE)

    def test_manifest_removed_or_writable(self):
        for mounts in [[],[dict(fixture()['services']['backend']['volumes'][0],read_only=False)]]:
            f=fixture();f['services']['backend']['volumes']=mounts
            with self.assertRaises(kc.Refused):kc.validate(f,IMAGE)

    def test_private_storage_not_mounted(self):
        f=fixture();f['services']['backend']['volumes'].pop(1)
        with self.assertRaises(kc.Refused):kc.validate(f,IMAGE)

    def test_topology_not_readonly(self):
        f=fixture();f['services']['backend']['volumes'][2]['read_only']=False
        with self.assertRaises(kc.Refused):kc.validate(f,IMAGE)

    def test_config_override_refused(self):
        f=fixture();f['services']['backend']['environment']['SPRING_APPLICATION_JSON']='secret'
        with self.assertRaises(kc.Refused):kc.validate(f,IMAGE)

    def test_command_override_refused(self):
        f=fixture();f['services']['backend']['command']=['--spring.jpa.hibernate.ddl-auto=update']
        with self.assertRaises(kc.Refused):kc.validate(f,IMAGE)

    def test_image_override_refused(self):
        with self.assertRaises(kc.Refused):kc.validate(fixture(),'duricare-backend:release-124')

    def test_four_file_order_and_project_directory(self):
        args=kc.compose_args(Path('/app'),Path('/releases/123'),Path('/snapshot.yml'),IMAGE)
        self.assertEqual([args[i+1].replace('\\','/') for i,x in enumerate(args) if x=='-f'],
                         ['/app/compose.backend.yml','/releases/123/compose.image.yml','/opt/duricare/import-config/compose.import.yml','/snapshot.yml'])
        self.assertIn('--project-directory',args)

    def test_bad_image_tag_refused(self):
        with self.assertRaises(kc.Refused):kc.compose_args(Path('/a'),Path('/b'),Path('/c'),'latest')

    def invoke(self,execute=False,error=False):
        argv=['tool','--app-dir','/app','--release-dir','/releases/123','--runtime-file','/snapshot.yml','--image',IMAGE]
        if execute:argv+=['--execute']
        result=subprocess.CompletedProcess([],0,stdout=json.dumps(fixture()).encode())
        with patch.object(sys,'argv',argv), patch.object(kc.subprocess,'run',side_effect=subprocess.CalledProcessError(1,[],stderr=b'SECRET_VALUE') if error else [result,result]) as run, contextlib.redirect_stdout(io.StringIO()) as output:
            if error:
                with self.assertRaises(SystemExit):kc.main()
            else:kc.main()
        return run,output.getvalue()

    def test_default_is_preflight_only(self):
        run,out=self.invoke();self.assertEqual(run.call_count,1);self.assertIn('NO_MUTATION',out)

    def test_explicit_execute_retains_safe_flags(self):
        run,out=self.invoke(execute=True);args=run.call_args_list[1].args[0]
        self.assertIn('--no-deps',args);self.assertIn('--no-build',args);self.assertIn('--force-recreate',args)
        self.assertIn('NEEDS_ACCEPTANCE',out)

    def test_failed_compose_does_not_echo_credentials(self):
        run,out=self.invoke(error=True);self.assertEqual(run.call_count,1);self.assertNotIn('SECRET_VALUE',out)


if __name__ == '__main__':
    unittest.main(verbosity=2)
