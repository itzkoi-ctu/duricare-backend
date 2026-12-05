package ctu.project.duricare.telemetry.iotlab.sample.repository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import ctu.project.duricare.telemetry.iotlab.sample.exception.SampleFailure;
import ctu.project.duricare.telemetry.iotlab.sample.service.SampleCodec;
import ctu.project.duricare.telemetry.source.repository.SourceSchemaCheck;

/** Compiled exact catalog, not a mutable database marker or SECURITY DEFINER verifier. */
@Component
public final class SampleCatalog {
    private final String app, query, expected;
    public SampleCatalog(SourceSchemaCheck source) {
        app = source.schema();
        try {
            query = new String(new ClassPathResource("db/iotlab-sample-catalog-query.sql").getContentAsByteArray(),
                    StandardCharsets.UTF_8);
            expected = new String(new ClassPathResource("db/iotlab-sample-catalog.json").getContentAsByteArray(),
                    StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("ITS_CATALOG_RESOURCE_MISSING");
        }
    }
    public String snapshot(JdbcTemplate jdbc) {
        String path = jdbc.queryForObject("SHOW search_path", String.class);
        jdbc.queryForObject("SELECT set_config('search_path','pg_catalog',true)", String.class);
        try {
            return jdbc.queryForObject(query.replace("__APP_SCHEMA__", app), String.class).replace(app + ".",
                    "__APP_SCHEMA__.");
        } finally {
            jdbc.queryForObject("SELECT set_config('search_path',?,true)", String.class, path);
        }
    }
    public void requireReady(JdbcTemplate jdbc) {
        try {
            if (!SampleCodec.readTree(expected).equals(SampleCodec.readTree(snapshot(jdbc)))) {
                throw new SampleFailure(503, "ITS_SCHEMA_NOT_READY");
            }
        } catch (DataAccessException e) {
            throw new SampleFailure(503, "ITS_SCHEMA_NOT_READY");
        }
    }
}
