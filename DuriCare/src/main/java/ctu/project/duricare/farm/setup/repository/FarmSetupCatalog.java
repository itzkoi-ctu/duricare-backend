package ctu.project.duricare.farm.setup.repository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import ctu.project.duricare.farm.setup.exception.FarmSetupFailure;

/** Fail closed against the complete fixture-generated catalog. No startup DB calls, repairs or cache. */
@Component
public final class FarmSetupCatalog {
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private final FarmSetupDatabase db;
    private final String query;
    private final JsonNode expected;
    public FarmSetupCatalog(FarmSetupDatabase db) {
        this.db = db;
        try {
            query = new String(new ClassPathResource("db/farm-setup-catalog-query.sql").getContentAsByteArray(),
                    StandardCharsets.UTF_8);
            expected = JSON.readTree(new ClassPathResource("db/farm-setup-catalog.json").getContentAsByteArray());
        } catch (IOException error) {
            throw new IllegalStateException("FARM_SETUP_CATALOG_RESOURCE_MISSING");
        }
    }
    public String snapshot() {
        String result = db.jdbc.queryForObject(query.replace("__SETUP_SCHEMA__", db.receiptSchema), String.class);
        return result.replace(db.receiptSchema + ".", "__SETUP_SCHEMA__.");
    }
    public void requireReady() {
        if (!expected.equals(JSON.readTree(snapshot()))) {
            throw new FarmSetupFailure(503, "FS_SCHEMA_NOT_READY");
        }
    }
}
