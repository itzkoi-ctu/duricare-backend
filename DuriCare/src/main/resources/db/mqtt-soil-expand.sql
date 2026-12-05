-- MQTT-SOIL-001: explicit additive expansion, never application auto-initialization.
-- Render/set the inventoried app schema as search_path before execution. No role/grant changes.
BEGIN;
SET LOCAL lock_timeout='2s';
SET LOCAL statement_timeout='30s';
SELECT set_config('search_path',quote_ident(current_schema())||',pg_catalog',true);
SELECT pg_advisory_xact_lock(hashtextextended(current_schema() || ':MQTT-SOIL-001',0));
DO $$ BEGIN
 IF current_setting('duricare.mqtt_soil_expansion',true) IS DISTINCT FROM 'EXPLICITLY_APPROVED' THEN
  RAISE EXCEPTION 'MS_EXPLICIT_EXPANSION_APPROVAL_REQUIRED';
 END IF;
 IF NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='sensor'::regclass
   AND conname='uq_sensor_zone_type' AND convalidated AND pg_get_constraintdef(oid)='UNIQUE (zone_id, type)')
 OR NOT EXISTS(SELECT 1 FROM pg_constraint WHERE conrelid='sensor_reading'::regclass
   AND conname='uk_sensor_reading_source_external' AND convalidated
   AND pg_get_constraintdef(oid)='UNIQUE (source, external_id)') THEN
  RAISE EXCEPTION 'MS_BASE_SCHEMA_NOT_READY';
 END IF;
 IF EXISTS(WITH expected(name,body_hash) AS (VALUES ('source_registry_guard','5f5e7ad5d3d94afbe04677daa692e77a'),('iotlab_source_mapping_guard','d13a1f693ea4e0e03aa31411b45cb0ac'),('source_identity_immutable','eb19c8b6440203e141398af5e7bac1ed'),('source_stream_guard','8a4d2be6e78e64ef9063e88b952e0990'),('source_assignment_guard','2a3d33ffae936e251f91748918c0f90f'),('source_reading_guard','8be45256f19b3048d759658a79ee2bfe'),('source_location_guard','fc5cae7e66525659a371ecbfa4b039b3'),('source_assignment_guard','21b1e742f8127d7053762c6c174451f1'))
  SELECT 1 FROM (SELECT DISTINCT name FROM expected) required WHERE NOT EXISTS(
   SELECT 1 FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace JOIN expected e ON e.name=p.proname
   AND md5(replace(p.prosrc,chr(13)||chr(10),chr(10)))=e.body_hash
   WHERE n.nspname=current_schema() AND p.proname=required.name AND p.pronargs=0
   AND p.prorettype='trigger'::regtype AND NOT p.prosecdef)) THEN
  RAISE EXCEPTION 'MS_BASE_FUNCTION_DRIFT';
 END IF;
END $$;
ALTER TABLE source_stream ADD COLUMN data_basis varchar(32) NOT NULL DEFAULT 'UNSPECIFIED';
ALTER TABLE source_stream ADD CONSTRAINT ms_stream_basis_ck
 CHECK(data_basis IN ('UNSPECIFIED','SYNTHETIC_TEST','UNVERIFIED_TELEMETRY'));
ALTER TABLE sensor_reading ADD COLUMN data_basis varchar(32) NOT NULL DEFAULT 'UNSPECIFIED';
ALTER TABLE sensor_reading ADD CONSTRAINT ms_reading_basis_ck
 CHECK(data_basis IN ('UNSPECIFIED','SYNTHETIC_TEST','UNVERIFIED_TELEMETRY'));

CREATE FUNCTION ms_stream_basis_guard() RETURNS trigger LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
BEGIN
 IF TG_OP='UPDATE' AND NEW.data_basis IS DISTINCT FROM OLD.data_basis THEN
  RAISE EXCEPTION 'MS_STREAM_BASIS_IMMUTABLE';
 END IF;
 IF NEW.data_basis<>'UNSPECIFIED' AND (NEW.node_id IS NOT NULL OR NOT EXISTS(
  SELECT 1 FROM source_provider WHERE id=NEW.provider_id AND adapter_kind='MQTT' AND config_ref='legacy-mqtt')) THEN
  RAISE EXCEPTION 'MS_STREAM_BASIS_INVALID';
 END IF;
 RETURN NEW;
END $$;
CREATE FUNCTION ms_reading_basis_guard() RETURNS trigger LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
BEGIN
 IF NEW.data_basis<>'UNSPECIFIED' THEN
  IF NEW.identity_version<>1 THEN RAISE EXCEPTION 'MS_READING_BASIS_INVALID'; END IF;
  PERFORM 1 FROM source_stream WHERE id=NEW.source_stream_id FOR UPDATE;
  PERFORM 1 FROM source_provider WHERE id=(SELECT provider_id FROM source_stream WHERE id=NEW.source_stream_id) FOR SHARE;
  IF NOT EXISTS(SELECT 1 FROM source_stream st JOIN source_provider p ON p.id=st.provider_id
   JOIN source_assignment a ON a.id=NEW.source_assignment_id
   JOIN sensor se ON se.id=NEW.sensor_id JOIN zone z ON z.id=se.zone_id
   WHERE st.id=NEW.source_stream_id AND st.node_id IS NULL AND st.retired_at IS NULL
   AND p.retired_at IS NULL AND p.adapter_kind='MQTT' AND p.config_ref='legacy-mqtt'
   AND st.data_basis=NEW.data_basis AND st.external_namespace='TOPIC:'||a.mqtt_topic
   AND st.sensor_type=se.type AND a.sensor_id=se.id AND a.source_stream_id=st.id
   AND a.zone_id=z.id AND a.farm_id=z.farm_id AND a.effective_to IS NULL
   AND a.expected_unit IS NOT DISTINCT FROM se.unit AND NEW.observed_unit IS NOT DISTINCT FROM se.unit) THEN
   RAISE EXCEPTION 'MS_READING_BASIS_INVALID';
  END IF;
 END IF;
 RETURN NEW;
END $$;
CREATE FUNCTION ms_sensor_unit_guard() RETURNS trigger LANGUAGE plpgsql SET search_path FROM CURRENT AS $$
BEGIN
 IF NEW.unit IS DISTINCT FROM OLD.unit THEN RAISE EXCEPTION 'MS_SENSOR_UNIT_IMMUTABLE'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER ms_stream_basis_guard BEFORE INSERT OR UPDATE ON source_stream FOR EACH ROW EXECUTE FUNCTION ms_stream_basis_guard();
CREATE TRIGGER ms_reading_basis_guard BEFORE INSERT ON sensor_reading FOR EACH ROW EXECUTE FUNCTION ms_reading_basis_guard();
CREATE TRIGGER ms_sensor_unit_guard BEFORE UPDATE ON sensor FOR EACH ROW EXECUTE FUNCTION ms_sensor_unit_guard();
DO $$ BEGIN
 IF (SELECT count(*) FROM information_schema.columns WHERE table_schema=current_schema()
 AND table_name IN ('source_stream','sensor_reading') AND column_name='data_basis' AND is_nullable='NO'
 AND data_type='character varying' AND character_maximum_length=32)<>2 THEN
  RAISE EXCEPTION 'MS_EXPANSION_POSTCHECK_FAILED';
 END IF;
END $$;
COMMIT;
