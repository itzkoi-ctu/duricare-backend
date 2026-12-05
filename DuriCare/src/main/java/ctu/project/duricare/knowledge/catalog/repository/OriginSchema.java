package ctu.project.duricare.knowledge.catalog.repository;

import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.node.ObjectNode;

import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationJson;

/** Read-only exact companion/guard catalog check. No schema repair or DDL. */
public final class OriginSchema {
    private OriginSchema() {
    }

    public static void require(JdbcTemplate jdbc, String schema) {
        try {
            PublicationCatalogContext.read(jdbc, scoped -> {
                requireInContext(scoped, schema);
                return null;
            });
        } catch (DataAccessException unavailable) {
            throw new GovernanceException(503, "origin_schema_not_ready");
        }
    }

    // Only for callers already inside PublicationCatalogContext.read on this connection.
    // Every hash/ACL/catalog check still runs; no state is cached across transactions.
    static void requireInContext(JdbcTemplate jdbc, String schema) {
        try {
            String query = PublicationCatalogReadiness.resource("db/knowledge-origin-catalog-readonly.sql")
                    .replace("__SCHEMA__", schema);
            requireCatalog(schema, jdbc.queryForObject(query, String.class));
        } catch (DataAccessException unavailable) {
            throw new GovernanceException(503, "origin_schema_not_ready");
        }
    }

    static void requireCatalog(String schema, String actual) {
        var expected = PublicationJson
                .readTree(PublicationCatalogReadiness.resource("db/knowledge-origin-catalog.json"));
        var observed = PublicationJson.readTree(actual);
        for (var function : expected.path("companions").path("functions")) {
            String name = function.path("name").asString();
            String hash = OriginCatalogBridge.bodyHash(schema, name);
            for (var candidate : observed.path("companions").path("functions")) {
                if (name.equals(candidate.path("name").asString())
                        && OriginCatalogBridge.reviewedHash(schema, name, candidate.path("bodyMd5").asString())) {
                    hash = candidate.path("bodyMd5").asString();
                }
            }
            ((ObjectNode) function).put("bodyMd5", hash);
        }
        if (!observed.equals(expected)) {
            throw new GovernanceException(503, "origin_schema_not_ready");
        }
    }
}
