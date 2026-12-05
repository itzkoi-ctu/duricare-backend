package ctu.project.duricare.knowledge.governance;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import ctu.project.duricare.knowledge.importing.repository.ImportCatalog;
import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.testing.TestDatabaseGuard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** Explicit fixture generation only, excluded by the normal *Test suite name. */
@ExtendWith(TestDatabaseGuard.class)
class ImportSchemaCapture {
    @Test
    void captureOnlyFromFreshReviewedExpansion() throws Exception {
        String schema = "test_gov002_c_" + UUID.randomUUID().toString().replace("-", "");
        GovernanceHttpFixture.createModel(schema);
        try (var c = TestDatabaseGuard.connection(); var s = c.createStatement()) {
            assertFalse(c.getMetaData().getURL().contains(":5432/"));
            assertEquals("knowledge_import_test", c.getCatalog());
            s.execute(ImportCatalog.resource("knowledge-import-expand.sql").replace("__SCHEMA__", schema));
            String actual = ImportCatalog.read(c, schema);
            Path output = Path.of("target/knowledge-import/catalog-capture.json");
            Files.createDirectories(output.getParent());
            Files.writeString(output, actual);
            assertEquals(3, ImportJson.JSON.readTree(actual).get("tables").size());
            assertEquals(4, ImportJson.JSON.readTree(actual).get("functions").size());
        }
    }
}
