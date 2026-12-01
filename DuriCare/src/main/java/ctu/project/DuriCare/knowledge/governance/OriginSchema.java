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
            var expected = PublicationCanonical.JSON.readTree(
                    PublicationCatalogReadiness.resource("db/knowledge-origin-catalog.json"));
            // Bind each body to the exact packaged SQL after schema substitution.
            // Do not rewrite arbitrary function text into schema-neutral strings.
            for (var function : expected.path("companions").path("functions")) {
                String name = function.path("name").asString();
                ((tools.jackson.databind.node.ObjectNode) function).put("bodyMd5", OriginCatalogBridge.bodyHash(schema, name));
            }
            String actual = jdbc.queryForObject(query, String.class);
            if (!PublicationCanonical.JSON.readTree(actual).equals(expected))
                throw new GovernanceException(503, "origin_schema_not_ready");
        } catch (org.springframework.dao.DataAccessException unavailable) {
            throw new GovernanceException(503, "origin_schema_not_ready");
        }
    }
}
