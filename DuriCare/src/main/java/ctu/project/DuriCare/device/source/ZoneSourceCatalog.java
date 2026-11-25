package ctu.project.DuriCare.device.source;

import java.nio.charset.StandardCharsets;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Read-only exact catalog binding; new storage is JDBC-owned and never repaired. */
@Component
public final class ZoneSourceCatalog {
    private final ZoneSourceDatabase db;
    private final SourceSchemaCheck source;
    private final String query;
    private final JsonNode expected;
    public ZoneSourceCatalog(ZoneSourceDatabase db,SourceSchemaCheck source) {
        this.db=db;this.source=source;
        try {
            query=new String(new ClassPathResource("db/zone-source-catalog-query.sql").getContentAsByteArray(),StandardCharsets.UTF_8);
            expected=ZoneSourceCodec.JSON.readTree(new ClassPathResource("db/zone-source-catalog.json").getContentAsByteArray());
        } catch(java.io.IOException e){throw new IllegalStateException("ZS_CATALOG_RESOURCE_MISSING");}
    }
    public String snapshot() {
        // pg_get_* renders qualified identifiers according to visibility. Pin it independently
        // of the JDBC default schema and restore the caller's transaction-local path.
        db.isolation();
        String path=db.jdbc.queryForObject("SHOW search_path",String.class);
        String raw;
        db.jdbc.queryForObject("SELECT set_config('search_path','pg_catalog',true)",String.class);
        try {raw=db.jdbc.queryForObject(query.replace("__SETUP_SCHEMA__",db.receiptSchema).replace("__APP_SCHEMA__",db.appSchema),String.class);}
        finally {db.jdbc.queryForObject("SELECT set_config('search_path',?,true)",String.class,path);}
        return raw.replace(db.receiptSchema+".","__SETUP_SCHEMA__.").replace(db.appSchema+".","__APP_SCHEMA__.")
                .replace("search_path="+db.appSchema+",","search_path=__APP_SCHEMA__,");
    }
    public void requireReady() {
        source.requireExpanded();
        if(!source.legacyUniquePresent())throw new ZoneSourceFailure(503,"ZS_SCHEMA_NOT_READY");
        if(!expected.equals(ZoneSourceCodec.JSON.readTree(snapshot())))throw new ZoneSourceFailure(503,"ZS_SCHEMA_NOT_READY");
    }
}
