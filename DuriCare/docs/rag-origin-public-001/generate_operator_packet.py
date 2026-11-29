"""Render owner-run SQL from one reviewed resource set or exact release JAR. No DB calls."""
import argparse,hashlib,json,re,zipfile
from pathlib import Path
NAMES=['knowledge-origin-expand.sql','knowledge-origin-verifiers.sql','knowledge-origin-catalog-readonly.sql','knowledge-origin-catalog.json']
FUNCTIONS={'korg_public_hash':('knowledge-origin-expand.sql','$body$'),'korg_guard':('knowledge-origin-expand.sql','$body$'),'korg_required':('knowledge-origin-expand.sql','$body$'),'korg_schema_problem':('knowledge-origin-verifiers.sql','$origin_bridge$'),'korg2_schema_problem':('knowledge-origin-verifiers.sql','$origin_bridge$')}
def digest(b):return hashlib.sha256(b).hexdigest()
def render(resources,schema):
 if not re.fullmatch(r'[a-z_][a-z0-9_]{0,62}',schema) or schema.startswith('pg_'):raise ValueError('Invalid approved schema')
 template=resources['knowledge-origin-catalog-readonly.sql'].decode('utf-8')
 if "'__SCHEMA__','@@ORIGIN_SCHEMA@@'" in template or "'bodyMd5',md5(replace(p.prosrc,chr(13)||chr(10),chr(10)))" not in template:
  raise ValueError('Superseded origin resources; use the reviewed fixed release')
 sql={n:resources[n].decode('utf-8').replace('\r\n','\n').replace('__SCHEMA__',schema) for n in NAMES if n.endswith('.sql')}
 expected=json.loads(resources['knowledge-origin-catalog.json'])
 assert {f['name'] for f in expected['companions']['functions']}==set(FUNCTIONS)
 for f in expected['companions']['functions']:
  source,delimiter=FUNCTIONS[f['name']]
  m=re.search('CREATE FUNCTION '+re.escape(schema+'.'+f['name'])+'.*?'+re.escape(delimiter)+'(.*?)'+re.escape(delimiter),sql[source],re.S)
  if m is None:raise ValueError('Missing pinned function body')
  f['bodyMd5']=hashlib.md5(m.group(1).encode()).hexdigest()
 catalog=sql['knowledge-origin-catalog-readonly.sql'].strip().rstrip(';')
 expectedJson=json.dumps(expected,ensure_ascii=False,separators=(',',':'))
 assert '$origin_expected$' not in expectedJson
 post='''-- Same private catalog and exact function-source binding used by OriginSchema.
-- Short read-only transaction; restore caller visibility at COMMIT.
BEGIN READ ONLY;
SET LOCAL search_path=pg_catalog;
DO $origin_check$
DECLARE actual jsonb; expected jsonb := $origin_expected$'''+expectedJson+'''$origin_expected$::jsonb;
BEGIN
 SELECT ('''+catalog+''')::jsonb INTO actual;
 IF actual IS DISTINCT FROM expected THEN RAISE EXCEPTION 'origin_exact_catalog_mismatch'; END IF;
 IF '''+schema+'''.korg_schema_problem('ready') IS NOT NULL OR '''+schema+'''.korg2_schema_problem() IS NOT NULL THEN RAISE EXCEPTION 'origin_predecessor_bridge_not_ready'; END IF;
END $origin_check$;
SELECT 'ORIGIN_CATALOG_PASS_PENDING_RUNTIME_ACCEPTANCE' AS status;
COMMIT;
'''
 return {'02-expand.sql':sql['knowledge-origin-expand.sql'].encode(),'03-verifiers.sql':sql['knowledge-origin-verifiers.sql'].encode(),'04-postcheck.sql':post.encode(),'expected-schema-bound.json':(json.dumps(expected,ensure_ascii=False,indent=2)+'\n').encode()}
def main():
 a=argparse.ArgumentParser(description=__doc__);g=a.add_mutually_exclusive_group(required=True);g.add_argument('--jar',type=Path);g.add_argument('--resources',type=Path);a.add_argument('--schema',required=True);a.add_argument('--out',type=Path,required=True);v=a.parse_args()
 if v.jar:
  with zipfile.ZipFile(v.jar) as z:resources={n:z.read('BOOT-INF/classes/db/'+n) for n in NAMES}
  source={'kind':'JAR','path':str(v.jar),'sha256':digest(v.jar.read_bytes())}
 else:
  resources={n:(v.resources/n).read_bytes() for n in NAMES};source={'kind':'LOCAL_RESOURCES_FOR_REVIEW_ONLY','path':str(v.resources)}
 files=render(resources,v.schema);v.out.mkdir(parents=True,exist_ok=True)
 for name,data in files.items():
  path=v.out/name
  if path.exists() and path.read_bytes()!=data:raise ValueError('Output exists with different bytes; use a new evidence folder')
  path.write_bytes(data)
 manifest={'status':'RENDERED_NOT_EXECUTED','schema':v.schema,'source':source,'inputs':[{ 'name':n,'sha256':digest(resources[n])} for n in NAMES],'outputs':[{'path':n,'sha256':digest(data)} for n,data in sorted(files.items())],'requires':'Approved target/image/writer-quiescence and migration window. Do not reuse the failed older operator packet. Holding schema is retained; fresh expansion refuses existing target tables.'}
 (v.out/'MANIFEST.json').write_text(json.dumps(manifest,indent=2)+'\n',encoding='utf-8');print(json.dumps({'status':manifest['status'],'sourceKind':source['kind'],'outputs':len(files)}))
if __name__=='__main__':main()
