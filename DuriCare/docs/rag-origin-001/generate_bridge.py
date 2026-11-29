from pathlib import Path
import re

root=Path(__file__).resolve().parents[2]
db=root/'src/main/resources/db'
parts=[]
for file,tag,name,args in [('knowledge-phase1b1.sql','catalog_body','korg_schema_problem','mode text'),('knowledge-gov002.sql','kg2_body','korg2_schema_problem','')]:
    source=(db/file).read_text(encoding='utf-8')
    match=re.search(re.escape('$'+tag+'$')+'(.*?)'+re.escape('$'+tag+'$'),source,re.S)
    assert match,file
    body=match.group(1)
    if name=='korg_schema_problem':
        old="t.tgrelid=relation AND NOT t.tgisinternal\n            AND NOT EXISTS"
        new="t.tgrelid=relation AND NOT t.tgisinternal\n            AND NOT (tbl='knowledge_source_revision' AND t.tgname='korg_revision_required')\n            AND NOT EXISTS"
    else:
        old="g.tgrelid=t AND NOT g.tgisinternal AND NOT EXISTS"
        new="g.tgrelid=t AND NOT g.tgisinternal AND NOT (tab='knowledge_review_decision' AND g.tgname='korg_decision_required') AND NOT EXISTS"
    assert old in body,file
    body=body.replace(old,new,1)
    if name=='korg2_schema_problem':
        old="c.conrelid=t AND NOT EXISTS"
        assert old in body
        body=body.replace(old,"c.conrelid=t AND NOT (tab='knowledge_review_decision' AND c.conname='korg_decision_required' AND c.contype='t') AND NOT EXISTS",1)
    parts.append(f'CREATE FUNCTION __SCHEMA__.{name}({args}) RETURNS text LANGUAGE plpgsql SET search_path=pg_catalog AS $origin_bridge${body}$origin_bridge$;\nREVOKE ALL ON FUNCTION __SCHEMA__.{name}({"text" if args else ""}) FROM PUBLIC;\n')
parts.append("""DO $origin_verifier_privacy$
DECLARE f text; role_name text;
BEGIN
 FOREACH f IN ARRAY ARRAY['korg_schema_problem(text)','korg2_schema_problem()'] LOOP
  EXECUTE 'REVOKE ALL ON FUNCTION __SCHEMA__.'||f||' FROM PUBLIC';
  FOR role_name IN
   SELECT DISTINCT r.rolname FROM pg_proc p
   CROSS JOIN LATERAL aclexplode(coalesce(p.proacl,acldefault('f',p.proowner))) a
   JOIN pg_roles r ON r.oid=a.grantee
   WHERE p.oid=to_regprocedure('__SCHEMA__.'||f) AND a.grantee<>p.proowner
  LOOP EXECUTE 'REVOKE ALL ON FUNCTION __SCHEMA__.'||f||' FROM '||quote_ident(role_name); END LOOP;
 END LOOP;
END $origin_verifier_privacy$;
""")
(db/'knowledge-origin-verifiers.sql').write_bytes(('BEGIN;\n'+''.join(parts)+'COMMIT;\n').encode('utf-8'))
catalog=(db/'knowledge-import-catalog-readonly.sql').read_text(encoding='utf-8')
catalog=catalog.replace("'knowledge_import_session','knowledge_import_document','knowledge_import_revision_snapshot'",
                        "'knowledge_revision_origin','knowledge_decision_origin','knowledge_publication_origin','knowledge_origin_legacy_publication'")
catalog=catalog.replace("'ki_append_only','ki_session_guard','ki_document_guard','ki_snapshot_guard'",
                        "'korg_public_hash','korg_guard','korg_required','korg_schema_problem','korg2_schema_problem'")
catalog=catalog.replace('@@KI_SCHEMA@@','@@ORIGIN_SCHEMA@@').strip().removesuffix(';')
# Keep qualified-name normalization from the import catalog. Body hashes are
# exact, schema-bound digests of packaged SQL (OriginCatalogBridge), never text substitutions.
old_body = "'bodyMd5',md5(replace(replace(p.prosrc,chr(13)||chr(10),chr(10)),'__SCHEMA__.','@@ORIGIN_SCHEMA@@.'))"
assert old_body in catalog
catalog=catalog.replace(old_body,"'bodyMd5',md5(replace(p.prosrc,chr(13)||chr(10),chr(10)))")
guards="""SELECT jsonb_agg(jsonb_build_array(c.relname,t.tgname,replace(pg_get_triggerdef(t.oid),'__SCHEMA__.','@@ORIGIN_SCHEMA@@.'),t.tgenabled) ORDER BY c.relname,t.tgname)
FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace
WHERE n.nspname='__SCHEMA__' AND c.relname IN ('knowledge_source_revision','knowledge_review_decision','knowledge_publication')
AND t.tgname LIKE 'korg_%' AND NOT t.tgisinternal"""
constraints="""SELECT jsonb_agg(jsonb_build_array(c.relname,k.conname,k.contype,replace(pg_get_constraintdef(k.oid),'__SCHEMA__.','@@ORIGIN_SCHEMA@@.'),k.convalidated) ORDER BY c.relname,k.conname)
FROM pg_constraint k JOIN pg_class c ON c.oid=k.conrelid JOIN pg_namespace n ON n.oid=c.relnamespace
WHERE n.nspname='__SCHEMA__' AND c.relname IN ('knowledge_source_revision','knowledge_review_decision','knowledge_publication') AND k.conname LIKE 'korg_%'"""
(db/'knowledge-origin-catalog-readonly.sql').write_bytes(("SELECT jsonb_build_object('companions',q.value,'baseGuards',("+guards+"),'baseConstraints',("+constraints+")) FROM ("+catalog+") q(value);\n").encode('utf-8'))
print('Generated origin verifier bridge without modifying legacy functions')
