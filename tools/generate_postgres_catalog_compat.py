"""Regenerate finite reviewed PostgreSQL catalog representations, offline only."""
import hashlib,json,pathlib,re
DB=pathlib.Path(__file__).resolve().parents[1]/'DuriCare/src/main/resources/db'
original=(DB/'knowledge-origin-verifiers.sql').read_text(encoding='utf-8')
array=re.compile(r"(\(ARRAY\[((?:'[^']*'::character varying(?:, )?)+)\]\)|ARRAY\[((?:'[^']*'::character varying(?:, )?)+)\])::text\[\]")
def variant(text):
    def replace(m):
        elements=(m.group(2) or m.group(3)).split(', ')
        return 'ARRAY['+', '.join(('('+e+')::text' if m.group(2) else e+'::text') for e in elements)+']'
    return array.sub(replace,text)
def strings(value):
    if isinstance(value,str):yield value
    elif isinstance(value,list):
        for v in value:yield from strings(v)
    elif isinstance(value,dict):
        for v in value.values():yield from strings(v)
values=[]
for block in re.findall(r'\$contract\$(.*?)\$contract\$',original,re.S):values.extend(strings(json.loads(block)))
for name in ['knowledge-publication-catalog.json','knowledge-publication-worker-catalog.json']:
    for field in ['constraints','indexes']:
        values.extend(strings(json.loads((DB/name).read_text())[field]))
pairs={v:variant(v) for v in values if variant(v)!=v}
assert len(set(pairs.values()))==len(pairs)
mapping={v:k for k,v in sorted(pairs.items())}
(DB/'postgres-catalog-representations.json').write_text(json.dumps(mapping,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
functions=re.findall(r'CREATE FUNCTION (__SCHEMA__\.(korg(?:2)?_schema_problem)\(.*?\) RETURNS text LANGUAGE plpgsql SET search_path=pg_catalog AS )\$origin_bridge\$(.*?)\$origin_bridge\$;',original,re.S)
assert len(functions)==2
def md5(s):return hashlib.md5(s.encode()).hexdigest()
new=[]
for signature,name,body in functions:
    body=body.replace('DECLARE','DECLARE\n    representations constant jsonb := $pg17_representations$'+json.dumps(mapping,ensure_ascii=False,sort_keys=True)+'$pg17_representations$::jsonb;',1)
    body=re.sub(r'pg_get_(?:constraintdef|indexdef|expr)\([^()]*\)',lambda m:"coalesce(representations->>"+m.group()+","+m.group()+")",body)
    new.append((signature,name,body))
def preflight(allowed):
    tests=[]
    for signature,name,body in functions:
        hashes=allowed[name]
        tests.append("""    IF NOT EXISTS(SELECT FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace
      WHERE n.nspname='__SCHEMA__' AND p.oid=to_regprocedure('__SCHEMA__."""+name+('()' if '2_' in name else '(text)')+"""')
      AND p.proowner=owner_id AND NOT p.prosecdef AND p.prokind='f' AND p.proconfig=ARRAY['search_path=pg_catalog']::text[]
      AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof AND p.provolatile='v' AND p.proparallel='u'
      AND p.prorettype='text'::regtype AND p.prolang=(SELECT oid FROM pg_language WHERE lanname='plpgsql')
      AND (SELECT count(*) FROM pg_proc other WHERE other.pronamespace=p.pronamespace AND other.proname=p.proname)=1
      AND NOT EXISTS(SELECT FROM aclexplode(coalesce(p.proacl,acldefault('f',p.proowner))) WHERE grantee<>p.proowner)
      AND md5(replace(p.prosrc,chr(13)||chr(10),chr(10))) IN ("""+','.join("md5(replace("+"$trusted_body$"+h+"$trusted_body$"+",chr(13)||chr(10),chr(10)))" for h in hashes)+""")) THEN
      RAISE EXCEPTION 'PGCAT_UNTRUSTED_BASE';
    END IF;""")
    return """BEGIN;
SET LOCAL search_path=pg_catalog;
SET LOCAL lock_timeout='2s';
SET LOCAL statement_timeout='30s';
DO $pgcat_preflight$
DECLARE owner_id oid;
BEGIN
    SELECT relowner INTO owner_id FROM pg_class WHERE oid=to_regclass('__SCHEMA__.knowledge_source');
    IF owner_id IS NULL OR current_user<>pg_get_userbyid(owner_id) THEN RAISE EXCEPTION 'PGCAT_OWNER_REQUIRED'; END IF;
"""+'\n'.join(tests)+"\nEND $pgcat_preflight$;\n"
# Bodies in dollar strings are schema-substituted together with the migration,
# avoiding hashes that are valid only for the placeholder schema.
allowed={name:[oldbody,body] for (_,name,oldbody),(_,_,body) in zip(functions,new)}
header='-- POSTGRES-CATALOG-COMPAT-001. Explicit operator migration; never startup SQL.\n-- Replace __SCHEMA__ with the reviewed schema. Preserves old migration resources.\n'
apply=header+preflight(allowed)
for signature,name,body in new:apply+='CREATE OR REPLACE FUNCTION '+signature+'$origin_bridge$'+body+'$origin_bridge$;\n'
apply+="""DO $pgcat_postcheck$
BEGIN
    IF __SCHEMA__.korg_schema_problem('ready') IS NOT NULL OR __SCHEMA__.korg2_schema_problem() IS NOT NULL THEN
        RAISE EXCEPTION 'PGCAT_POSTCHECK_FAILED';
    END IF;
END $pgcat_postcheck$;
COMMIT;
"""
rollback=header+'-- Rollback on a restored representation may close readiness again; it does not change data.\n'+preflight(allowed)
for signature,name,body in functions:rollback+='CREATE OR REPLACE FUNCTION '+signature+'$origin_bridge$'+body+'$origin_bridge$;\n'
rollback+='COMMIT;\n'
for name,text in [('postgres-catalog-compat-expand.sql',apply),('postgres-catalog-compat-rollback.sql',rollback)]:
    (DB/name).write_text(text,encoding='utf-8',newline='\n')
print(json.dumps({'fullStringPairs':len(mapping),'functionBodies':len(new)}))
