WITH objects AS (
 SELECT c.oid,c.relname,c.relowner,c.relacl,c.relkind,c.relrowsecurity,c.relforcerowsecurity
 FROM pg_catalog.pg_class c JOIN pg_catalog.pg_namespace n ON n.oid=c.relnamespace
 WHERE n.nspname='__SCHEMA__' AND c.relname IN
 ('wx_location_version','wx_job','wx_attempt','wx_capture','wx_value_revision','wx_capture_value','wx_evidence_receipt','wx_worker_slot','wx_evidence_use','wx_query_snapshot')
), functions AS (
 SELECT p.* FROM pg_catalog.pg_proc p JOIN pg_catalog.pg_namespace n ON n.oid=p.pronamespace
 WHERE n.nspname='__SCHEMA__' AND p.proname IN ('wx_farm_revision_guard','wx_fence_guard','wx_expire_query_snapshots')
), owner AS (SELECT relowner AS id FROM pg_catalog.pg_class WHERE oid=pg_catalog.to_regclass('__SCHEMA__.farm'))
SELECT pg_catalog.jsonb_build_object(
 'serverMajor',current_setting('server_version_num')::int/10000,
 'tables',(SELECT jsonb_agg(jsonb_build_array(relname,relkind,relrowsecurity,relforcerowsecurity,relowner=(SELECT id FROM owner)) ORDER BY relname) FROM objects),
 'columns',(SELECT jsonb_agg(jsonb_build_array(c.relname,a.attname,format_type(a.atttypid,a.atttypmod),a.attnotnull,replace(pg_get_expr(d.adbin,d.adrelid),'__SCHEMA__.','@WX@.')) ORDER BY c.relname,a.attnum)
 FROM pg_catalog.pg_class c JOIN pg_catalog.pg_namespace n ON n.oid=c.relnamespace JOIN pg_catalog.pg_attribute a ON a.attrelid=c.oid
 LEFT JOIN pg_catalog.pg_attrdef d ON d.adrelid=c.oid AND d.adnum=a.attnum
 WHERE n.nspname='__SCHEMA__' AND a.attnum>0 AND NOT a.attisdropped AND (c.oid IN (SELECT oid FROM objects) OR c.relname='farm' AND a.attname='weather_location_revision')),
 'constraints',(SELECT jsonb_agg(jsonb_build_array(o.relname,c.conname,c.contype,replace(pg_get_constraintdef(c.oid,true),'__SCHEMA__.','@WX@.'),c.convalidated,c.condeferrable,c.condeferred) ORDER BY o.relname,c.conname)
 FROM (SELECT oid,relname FROM objects UNION ALL SELECT oid,relname FROM pg_catalog.pg_class WHERE oid=pg_catalog.to_regclass('__SCHEMA__.farm')) o
 JOIN pg_catalog.pg_constraint c ON c.conrelid=o.oid
 WHERE o.relname<>'farm' OR c.conkey && ARRAY(SELECT attnum FROM pg_catalog.pg_attribute WHERE attrelid=o.oid AND attname='weather_location_revision')),
 'indexes',(SELECT jsonb_agg(jsonb_build_array(o.relname,replace(pg_get_indexdef(i.indexrelid),'__SCHEMA__.','@WX@.'),i.indisvalid,i.indisready) ORDER BY o.relname,cl.relname)
 FROM objects o JOIN pg_catalog.pg_index i ON i.indrelid=o.oid JOIN pg_catalog.pg_class cl ON cl.oid=i.indexrelid),
 'triggers',(SELECT jsonb_agg(jsonb_build_array(c.relname,t.tgname,replace(pg_get_triggerdef(t.oid,true),'__SCHEMA__.','@WX@.'),t.tgenabled) ORDER BY c.relname,t.tgname)
 FROM pg_catalog.pg_trigger t JOIN pg_catalog.pg_class c ON c.oid=t.tgrelid JOIN pg_catalog.pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname='__SCHEMA__' AND (c.oid IN (SELECT oid FROM objects) OR c.relname='farm' AND t.tgname='wx_farm_revision_guard') AND NOT t.tgisinternal),
 'functions',(SELECT jsonb_agg(jsonb_build_array(p.proname,pg_get_function_identity_arguments(p.oid),pg_get_function_result(p.oid),l.lanname,p.prosecdef,p.provolatile,p.proisstrict,p.proparallel,p.proconfig,replace(replace(p.prosrc,E'\r\n',E'\n'),'__SCHEMA__.','@WX@.'),p.proowner=(SELECT id FROM owner)) ORDER BY p.proname)
 FROM functions p JOIN pg_catalog.pg_language l ON l.oid=p.prolang),
 'tableAcl',(SELECT jsonb_agg(jsonb_build_array(x.relname,x.grantee,x.privilege_type,x.is_grantable) ORDER BY x.relname,x.grantee,x.privilege_type) FROM
 (SELECT o.relname,CASE WHEN a.grantee=o.relowner THEN 'OWNER' WHEN a.grantee=(SELECT oid FROM pg_catalog.pg_roles WHERE rolname=current_user) THEN 'RUNTIME' WHEN a.grantee=0 THEN 'PUBLIC' ELSE pg_get_userbyid(a.grantee) END grantee,a.privilege_type,a.is_grantable
 FROM objects o CROSS JOIN LATERAL pg_catalog.aclexplode(coalesce(o.relacl,pg_catalog.acldefault('r',o.relowner))) a) x),
 'columnAcl',(SELECT jsonb_agg(jsonb_build_array(x.relname,x.attname,x.grantee,x.privilege_type,x.is_grantable) ORDER BY x.relname,x.attname,x.grantee,x.privilege_type) FROM
 (SELECT o.relname,col.attname,CASE WHEN acl.grantee=o.relowner THEN 'OWNER' WHEN acl.grantee=(SELECT oid FROM pg_catalog.pg_roles WHERE rolname=current_user) THEN 'RUNTIME' WHEN acl.grantee=0 THEN 'PUBLIC' ELSE pg_get_userbyid(acl.grantee) END grantee,acl.privilege_type,acl.is_grantable
 FROM objects o JOIN pg_catalog.pg_attribute col ON col.attrelid=o.oid CROSS JOIN LATERAL pg_catalog.aclexplode(col.attacl) acl WHERE col.attnum>0) x),
 'functionAcl',(SELECT jsonb_agg(jsonb_build_array(x.proname,x.grantee,x.privilege_type,x.is_grantable) ORDER BY x.proname,x.grantee,x.privilege_type) FROM
 (SELECT p.proname,CASE WHEN acl.grantee=p.proowner THEN 'OWNER' WHEN acl.grantee=(SELECT oid FROM pg_catalog.pg_roles WHERE rolname=current_user) THEN 'RUNTIME' WHEN acl.grantee=0 THEN 'PUBLIC' ELSE pg_get_userbyid(acl.grantee) END grantee,acl.privilege_type,acl.is_grantable
 FROM functions p CROSS JOIN LATERAL pg_catalog.aclexplode(coalesce(p.proacl,pg_catalog.acldefault('f',p.proowner))) acl) x),
 'policies',(SELECT count(*) FROM objects o JOIN pg_catalog.pg_policy p ON p.polrelid=o.oid)
 )::text;
