package ctu.project.DuriCare.knowledge.governance;

import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;

/**
 * Read-only equivalent of the authenticated catalog contract, normalizing CRLF bodies only.
 */
final class PublicationCatalogReadiness {
    private PublicationCatalogReadiness() {
    }

    static String resource(String path) {
        try (var in = new ClassPathResource(path).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        } catch (Exception missing) {
            throw new IllegalStateException("Missing publication catalog contract", missing);
        }
    }

    static void require(JdbcTemplate jdbc, String schema, boolean worker) {
        PublicationCatalogContext.read(jdbc, scoped -> {
            requireInContext(scoped, schema, worker);
            return null;
        });
    }

    private static void requireInContext(JdbcTemplate jdbc, String schema, boolean worker) {
        String names = worker ? "'kp_canonical','kp_guard','kp_coherent','kp_snapshot_valid','kp_point_id','kp_receipt_valid'" : "'kp_canonical','kp_guard','kp_coherent'";
        String query = resource("db/publication-catalog-readonly.sql").replace("__SCHEMA__", schema).replace("__FUNCTIONS__", names);
        String expected = resource("db/knowledge-publication" + (worker ? "-worker" : "") + "-catalog.json").replace("__SCHEMA__", schema);
        if (OriginCatalogBridge.expanded(jdbc, schema)) {
            OriginSchema.requireInContext(jdbc, schema);
            // The exact additional trigger is authenticated by the origin catalog.
            query = query.replace("AND NOT t.tgisinternal)", "AND NOT t.tgisinternal AND NOT (c.relname='knowledge_publication' AND t.tgname='korg_publication_required'))");
            query = query.replace("FROM pg_constraint x JOIN", "FROM (SELECT * FROM pg_constraint WHERE NOT (conname='korg_publication_required' AND contype='t')) x JOIN");
        }
        String actual = jdbc.queryForObject(query, String.class);
        if (!PublicationCanonical.JSON.readTree(actual).equals(PublicationCanonical.JSON.readTree(expected)))
            throw unavailable();
        String tables = "'knowledge_publication_head','knowledge_publication','knowledge_publication_job','knowledge_publication_run','knowledge_publication_event'";
        String browser = "SELECT r.oid,r.rolsuper FROM pg_roles r WHERE r.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,r.oid,'MEMBER'))";
        String invalid = "SELECT EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relname IN (" + tables + ") AND (c.relkind<>'r' OR NOT c.relrowsecurity OR c.relforcerowsecurity OR c.relowner<>(SELECT relowner FROM pg_class WHERE oid=to_regclass(?)) OR EXISTS(SELECT FROM pg_policy WHERE polrelid=c.oid)))";
        String functionLeak = "SELECT EXISTS(SELECT FROM pg_proc f JOIN pg_namespace n ON n.oid=f.pronamespace WHERE n.nspname=? AND f.proname IN (" + names + ",'kp_schema_problem') AND (f.proowner<>(SELECT relowner FROM pg_class WHERE oid=to_regclass(?)) OR EXISTS(SELECT FROM aclexplode(coalesce(f.proacl,acldefault('f',f.proowner))) WHERE grantee=0) OR EXISTS(SELECT FROM (" + browser + ") b WHERE has_function_privilege(b.oid,f.oid,'EXECUTE'))))";
        Boolean privateCatalog = jdbc.queryForObject("SELECT NOT ((" + invalid + ") OR (" + tableLeakQuery(tables) + ") OR (" + functionLeak + "))",
                Boolean.class, schema, schema + ".knowledge_source", schema, schema, schema + ".knowledge_source");
        if (!Boolean.TRUE.equals(privateCatalog)) throw unavailable();
    }

    static boolean tablesPrivate(JdbcTemplate jdbc, String schema, String names) {
        return Boolean.FALSE.equals(jdbc.queryForObject(tableLeakQuery(names), Boolean.class, schema));
    }

    private static String tableLeakQuery(String names) {
        String browser = "SELECT r.oid,r.rolsuper FROM pg_roles r WHERE r.rolname IN ('anon','authenticated') OR EXISTS(SELECT FROM pg_roles b WHERE b.rolname IN ('anon','authenticated') AND pg_has_role(b.oid,r.oid,'MEMBER'))";
        return "SELECT EXISTS(SELECT FROM pg_class c JOIN pg_namespace n ON n.oid=c.relnamespace WHERE n.nspname=? AND c.relname IN (" + names + ") AND (EXISTS(SELECT FROM aclexplode(coalesce(c.relacl,acldefault('r',c.relowner))) WHERE grantee=0) OR EXISTS(SELECT FROM pg_attribute a CROSS JOIN LATERAL aclexplode(a.attacl) acl WHERE a.attrelid=c.oid AND acl.grantee=0) OR EXISTS(SELECT FROM (" + browser + ") b WHERE b.rolsuper OR has_table_privilege(b.oid,c.oid,'SELECT,INSERT,UPDATE,DELETE,TRUNCATE,REFERENCES,TRIGGER') OR has_any_column_privilege(b.oid,c.oid,'SELECT,INSERT,UPDATE,REFERENCES') OR (current_setting('server_version_num')::int>=170000 AND has_table_privilege(b.oid,c.oid,'MAINTAIN')))))";
    }

    private static PublicationException unavailable() {
        return new PublicationException(503, "publication_schema_not_ready");
    }
}
