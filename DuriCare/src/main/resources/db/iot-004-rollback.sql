-- REVIEW ONLY. Non-destructive return to legacy uniqueness, only when representable.
-- Retains all registry, metadata, evidence, readings and progress. Stop all writers first.
BEGIN;
SET LOCAL search_path TO "__SCHEMA__",pg_catalog;
SELECT pg_advisory_xact_lock(hashtextextended(current_schema() || ':IOT-004',0));
DO $$ BEGIN
 IF current_setting('duricare.iot004_rollback_approved',true) IS DISTINCT FROM 'approved' THEN RAISE EXCEPTION 'IOT004_ROLLBACK_APPROVAL_REQUIRED'; END IF;
 LOCK TABLE sensor_reading,iotlab_stream_mapping IN ACCESS EXCLUSIVE MODE;
 IF EXISTS(SELECT 1 FROM sensor_reading WHERE source IS NOT NULL AND external_id IS NOT NULL GROUP BY source,external_id HAVING count(*)>1)
    OR EXISTS(SELECT 1 FROM iotlab_stream_mapping WHERE stream_id IS NOT NULL GROUP BY stream_id HAVING count(*)>1) THEN
  RAISE EXCEPTION 'IOT004_ROLLBACK_UNREPRESENTABLE_NO_DATA_CHANGED';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='sensor_reading'::regclass AND contype='u' AND pg_get_constraintdef(oid)='UNIQUE (source, external_id)') THEN
  ALTER TABLE sensor_reading ADD CONSTRAINT uk_sensor_reading_source_external UNIQUE(source,external_id);
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='iotlab_stream_mapping'::regclass AND contype='u' AND pg_get_constraintdef(oid)='UNIQUE (stream_id)') THEN
  ALTER TABLE iotlab_stream_mapping ADD CONSTRAINT uq_iotlab_legacy_stream UNIQUE(stream_id);
 END IF;
END $$;
DROP TRIGGER IF EXISTS source_scoped_insert_guard ON sensor_reading;
COMMIT;
