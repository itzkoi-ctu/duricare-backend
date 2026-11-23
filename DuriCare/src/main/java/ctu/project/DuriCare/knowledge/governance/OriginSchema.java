package ctu.project.DuriCare.knowledge.governance;

import org.springframework.jdbc.core.JdbcTemplate;

/** Read-only exact companion/guard catalog check. No schema repair or DDL. */
final class OriginSchema {
    private OriginSchema() { }

    static void require(JdbcTemplate jdbc, String schema) {
        try {
            String query = PublicationCatalogReadiness.resource("db/knowledge-origin-catalog-readonly.sql").replace("__SCHEMA__", schema);
            String expected = PublicationCatalogReadiness.resource("db/knowledge-origin-catalog.json");
            String actual = jdbc.queryForObject(query, String.class);
            if (!PublicationCanonical.JSON.readTree(actual).equals(PublicationCanonical.JSON.readTree(expected)))
                throw new GovernanceException(503, "origin_schema_not_ready");
        } catch (org.springframework.dao.DataAccessException unavailable) {
            throw new GovernanceException(503, "origin_schema_not_ready");
        }
    }
}
