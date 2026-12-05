package ctu.project.duricare.knowledge.importing.repository;

import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import ctu.project.duricare.knowledge.importing.exception.ImportFailure;
import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.testing.IsolatedDatabaseTest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Operator must perform a real pg_dump/pg_restore between these two opt-in phases. */
@IsolatedDatabaseTest
@EnabledIfSystemProperty(named = "pgimport.roundtrip", matches = "seed|verify")
class ImportCatalogDumpRestoreIntegrationTest {
    @Test
    void realDumpRestoreRetainsRowsAndReproducesLegacy503() throws Exception {
        Path record = Path.of(System.getProperty("pgimport.roundtripRecord"));
        boolean seed = System.getProperty("pgimport.roundtrip").equals("seed");
        String schema;
        if (seed) {
            schema = "test_gov002_c_" + UUID.randomUUID().toString().replace("-", "");
            ImportCatalogPgFixture.create(schema);
        } else {
            schema = ImportJson.JSON.readTree(Files.readString(record)).path("schema").asString();
        }
        assertTrue(schema.matches("test_gov002_c_[a-f0-9]{32}"));
        var data = ImportCatalogPgFixture.data();
        ImportCatalog.requireReady(data, schema);
        Map<String, String> rows;
        try (var c = data.getConnection()) {
            rows = ImportCatalogPgFixture.rows(c, schema);
        }
        if (seed) {
            var out = ImportJson.JSON.createObjectNode();
            out.put("schema", schema);
            out.set("rows", ImportJson.JSON.valueToTree(rows));
            Files.writeString(record, ImportJson.JSON.writeValueAsString(out));
        } else {
            assertEquals(ImportJson.JSON.readTree(Files.readString(record)).path("rows"),
                    ImportJson.JSON.valueToTree(rows));
            assertNotEquals(ImportCatalogRepresentationsTest.expected(),
                    ImportJson.JSON.readTree(ImportCatalog.read(data, schema)));
        }
        // Use the reviewed pre-fix compiled class, rather than imitating its comparator.
        byte[] legacy = Files.readAllBytes(Path.of(System.getProperty("pgimport.legacyClassFile")));
        String className = ImportCatalog.class.getName();
        ClassLoader loader = new ClassLoader(ImportCatalog.class.getClassLoader()) {
            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (!name.equals(className)) {
                    return super.loadClass(name, resolve);
                }
                synchronized (getClassLoadingLock(name)) {
                    Class<?> result = findLoadedClass(name);
                    if (result == null) {
                        result = defineClass(name, legacy, 0, legacy.length);
                    }
                    if (resolve) {
                        resolveClass(result);
                    }
                    return result;
                }
            }
        };
        var method = loader.loadClass(className).getMethod("requireReady", DataSource.class, String.class);
        if (seed) {
            method.invoke(null, data, schema);
        } else {
            var wrapped = assertThrows(InvocationTargetException.class, () -> method.invoke(null, data, schema));
            var failure = assertInstanceOf(ImportFailure.class, wrapped.getCause());
            assertEquals(503, failure.status());
            assertEquals("import_schema_not_ready", failure.code());
        }
    }
}
