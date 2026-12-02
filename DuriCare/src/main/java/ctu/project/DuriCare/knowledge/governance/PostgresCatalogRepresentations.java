package ctu.project.DuriCare.knowledge.governance;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;

/** Finite whole-definition aliases only. Never rewrite literals or strip SQL casts. */
final class PostgresCatalogRepresentations {
    private PostgresCatalogRepresentations() { }

    static JsonNode publication(String schema, JsonNode catalog) {
        var aliases = PublicationCanonical.JSON.readTree(PublicationCatalogReadiness
                .resource("db/postgres-catalog-representations.json").replace("__SCHEMA__", schema));
        var copy = catalog.deepCopy();
        normalize(copy.path("constraints"), 2, aliases);
        normalize(copy.path("indexes"), 1, aliases);
        return copy;
    }

    private static void normalize(JsonNode rows, int definition, JsonNode aliases) {
        for (var row : rows) {
            var canonical = aliases.get(row.path(definition).asString());
            if (canonical != null && row instanceof ArrayNode array) array.set(definition, canonical);
        }
    }
}
