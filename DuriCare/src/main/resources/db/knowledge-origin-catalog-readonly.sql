SELECT jsonb_build_object('companions',q.value,'baseGuards',(SELECT jsonb_agg(jsonb_build_array(c.relname,t.tgname,replace(pg_get_triggerdef(t.oid),'__SCHEMA__.','@@ORIGIN_SCHEMA@@.'),t.tgenabled) ORDER BY c.relname,t.tgname)
FROM pg_trigger t JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace
WHERE n.nspname='__SCHEMA__' AND c.relname IN ('knowledge_source_revision','knowledge_review_decision','knowledge_publication')
AND t.tgname LIKE 'korg_%' AND NOT t.tgisinternal),'baseConstraints',(SELECT jsonb_agg(jsonb_build_array(c.relname,k.conname,k.contype,replace(pg_get_constraintdef(k.oid),'__SCHEMA__.','@@ORIGIN_SCHEMA@@.'),k.convalidated) ORDER BY c.relname,k.conname)
FROM pg_constraint k JOIN pg_class c ON c.oid=k.conrelid JOIN pg_namespace n ON n.oid=c.relnamespace
WHERE n.nspname='__SCHEMA__' AND c.relname IN ('knowledge_source_revision','knowledge_review_decision','knowledge_publication') AND k.conname LIKE 'korg_%')) FROM (SELECT jsonb_build_object(
 'tables', (SELECT jsonb_agg(jsonb_build_object(
  'name',c.relname,'kind',c.relkind,'rls',c.relrowsecurity,'forceRls',c.relforcerowsecurity,
  'ownerMatchesBaseline',c.relowner=(SELECT relowner FROM pg_class WHERE oid=to_regclass('__SCHEMA__.knowledge_source')),
  'privateAcl',NOT EXISTS(SELECT FROM aclexplode(coalesce(c.relacl,acldefault('r',c.relowner))) a WHERE a.grantee<>c.relowner),
  'policyCount',(SELECT count(*) FROM pg_policy p WHERE p.polrelid=c.oid),
  'internalTriggersEnabled',NOT EXISTS(SELECT FROM pg_trigger t WHERE t.tgrelid=c.oid AND t.tgisinternal AND t.tgenabled<>'O'),
  'columns',(SELECT jsonb_agg(jsonb_build_object('name',a.attname,'type',format_type(a.atttypid,a.atttypmod),'notNull',a.attnotnull,
    'identity',a.attidentity,'generated',a.attgenerated,'default',pg_get_expr(d.adbin,d.adrelid)) ORDER BY a.attnum)
    FROM pg_attribute a LEFT JOIN pg_attrdef d ON d.adrelid=a.attrelid AND d.adnum=a.attnum WHERE a.attrelid=c.oid AND a.attnum>0 AND NOT a.attisdropped),
  'constraints',(SELECT jsonb_agg(jsonb_build_object('name',k.conname,'type',k.contype,'definition',replace(pg_get_constraintdef(k.oid),'__SCHEMA__','@@ORIGIN_SCHEMA@@'),
    'validated',k.convalidated,'deferrable',k.condeferrable,'deferred',k.condeferred,'noInherit',k.connoinherit) ORDER BY k.conname) FROM pg_constraint k WHERE k.conrelid=c.oid),
  'indexes',(SELECT jsonb_agg(jsonb_build_object('name',idx.relname,'definition',replace(pg_get_indexdef(i.indexrelid),'__SCHEMA__','@@ORIGIN_SCHEMA@@'),
    'valid',i.indisvalid,'ready',i.indisready,'live',i.indislive,'unique',i.indisunique,'primary',i.indisprimary,'exclusion',i.indisexclusion) ORDER BY idx.relname)
    FROM pg_index i JOIN pg_class idx ON idx.oid=i.indexrelid WHERE i.indrelid=c.oid),
  'triggers',(SELECT jsonb_agg(jsonb_build_object('name',t.tgname,'type',t.tgtype,'enabled',t.tgenabled,
    'definition',replace(pg_get_triggerdef(t.oid),'__SCHEMA__','@@ORIGIN_SCHEMA@@'),'function',p.proname,'sameNamespace',p.pronamespace=c.relnamespace)
    ORDER BY t.tgname) FROM pg_trigger t JOIN pg_proc p ON p.oid=t.tgfoid WHERE t.tgrelid=c.oid AND NOT t.tgisinternal)
 ) ORDER BY c.relname) FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__'
 AND c.relname IN ('knowledge_revision_origin','knowledge_decision_origin','knowledge_publication_origin','knowledge_origin_legacy_publication')),
 'functions',(SELECT jsonb_agg(jsonb_build_object('name',p.proname,'arguments',pg_get_function_identity_arguments(p.oid),'kind',p.prokind,
  'returns',format_type(p.prorettype,NULL),'securityDefiner',p.prosecdef,'strict',p.proisstrict,'set',p.proretset,'leakproof',p.proleakproof,
  'volatility',p.provolatile,'parallel',p.proparallel,'language',l.lanname,'config',to_jsonb(p.proconfig),
  'ownerMatchesBaseline',p.proowner=(SELECT relowner FROM pg_class WHERE oid=to_regclass('__SCHEMA__.knowledge_source')),
  'privateAcl',NOT EXISTS(SELECT FROM aclexplode(coalesce(p.proacl,acldefault('f',p.proowner))) a WHERE a.grantee<>p.proowner),
  'bodyMd5',md5(replace(replace(p.prosrc,chr(13)||chr(10),chr(10)),'__SCHEMA__','@@ORIGIN_SCHEMA@@'))
 ) ORDER BY p.proname,p.oid) FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace JOIN pg_language l ON l.oid=p.prolang
 WHERE n.nspname='__SCHEMA__' AND p.proname IN ('korg_public_hash','korg_guard','korg_required','korg_schema_problem','korg2_schema_problem'))
)) q(value);
