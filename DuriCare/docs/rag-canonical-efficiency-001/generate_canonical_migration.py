"""Generate exact old/new canonical transports from reviewed repository inputs. No DB calls."""
from pathlib import Path
import copy
import json
import re

ROOT = Path(__file__).resolve().parents[2]
DB = ROOT / 'src/main/resources/db'


def read(name):
    return (DB / name).read_text(encoding='utf8').replace('\r\n', '\n')


def body(source, name, tag):
    match = re.search(r'(?m)^CREATE (?:OR REPLACE )?FUNCTION __SCHEMA__\.' + name
                      + r'\(.*?' + re.escape(tag) + '(.*?)' + re.escape(tag), source, re.S)
    assert match, name
    return match.group(1)


def literal(value, tag):
    delimiter = '$' + tag + '$'
    assert delimiter not in value
    return delimiter + value + delimiter


def compact(value):
    return json.dumps(value, ensure_ascii=False, separators=(',', ':'))


worker = read('knowledge-publication-worker.sql')
old_canonical = body(worker, 'kp_canonical', '$worker_body$')
old_verifier = body(worker, 'kp_schema_problem', '$worker_catalog$')
old_catalog = json.loads(read('knowledge-publication-worker-catalog.json'))
old_branch = '''  result:='"'; FOR i IN 1..length(value#>>'{}') LOOP ch:=substr(value#>>'{}',i,1); result:=result||CASE WHEN ch IN ('"',E'\\\\') THEN E'\\\\'||ch WHEN ascii(ch)<32 THEN E'\\\\u'||lpad(to_hex(ascii(ch)),4,'0') ELSE ch END; END LOOP; RETURN result||'"';'''
new_branch = '''  SELECT '"'||coalesce(string_agg(CASE WHEN part IN ('"',E'\\\\') THEN E'\\\\'||part
    WHEN ascii(part)<32 THEN E'\\\\u'||lpad(to_hex(ascii(part)),4,'0') ELSE part END,'' ORDER BY ordinal),'')||'"'
   INTO result FROM regexp_split_to_table(value#>>'{}','') WITH ORDINALITY AS chars(part,ordinal) WHERE part<>'';
  RETURN result;'''
assert old_canonical.count(old_branch) == 1
canonical = old_canonical.replace(old_branch, new_branch)
expected = copy.deepcopy(old_catalog)
for row in expected['functions']:
    if row[0] == 'kp_canonical':
        assert row[1] == old_canonical
        row[1] = canonical
verifier = re.sub(r'\$expected\$.*?\$expected\$', lambda _: '$expected$' + compact(expected)
                  + '$expected$', old_verifier, flags=re.S)


def functions(canonical_body, verifier_body):
    return ("CREATE OR REPLACE FUNCTION __SCHEMA__.kp_canonical(value jsonb) RETURNS text\n"
            "LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS $canonical_body$" + canonical_body
            + "$canonical_body$;\n"
            "CREATE OR REPLACE FUNCTION __SCHEMA__.kp_schema_problem() RETURNS text\n"
            "LANGUAGE plpgsql SECURITY INVOKER SET search_path=pg_catalog AS $canonical_catalog$" + verifier_body
            + "$canonical_catalog$;\n")


