package ctu.project.DuriCare.knowledge.governance;

import org.springframework.jdbc.core.JdbcTemplate;

/** Read-only exact companion/guard catalog check. No schema repair or DDL. */
final class OriginSchema {
    private OriginSchema() { }

    static void require(JdbcTemplate jdbc, String schema) {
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
            String actual = PublicationCatalogContext.read(jdbc,
                    scoped -> scoped.queryForObject(query, String.class));
            if (!PublicationCanonical.JSON.readTree(actual).equals(expected))
                throw new GovernanceException(503, "origin_schema_not_ready");
        } catch (org.springframework.dao.DataAccessException unavailable) {
            throw new GovernanceException(503, "origin_schema_not_ready");
        }
    }
}
