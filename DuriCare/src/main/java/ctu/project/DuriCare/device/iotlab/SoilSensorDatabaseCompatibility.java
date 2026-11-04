package ctu.project.DuriCare.device.iotlab;

import jakarta.persistence.EntityManagerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Hibernate update does not reliably expand existing STRING-enum CHECK constraints.
 */
@Component
public class SoilSensorDatabaseCompatibility implements InitializingBean {
    private final JdbcTemplate jdbc;
    private final String schema;

    public SoilSensorDatabaseCompatibility(EntityManagerFactory initializedSchema, JdbcTemplate jdbc) {
        this.jdbc = jdbc;
        schema = initializedSchema.getProperties().getOrDefault("hibernate.default_schema", "public").toString();
        if (!schema.matches("[A-Za-z_][A-Za-z0-9_]*")) throw new IotLabException("DATABASE_SCHEMA_INVALID");
    }

    @Override
    public void afterPropertiesSet() {
        String sql;
        try (var resource = getClass().getResourceAsStream("/db/soil-sensor-types.sql")) {
            if (resource == null) throw new IllegalStateException("Soil sensor compatibility SQL missing");
            sql = new String(resource.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Cannot load soil sensor compatibility SQL", failure);
        }
        jdbc.execute(sql.replace("__SCHEMA__", schema));
    }
}
