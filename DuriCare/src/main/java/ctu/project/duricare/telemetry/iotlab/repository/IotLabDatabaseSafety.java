package ctu.project.duricare.telemetry.iotlab.repository;

import jakarta.persistence.EntityManagerFactory;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import ctu.project.duricare.telemetry.iotlab.exception.IotLabException;

/**
 * Fail closed after ddl-auto=update; do not assume Hibernate successfully installed uniqueness.
 */
@Component
public class IotLabDatabaseSafety implements InitializingBean {
    private final JdbcTemplate jdbc;
    private final String schemaName;

    public IotLabDatabaseSafety(EntityManagerFactory schema, JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        Object defaultSchema = schema.getProperties().get("hibernate.default_schema");
        String configured = defaultSchema == null ? "public" : defaultSchema.toString();
        if (!configured.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            throw new IotLabException("DATABASE_SCHEMA_INVALID");
        }
        this.schemaName = "\"" + configured + "\"";
    }

    @Override
    public void afterPropertiesSet() {
        Boolean present = jdbc.queryForObject("""
                select exists(select 1 from pg_constraint c
                  where c.conrelid=?::regclass and c.contype='u'
                  and c.convalidated and pg_get_constraintdef(c.oid)='UNIQUE (source, external_id)')
                """, Boolean.class, schemaName + ".sensor_reading");
        if (!Boolean.TRUE.equals(present)) {
            throw new IotLabException("SCHEMA_SOURCE_EXTERNAL_UNIQUENESS_MISSING");
        }
        // Same backend-only policy as ConversationDatabasePrivacy; DuriCare JWT is not Supabase Auth.
        for (String table : new String[]{"iotlab_stream_mapping", "iotlab_mapping_progress", "iotlab_run_log",
                "iotlab_health_notification_state"}) {
            jdbc.execute("""
                    DO $$ BEGIN
                      ALTER TABLE iotlab_stream_mapping ENABLE ROW LEVEL SECURITY;
                      REVOKE ALL ON iotlab_stream_mapping FROM PUBLIC;
                      IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'anon') THEN
                        REVOKE ALL ON iotlab_stream_mapping FROM anon;
                      END IF;
                      IF EXISTS (SELECT FROM pg_roles WHERE rolname = 'authenticated') THEN
                        REVOKE ALL ON iotlab_stream_mapping FROM authenticated;
                      END IF;
                    END $$;
                    """.replace("iotlab_stream_mapping", schemaName + "." + table));
        }
    }
}
