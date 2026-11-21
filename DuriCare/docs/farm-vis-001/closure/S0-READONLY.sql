-- Operator-approved TEST inventory only. No verifier functions, DDL or data repair.
BEGIN READ ONLY;
SET LOCAL statement_timeout='5s';
SET LOCAL lock_timeout='1s';
SELECT jsonb_build_object(
 'database',current_database(),'schema','public','readOnly',current_setting('transaction_read_only'),
 'layoutVersion',(SELECT version::text FROM public.farm_visual_layout WHERE farm_id=4),
 'layoutReceiptCount',(SELECT count(*) FROM public.farm_visual_layout_operation WHERE farm_id=4),
 'layoutItems',(SELECT items FROM public.farm_visual_layout WHERE farm_id=4),
 'registryCounts',jsonb_build_object('providers',(SELECT count(*) FROM public.source_provider),
   'nodes',(SELECT count(*) FROM public.source_node),'streams',(SELECT count(*) FROM public.source_stream),
   'assignments',(SELECT count(*) FROM public.source_assignment)),
 'mappingCount',(SELECT count(*) FROM public.iotlab_stream_mapping),
 'boundMappings',(SELECT count(*) FROM public.iotlab_stream_mapping WHERE source_stream_id IS NOT NULL),
 'mappingFingerprintMd5',(SELECT md5(coalesce(jsonb_agg(to_jsonb(m) ORDER BY m.id)::text,'[]')) FROM public.iotlab_stream_mapping m),
 'progressFingerprintMd5',(SELECT md5(coalesce(jsonb_agg(to_jsonb(p) ORDER BY p.mapping_id)::text,'[]')) FROM public.iotlab_mapping_progress p),
 'fixtureZoneIds',(SELECT coalesce(jsonb_agg(id),'[]') FROM public.zone WHERE farm_id=4 AND code='TEST-FVC-20261121-8F4A'),
 'fixtureReadings',(SELECT count(*) FROM public.sensor_reading r JOIN public.sensor s ON s.id=r.sensor_id
   JOIN public.zone z ON z.id=s.zone_id WHERE z.farm_id=4 AND z.code='TEST-FVC-20261121-8F4A'),
 'fixtureAssignments',(SELECT coalesce(jsonb_agg(jsonb_build_object('id',a.id,'streamId',a.source_stream_id,
   'version',a.version,'farmId',a.farm_id,'zoneId',a.zone_id,'sensorId',a.sensor_id,'closed',a.effective_to IS NOT NULL)), '[]')
   FROM public.source_assignment a JOIN public.source_stream s ON s.id=a.source_stream_id
   JOIN public.source_provider p ON p.id=s.provider_id WHERE p.code='TEST-FVC-20261121-8F4A'),
 'fixtureBinding',(SELECT coalesce(bool_and(p.config_ref='test-fvc-20261121-8f4a' AND p.adapter_kind='MQTT'),true)
   FROM public.source_provider p WHERE p.code='TEST-FVC-20261121-8F4A'),
 'legacyUnique',(SELECT count(*) FROM pg_constraint WHERE conrelid='public.sensor_reading'::regclass AND contype='u'
   AND convalidated AND pg_get_constraintdef(oid)='UNIQUE (source, external_id)')
) AS closure_inventory;
ROLLBACK;
