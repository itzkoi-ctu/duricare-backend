package ctu.project.DuriCare.knowledge.governance;

import org.springframework.jdbc.core.JdbcTemplate;

/** Read-only exact companion/guard catalog check. No schema repair or DDL. */
final class OriginSchema {
    private OriginSchema() { }

    static void require(JdbcTemplate jdbc, String schema) {
        try {
            PublicationCatalogContext.read(jdbc, scoped -> {
                requireInContext(scoped, schema);
                return null;
            });
        } catch (org.springframework.dao.DataAccessException unavailable) {
            throw new GovernanceException(503, "origin_schema_not_ready");
        }
    }

    // Only for callers already inside PublicationCatalogContext.read on this connection.
    // Every hash/ACL/catalog check still runs; no state is cached across transactions.
    static void requireInContext(JdbcTemplate jdbc, String schema) {
        try {
            String query = PublicationCatalogReadiness.resource("db/knowledge-origin-catalog-readonly.sql").replace("__SCHEMA__", schema);
            requireCatalog(schema, jdbc.queryForObject(query, String.class));
        } catch (org.springframework.dao.DataAccessException unavailable) {
            throw new GovernanceException(503, "origin_schema_not_ready");
        }
    }

    static void requireCatalog(String schema, String actual) {
        var expected = PublicationCanonical.JSON.readTree(
                PublicationCatalogReadiness.resource("db/knowledge-origin-catalog.json"));
        var observed = PublicationCanonical.JSON.readTree(actual);
        for (var function : expected.path("companions").path("functions")) {
            String name = function.path("name").asString();
            String hash = OriginCatalogBridge.bodyHash(schema, name);
            for (var candidate : observed.path("companions").path("functions")) {
                if (name.equals(candidate.path("name").asString())
                        && OriginCatalogBridge.reviewedHash(schema, name, candidate.path("bodyMd5").asString()))
                    hash = candidate.path("bodyMd5").asString();
            }
            ((tools.jackson.databind.node.ObjectNode) function).put("bodyMd5", hash);
        }
        if (!observed.equals(expected))
            throw new GovernanceException(503, "origin_schema_not_ready");
    }
}
