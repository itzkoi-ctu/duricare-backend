package ctu.project.duricare.knowledge.catalog.repository;

import java.nio.charset.StandardCharsets;

import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

import ctu.project.duricare.knowledge.governance.exception.GovernanceException;
import ctu.project.duricare.knowledge.publication.exception.PublicationException;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationJson;

/**
 * Read-only equivalent of the authenticated catalog contract, normalizing CRLF bodies only.
 */
public final class PublicationCatalogReadiness {
    private PublicationCatalogReadiness() {
    }

    public static String resource(String path) {
        try (var in = new ClassPathResource(path).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (Exception missing) {
            throw new IllegalStateException("Missing publication catalog contract", missing);
        }
    }

    public static void require(JdbcTemplate jdbc, String schema, boolean workerOnly, String foundationHash,
            String workerHash) {
        PublicationCatalogContext.read(jdbc, scoped -> {
            requireInContext(scoped, schema, workerOnly, foundationHash, workerHash);
            return null;
        });
    }

    private static void requireInContext(JdbcTemplate jdbc, String schema, boolean workerOnly, String foundationHash,
            String workerHash) {
        // A single read-only statement evaluates every existing predicate using one
        // catalog snapshot. No verifier function is executed and no readiness is cached.
        String optimizedHash = PublicationCanonicalCatalog.verifierHash(schema);
        String worker = "(SELECT body_hash IN ('" + workerHash + "','" + optimizedHash
                + "') FROM publication_auth)";
        String names = "'kp_canonical','kp_guard','kp_coherent'," + "CASE WHEN " + worker
                + " THEN 'kp_snapshot_valid' END," + "CASE WHEN " + worker + " THEN 'kp_point_id' END," + "CASE WHEN "
                + worker + " THEN 'kp_receipt_valid' END";
        String expanded = "(SELECT total=4 FROM origin_state)";
        String query = resource("db/publication-catalog-readonly.sql").trim().replace("__SCHEMA__", schema)
                .replace("__FUNCTIONS__", names)
                .replace("AND NOT t.tgisinternal)",
                        "AND NOT t.tgisinternal AND NOT (" + expanded
                                + " AND c.relname='knowledge_publication' AND t.tgname='korg_publication_required'))")
                .replace("FROM pg_constraint x JOIN", "FROM (SELECT * FROM pg_constraint WHERE NOT (" + expanded
                        + " AND conname='korg_publication_required' AND contype='t')) x JOIN");
        query = CatalogFunctionBodies.query(query);
        String origin = resource("db/knowledge-origin-catalog-readonly.sql").trim().replace("__SCHEMA__", schema);
        if (origin.endsWith(";")) {
            origin = origin.substring(0, origin.length() - 1);
        }
        String tables = "'knowledge_publication_head','knowledge_publication','knowledge_publication_job','knowledge_publication_run','knowledge_publication_event'";
        String browser = "SELECT r.oid,r.rolsuper FROM pg_roles r WHERE r.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,r.oid,'MEMBER'))";
        String invalid = "SELECT EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relname IN ("
                + tables
                + ") AND (c.relkind<>'r' OR NOT c.relrowsecurity OR c.relforcerowsecurity OR c.relowner<>(SELECT relowner FROM pg_class WHERE oid=to_regclass(?)) OR EXISTS(SELECT FROM pg_policy WHERE polrelid=c.oid)))";
        String functionLeak = "SELECT EXISTS(SELECT FROM pg_proc f JOIN pg_namespace n ON n.oid=f.pronamespace WHERE n.nspname=? AND f.proname IN ("
                + names
                + ",'kp_schema_problem') AND (f.proowner<>(SELECT relowner FROM pg_class WHERE oid=to_regclass(?)) OR EXISTS(SELECT FROM aclexplode(coalesce(f.proacl,acldefault('f',f.proowner))) WHERE grantee=0) OR EXISTS(SELECT FROM ("
                + browser + ") b WHERE has_function_privilege(b.oid,f.oid,'EXECUTE'))))";
        String auth = "SELECT count(*)=1 AND coalesce(bool_and(NOT p.prosecdef AND p.prokind='f' AND NOT p.proisstrict AND NOT p.proretset AND NOT p.proleakproof AND p.provolatile='v' AND p.proparallel='u' AND p.prolang=(SELECT oid FROM pg_language WHERE lanname='plpgsql') AND p.pronargs=0 AND p.prorettype='text'::regtype AND p.proconfig=ARRAY['search_path=pg_catalog']::text[] AND p.proowner=(SELECT relowner FROM pg_class WHERE oid=to_regclass(?)) AND md5(replace(p.prosrc,chr(13)||chr(10),chr(10))) IN (?,?,?) AND has_function_privilege(current_user,p.oid,'EXECUTE')),false) AS trusted,min(md5(replace(p.prosrc,chr(13)||chr(10),chr(10)))) AS body_hash FROM pg_proc p JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname=? AND p.proname='kp_schema_problem'";
        String count = "SELECT count(*) total FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relkind='r' AND c.relname IN ('knowledge_revision_origin','knowledge_decision_origin','knowledge_publication_origin','knowledge_origin_legacy_publication')";
        var result = jdbc.queryForMap(
                "WITH publication_auth AS MATERIALIZED (" + auth + "), origin_state AS MATERIALIZED (" + count
                        + ") SELECT a.trusted,a.body_hash,o.total,CASE WHEN o.total=4 THEN (" + origin
                        + ") END AS origin_catalog,(" + query + ") AS publication_catalog,NOT ((" + invalid + ") OR ("
                        + tableLeakQuery(tables) + ") OR (" + functionLeak
                        + ")) AS private_catalog FROM publication_auth a CROSS JOIN origin_state o",
                schema + ".knowledge_source", workerOnly ? workerHash : foundationHash, workerHash, optimizedHash, schema, schema,
                schema, schema + ".knowledge_source", schema, schema, schema + ".knowledge_source");
        if (!Boolean.TRUE.equals(result.get("trusted"))) {
            throw unavailable();
        }
        String actualHash = (String) result.get("body_hash");
        if (!foundationHash.equals(actualHash) && !workerHash.equals(actualHash) && !optimizedHash.equals(actualHash)) {
            throw unavailable();
        }
        int originTables = ((Number) result.get("total")).intValue();
        if (originTables != 0 && originTables != 4) {
            throw new GovernanceException(503, "origin_schema_not_ready");
        }
        if (originTables == 4) {
            OriginSchema.requireCatalog(schema, result.get("origin_catalog").toString());
        }
        String expected = resource(
                optimizedHash.equals(actualHash) ? "db/knowledge-publication-canonical-catalog.json"
                        : "db/knowledge-publication" + (workerHash.equals(actualHash) ? "-worker" : "") + "-catalog.json")
                .replace("__SCHEMA__", schema);
        if (!PostgresCatalogRepresentations
                .publication(schema, PublicationJson.readTree(result.get("publication_catalog").toString()))
                .equals(CatalogFunctionBodies.expected(PublicationJson.readTree(expected)))
                || !Boolean.TRUE.equals(result.get("private_catalog"))) {
            throw unavailable();
        }
    }

    public static boolean tablesPrivate(JdbcTemplate jdbc, String schema, String names) {
        return Boolean.FALSE.equals(jdbc.queryForObject(tableLeakQuery(names), Boolean.class, schema));
    }

    private static String tableLeakQuery(String names) {
        String browser = "SELECT r.oid,r.rolsuper FROM pg_roles r WHERE r.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,r.oid,'MEMBER'))";
        return "SELECT EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relname IN ("
                + names
                + ") AND (EXISTS(SELECT FROM aclexplode(coalesce(c.relacl,acldefault('r',c.relowner))) WHERE grantee=0) OR EXISTS(SELECT FROM pg_attribute a CROSS JOIN LATERAL aclexplode(a.attacl) acl WHERE a.attrelid=c.oid AND acl.grantee=0) OR EXISTS(SELECT FROM ("
                + browser
                + ") b WHERE b.rolsuper OR has_table_privilege(b.oid,c.oid,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER') OR has_any_column_privilege(b.oid,c.oid,'SELECT,INSERT,UPDATE,REFERENCES') OR (current_setting('server_version_num')::int>=170000 AND has_table_privilege(b.oid,c.oid,'MAINTAIN')))))";
    }

    private static PublicationException unavailable() {
        return new PublicationException(503, "publication_schema_not_ready");
    }
}
