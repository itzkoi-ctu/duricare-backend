package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.testing.TestDatabaseGuard;
import ctu.project.DuriCare.knowledge.importing.ImportCatalog;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/** Explicit fixture generation only, excluded by the normal *Test suite name. */
@ExtendWith(TestDatabaseGuard.class)
class ImportSchemaCapture {
    @Test void captureOnlyFromFreshReviewedExpansion()throws Exception{
        String schema="test_gov002_c_"+UUID.randomUUID().toString().replace("-","");
        GovernanceHttpFixture.createModel(schema);
        try(var c=TestDatabaseGuard.connection();var s=c.createStatement()){
            assertFalse(c.getMetaData().getURL().contains(":5432/"));assertEquals("knowledge_import_test",c.getCatalog());
            s.execute(ImportCatalog.resource("knowledge-import-expand.sql").replace("__SCHEMA__",schema));
            String actual=ImportCatalog.read(c,schema);
            Path output=Path.of("target/knowledge-import/catalog-capture.json");Files.createDirectories(output.getParent());Files.writeString(output,actual);
            assertEquals(3,ctu.project.DuriCare.knowledge.importing.ImportJson.JSON.readTree(actual).get("tables").size());
            assertEquals(4,ctu.project.DuriCare.knowledge.importing.ImportJson.JSON.readTree(actual).get("functions").size());
        }
    }
}
