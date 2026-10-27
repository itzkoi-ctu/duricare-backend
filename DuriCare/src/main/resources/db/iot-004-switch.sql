-- REVIEW ONLY. Never an application startup migration. Pause all writers and approve exact target/image first.
-- This expansion image intentionally retains legacy Hibernate uniqueness; it is NOT a scoped production image.
-- A reviewed image with explicit SQL-owned uniqueness is a prerequisite, independently of these assertions.
BEGIN;
SET LOCAL search_path TO "__SCHEMA__",pg_catalog;
SELECT pg_advisory_xact_lock(hashtextextended(current_schema() || ':IOT-004',0));
DO $$ DECLARE c record; BEGIN
 IF current_setting('duricare.iot004_switch_approved',true) IS DISTINCT FROM 'approved'
    OR current_setting('duricare.iot004_compatible_image',true) IS DISTINCT FROM 'explicit-sql-identity-v1' THEN
   RAISE EXCEPTION 'IOT004_SWITCH_APPROVAL_AND_COMPATIBLE_IMAGE_REQUIRED';
 END IF;
 LOCK TABLE sensor_reading,iotlab_stream_mapping IN ACCESS EXCLUSIVE MODE;
 IF NOT EXISTS(SELECT 1 FROM pg_trigger WHERE tgrelid='sensor_reading'::regclass AND tgname='source_reading_guard' AND tgenabled='O') THEN RAISE EXCEPTION 'IOT004_EXPANSION_REQUIRED'; END IF;
 IF EXISTS(SELECT 1 FROM iotlab_stream_mapping WHERE enabled AND (provider_id IS NULL OR source_stream_id IS NULL)) THEN RAISE EXCEPTION 'IOT004_UNBOUND_ACTIVE_MAPPING'; END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_index WHERE indexrelid=to_regclass('uq_reading_stream_external') AND indisunique AND indisvalid)
    OR NOT EXISTS(SELECT 1 FROM pg_index WHERE indexrelid=to_regclass('uq_reading_stream_receipt') AND indisunique AND indisvalid) THEN RAISE EXCEPTION 'IOT004_SCOPED_INDEX_REQUIRED'; END IF;
 FOR c IN SELECT conname FROM pg_constraint WHERE conrelid='sensor_reading'::regclass AND contype='u' AND pg_get_constraintdef(oid)='UNIQUE (source, external_id)' LOOP
  EXECUTE format('ALTER TABLE sensor_reading DROP CONSTRAINT %I',c.conname);
 END LOOP;
 FOR c IN SELECT conname FROM pg_constraint WHERE conrelid='iotlab_stream_mapping'::regclass AND contype='u' AND pg_get_constraintdef(oid)='UNIQUE (stream_id)' LOOP
  EXECUTE format('ALTER TABLE iotlab_stream_mapping DROP CONSTRAINT %I',c.conname);
 END LOOP;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='iotlab_stream_mapping'::regclass AND conname='uq_iotlab_provider_stream') THEN
  ALTER TABLE iotlab_stream_mapping ADD CONSTRAINT uq_iotlab_provider_stream UNIQUE(provider_id,stream_id);
 END IF;
END $$;
CREATE UNIQUE INDEX IF NOT EXISTS uq_reading_legacy_external ON sensor_reading(source,external_id) WHERE source_stream_id IS NULL;
CREATE OR REPLACE FUNCTION source_scoped_insert_guard() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
 IF NEW.identity_version<>1 THEN RAISE EXCEPTION 'SOURCE_LEGACY_WRITER_FORBIDDEN'; END IF;
 RETURN NEW;
END $$;
CREATE OR REPLACE TRIGGER source_scoped_insert_guard BEFORE INSERT ON sensor_reading FOR EACH ROW EXECUTE FUNCTION source_scoped_insert_guard();
COMMIT;
