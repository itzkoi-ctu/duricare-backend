package ctu.project.duricare.telemetry.iotlab.repository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.persistence.EntityManagerFactory;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import ctu.project.duricare.telemetry.iotlab.exception.IotLabException;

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
        if (!schema.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            throw new IotLabException("DATABASE_SCHEMA_INVALID");
        }
    }

    @Override
    public void afterPropertiesSet() {
        String sql;
        try (var resource = getClass().getResourceAsStream("/db/soil-sensor-types.sql")) {
            if (resource == null) {
                throw new IllegalStateException("Soil sensor compatibility SQL missing");
            }
            sql = new String(resource.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot load soil sensor compatibility SQL", failure);
        }
        jdbc.execute(sql.replace("__SCHEMA__", schema));
    }
}
