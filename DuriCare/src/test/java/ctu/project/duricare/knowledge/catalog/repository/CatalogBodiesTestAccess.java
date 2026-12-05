package ctu.project.duricare.knowledge.catalog.repository;

import tools.jackson.databind.JsonNode;

public final class CatalogBodiesTestAccess {
    private CatalogBodiesTestAccess() {
    }
    public static String query(String query) {
        return CatalogFunctionBodies.query(query);
    }
    public static JsonNode expected(JsonNode catalog) {
        return CatalogFunctionBodies.expected(catalog);
    }
    public static String sha256(String body) {
        return CatalogFunctionBodies.sha256(body);
    }
}
