package ctu.project.duricare.knowledge.importing.repository;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.knowledge.importing.service.ImportJson;

/** Four reviewed full definitions only, scoped to their table and CHECK name. */
final class ImportCatalogRepresentations {
    private ImportCatalogRepresentations() {
    }

    static JsonNode canonicalCatalog(JsonNode actual) {
        var aliases = ImportJson.JSON.readTree(ImportCatalog.resource("knowledge-import-catalog-representations.json"));
        var copy = actual.deepCopy();
        for (var table : copy.path("tables")) {
            for (var constraint : table.path("constraints")) {
                if (!(constraint instanceof ObjectNode object) || !constraint.path("definition").isString()) {
                    continue;
                }
                for (var alias : aliases) {
                    if (alias.path("table").asString().equals(table.path("name").asString())
                            && alias.path("constraint").asString().equals(constraint.path("name").asString())
                            && "c".equals(constraint.path("type").asString())
                            && alias.path("restored").asString().equals(constraint.path("definition").asString())) {
                        object.put("definition", alias.path("canonical").asString());
                    }
                }
            }
        }
        return copy;
    }
}