def check(allowed, tag):
    """Same full publication catalog, privacy, finite aliases and origin bindings as Java."""
    count = "SELECT count(*) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__' AND c.relkind='r' AND c.relname IN ('knowledge_revision_origin','knowledge_decision_origin','knowledge_publication_origin','knowledge_origin_legacy_publication')"
    query = read('publication-catalog-readonly.sql').strip().rstrip(';')
    query = query.replace('__FUNCTIONS__', "'kp_canonical','kp_guard','kp_coherent','kp_snapshot_valid','kp_point_id','kp_receipt_valid'")
    query = query.replace('AND NOT t.tgisinternal)', "AND NOT t.tgisinternal AND NOT (origin_total=4 AND c.relname='knowledge_publication' AND t.tgname='korg_publication_required'))")
    query = query.replace('FROM pg_constraint x JOIN', "FROM (SELECT * FROM pg_constraint WHERE NOT (origin_total=4 AND conname='korg_publication_required' AND contype='t')) x JOIN")
    # Privacy checks are copied unchanged, except a failure raises to abort the transport.
    privacy = old_verifier[old_verifier.index(' FOR owned_table IN'):old_verifier.rindex(' RETURN NULL;')]
    privacy = re.sub(r"RETURN ('[^']*');", r'RAISE EXCEPTION \1;', privacy)
    auths = []
    for version in allowed:
        auths.append('md5(replace(p.prosrc,chr(13)||chr(10),chr(10)))=md5('
                     + literal(old_verifier if version == 'old' else verifier, 'trusted_' + version) + ')')
    expected_choice = ('CASE WHEN actual_hash=md5(' + literal(old_verifier, 'old_body') + ') THEN '
                       + literal(compact(old_catalog), 'old_catalog') + '::jsonb ELSE '
                       + literal(compact(expected), 'new_catalog') + '::jsonb END')
    origin_query = read('knowledge-origin-catalog-readonly.sql').strip().rstrip(';')
    origin_expected = json.loads(read('knowledge-origin-catalog.json'))
    origin_bindings = []
    for entry in origin_expected['companions']['functions']:
        name = entry['name']
        source = 'knowledge-origin-expand.sql' if name in ('korg_public_hash', 'korg_guard', 'korg_required') else 'knowledge-origin-verifiers.sql'
        delimiter = '$body$' if source == 'knowledge-origin-expand.sql' else '$origin_bridge$'
        options = [body(read(source), name, delimiter)]
        if source == 'knowledge-origin-verifiers.sql':
            options.append(body(read('postgres-catalog-compat-expand.sql'), name, delimiter))
        origin_bindings.append("IF observed->>'name'=" + literal(name, 'origin_name_' + name)
                               + " AND observed->>'bodyMd5' IN ("
                               + ','.join('md5(' + literal(b, 'origin_' + name + str(i)) + ')' for i, b in enumerate(options))
                               + ") THEN origin_expected:=jsonb_set(origin_expected,ARRAY['companions','functions',idx::text,'bodyMd5'],observed->'bodyMd5'); END IF;")
        # Unknown bodies never match the expected catalog even if the resource has a placeholder.
        entry['bodyMd5'] = 'UNTRUSTED'
    return '''DO $''' + tag + '''$
DECLARE actual jsonb; expected jsonb; aliases jsonb := ''' + literal(read('postgres-catalog-representations.json'), 'aliases') + '''::jsonb;
 actual_hash text; trusted boolean; origin_total int; origin_actual jsonb;
 origin_expected jsonb := ''' + literal(compact(origin_expected), 'origin_expected') + '''::jsonb;
 observed jsonb; idx int; owned_table record; b record; f record;
BEGIN
 IF '__SCHEMA__' !~ '^[a-z_][a-z0-9_]{0,62}$' OR '__SCHEMA__' LIKE 'pg_%'
  OR current_user::regrole<>(SELECT relowner FROM pg_class WHERE oid='__SCHEMA__.knowledge_source'::regclass)
  THEN RAISE EXCEPTION 'Invalid schema or owner'; END IF;
 SELECT count(*)=1 AND coalesce(bool_and(NOT p.prosecdef AND p.prokind='f' AND NOT p.proisstrict AND NOT p.proretset
  AND NOT p.proleakproof AND p.provolatile='v' AND p.proparallel='u'
  AND p.prolang=(SELECT oid FROM pg_language WHERE lanname='plpgsql') AND p.pronargs=0
  AND p.prorettype='text'::regtype AND p.proconfig=ARRAY['search_path=pg_catalog']::text[]
  AND p.proowner=current_user::regrole AND (''' + ' OR '.join(auths) + ''')),false),
  min(md5(replace(p.prosrc,chr(13)||chr(10),chr(10)))) INTO trusted,actual_hash
  FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname='__SCHEMA__' AND p.proname='kp_schema_problem';
 IF NOT trusted THEN RAISE EXCEPTION 'Untrusted canonical prerequisite'; END IF;
 expected := ''' + expected_choice + ''';
 SELECT (''' + count + ''') INTO origin_total;
 IF origin_total NOT IN (0,4) THEN RAISE EXCEPTION 'Incomplete origin catalog'; END IF;
 IF origin_total=4 THEN
  SELECT (''' + origin_query + ''')::jsonb INTO origin_actual;
  FOR idx IN 0..jsonb_array_length(origin_expected->'companions'->'functions')-1 LOOP
   SELECT value INTO observed FROM jsonb_array_elements(origin_actual->'companions'->'functions') WHERE value->>'name'=origin_expected->'companions'->'functions'->idx->>'name';
   ''' + '\n   '.join(origin_bindings) + '''
  END LOOP;
  IF origin_actual IS DISTINCT FROM origin_expected THEN RAISE EXCEPTION 'Origin catalog drift'; END IF;
 END IF;
 SELECT (''' + query + ''')::jsonb INTO actual;
 actual:=jsonb_set(actual,'{constraints}',(SELECT jsonb_agg(jsonb_set(row,'{2}',coalesce(aliases->(row->>2),row->2)) ORDER BY ordinal) FROM jsonb_array_elements(actual->'constraints') WITH ORDINALITY AS rows(row,ordinal)));
 actual:=jsonb_set(actual,'{indexes}',(SELECT jsonb_agg(jsonb_set(row,'{1}',coalesce(aliases->(row->>1),row->1)) ORDER BY ordinal) FROM jsonb_array_elements(actual->'indexes') WITH ORDINALITY AS rows(row,ordinal)));
 IF actual IS DISTINCT FROM expected THEN RAISE EXCEPTION 'Canonical catalog drift'; END IF;
''' + privacy + '''
END $''' + tag + '''$;
'''


