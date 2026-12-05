package ctu.project.duricare.knowledge.importing.repository;

import java.util.HashSet;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.knowledge.importing.service.ImportJson;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ImportCatalogRepresentationsTest {
    static JsonNode expected() {
        return ImportJson.JSON.readTree(ImportCatalog.resource("knowledge-import-catalog.json"));
    }
    static JsonNode aliases() {
        return ImportJson.JSON.readTree(ImportCatalog.resource("knowledge-import-catalog-representations.json"));
    }
    static ObjectNode constraint(JsonNode catalog, JsonNode alias) {
        for (var table : catalog.path("tables")) {
            if (table.path("name").equals(alias.path("table"))) {
                for (var constraint : table.path("constraints")) {
                    if (constraint.path("name").equals(alias.path("constraint"))) {
                        return (ObjectNode) constraint;
                    }
                }
            }
        }
        throw new AssertionError("Missing reviewed CHECK");
    }
    static JsonNode restored() {
        var result = expected();
        for (var alias : aliases()) {
            constraint(result, alias).put("definition", alias.path("restored").asString());
        }
        return result;
    }
    @Test
    void originalCatalogAndInputArePreserved() {
        var original = expected();
        assertEquals(original, ImportCatalogRepresentations.canonicalCatalog(original));
        var actual = restored();
        var before = actual.deepCopy();
        assertNotEquals(original, actual);
        assertEquals(original, ImportCatalogRepresentations.canonicalCatalog(actual));
        assertEquals(before, actual);
    }
    @Test
    void fourAliasesAreBoundToOriginalFullDefinitions() {
        assertEquals(4, aliases().size());
        var identities = new HashSet<String>();
        for (var alias : aliases()) {
            assertTrue(identities.add(alias.path("table").asString() + "/" + alias.path("constraint").asString()));
            assertEquals("c", constraint(expected(), alias).path("type").asString());
            assertEquals(alias.path("canonical"), constraint(expected(), alias).path("definition"));
            assertNotEquals(alias.path("canonical"), alias.path("restored"));
            var single = expected();
            constraint(single, alias).put("definition", alias.path("restored").asString());
            assertEquals(expected(), ImportCatalogRepresentations.canonicalCatalog(single));
        }
    }
    @ParameterizedTest
    @ValueSource(strings = {"table", "constraint", "type", "definition", "validated", "noInherit", "deferrable",
            "extraConstraint", "body", "acl", "column"})
    void normalizationDoesNotHideOtherDrift(String fault) {
        var actual = restored();
        var alias = aliases().get(0);
        var check = constraint(actual, alias);
        switch (fault) {
            case "table" -> ((ObjectNode) actual.path("tables").get(0)).put("name", "other_table");
            case "constraint" -> check.put("name", "other_check");
            case "type" -> check.put("type", "f");
            case "definition" ->
                check.put("definition", check.path("definition").asString().replace("120000", "120001"));
            case "validated" -> check.put("validated", false);
            case "noInherit" -> check.put("noInherit", true);
            case "deferrable" -> check.put("deferrable", true);
            case "extraConstraint" ->
                ((ArrayNode) actual.path("tables").get(0).path("constraints")).add(check.deepCopy());
            case "body" ->
                ((ObjectNode) actual.path("functions").get(0)).put("bodyMd5", alias.path("restored").asString());
            case "acl" -> ((ObjectNode) actual.path("tables").get(0)).put("privateAcl", false);
            case "column" -> ((ObjectNode) actual.path("tables").get(0).path("columns").get(0)).put("notNull", false);
            default -> throw new AssertionError(fault);
        }
        assertNotEquals(expected(), ImportCatalogRepresentations.canonicalCatalog(actual), fault);
    }
}
