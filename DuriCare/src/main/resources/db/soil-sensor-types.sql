-- Atomic, schema-qualified, repeatable extension of Hibernate's existing enum checks.
-- __SCHEMA__ is replaced only with a validated SQL identifier by the startup component.
-- Does not delete readings, alter grants, create test schemas or change search_path.
DO $$
DECLARE
    item record;
    old_check record;
    qualified_table text;
    allowed text := '''TEMPERATURE'',''HUMIDITY'',''SOIL_MOISTURE'',''SOIL_PH'',''SOIL_EC'',''SOIL_N'',''SOIL_P'',''SOIL_K'',''BATTERY_VOLTAGE''';
BEGIN
    FOR item IN SELECT * FROM (VALUES ('sensor','type'), ('iotlab_stream_mapping','sensor_type')) AS t(tbl,col)
    LOOP
        qualified_table := format('%I.%I', '__SCHEMA__', item.tbl);
        FOR old_check IN
            SELECT c.conname, pg_get_constraintdef(c.oid) AS definition
            FROM pg_constraint c
            WHERE c.conrelid = qualified_table::regclass AND c.contype = 'c'
              AND c.conkey = ARRAY[(SELECT attnum FROM pg_attribute WHERE attrelid = c.conrelid AND attname = item.col)]
              AND pg_get_constraintdef(c.oid) LIKE '%TEMPERATURE%'
              AND pg_get_constraintdef(c.oid) LIKE '%HUMIDITY%'
              AND pg_get_constraintdef(c.oid) LIKE '%SOIL_MOISTURE%'
        LOOP
            IF old_check.definition NOT LIKE '%SOIL_PH%' OR old_check.definition NOT LIKE '%SOIL_EC%'
                OR old_check.definition NOT LIKE '%SOIL_N%' OR old_check.definition NOT LIKE '%SOIL_P%'
                OR old_check.definition NOT LIKE '%SOIL_K%' OR old_check.definition NOT LIKE '%BATTERY_VOLTAGE%' THEN
                EXECUTE format('ALTER TABLE %s DROP CONSTRAINT %I', qualified_table, old_check.conname);
                EXECUTE format('ALTER TABLE %s ADD CONSTRAINT %I CHECK (%I IN (%s))',
                    qualified_table, old_check.conname, item.col, allowed);
            END IF;
        END LOOP;
    END LOOP;
END $$;