def transport(payload):
    return '''-- Explicit owner-run transport. No startup execution. Separate target approval required.
BEGIN;
SET LOCAL search_path=pg_catalog;
SET LOCAL lock_timeout='5s';
SET LOCAL statement_timeout='60s';
LOCK TABLE __SCHEMA__.knowledge_publication_head,__SCHEMA__.knowledge_publication,
 __SCHEMA__.knowledge_publication_job,__SCHEMA__.knowledge_publication_run,
 __SCHEMA__.knowledge_publication_event IN ACCESS EXCLUSIVE MODE;
DO $canonical_transport$ BEGIN
 EXECUTE replace(''' + literal(payload, 'canonical_payload') + ''',chr(13)||chr(10),chr(10));
END $canonical_transport$;
COMMIT;
'''


(DB/'knowledge-publication-canonical-catalog.json').write_text(json.dumps(expected, ensure_ascii=False, indent=2)+'\n', encoding='utf8', newline='\n')
(DB/'knowledge-publication-canonical-functions.sql').write_text(functions(canonical, verifier), encoding='utf8', newline='\n')
for name, versions, target_body, target_verifier, after in [
    ('apply', ['old','new'], canonical, verifier, ['new']),
    ('rollback', ['old','new'], old_canonical, old_verifier, ['old'])]:
    sql = transport(check(versions, 'canonical_preflight') + functions(target_body, target_verifier)
                    + check(after, 'canonical_postcheck'))
    (DB/('knowledge-publication-canonical-'+name+'.sql')).write_text(sql, encoding='utf8', newline='\n')
(DB/'knowledge-publication-canonical-postcheck.sql').write_text(
    'BEGIN READ ONLY;\nSET LOCAL search_path=pg_catalog;\nSET LOCAL statement_timeout=\'10s\';\n'
    + 'DO $canonical_transport$ BEGIN EXECUTE replace('
    + literal(check(['new'], 'canonical_postcheck'), 'canonical_payload')
    + ',chr(13)||chr(10),chr(10)); END $canonical_transport$;\nCOMMIT;\n', encoding='utf8', newline='\n')
print('Generated canonical functions/catalog, explicit apply/rollback and read-only postcheck')
