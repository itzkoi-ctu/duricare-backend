package ctu.project.duricare.care.planning.ai.repository;

import java.nio.charset.StandardCharsets;
import java.sql.Array;
import java.util.Arrays;
import java.util.List;

import ctu.project.duricare.care.planning.ai.service.CareAiFailure;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.care.planning.service.CareCommandCodec;

public final class CareAiCatalog {
    private CareAiCatalog() {
    }

    public static void verify(CarePlanRepository store) {
        try (var stream = CareAiCatalog.class.getResourceAsStream("/db/crop-care-ai-plan-001-catalog.json")) {
            if (stream == null) {
                throw new IllegalStateException();
            }
            var catalog = CareCommandCodec.JSON.readTree(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
            for (String table : List.of("ccp_ai_job", "ccp_ai_attempt", "ccp_ai_adoption")) {
                for (String privilege : List.of("SELECT", "INSERT", "UPDATE")) {
                    if (!Boolean.TRUE.equals(store.jdbc().queryForObject(
                            "SELECT to_regclass(?) IS NOT NULL" + " AND has_table_privilege(current_user,?,?)",
                            Boolean.class, store.table(table), store.table(table), privilege))) {
                        throw new IllegalStateException();
                    }
                }
                if (Boolean.TRUE.equals(store.jdbc().queryForObject(
                        "SELECT EXISTS(SELECT 1 FROM pg_class c" + " JOIN pg_namespace n ON n.oid=c.relnamespace,"
                                + "LATERAL aclexplode(coalesce(c.relacl,acldefault('r',c.relowner))) a"
                                + " LEFT JOIN pg_roles r ON r.oid=a.grantee WHERE n.nspname=? AND c.relname=?"
                                + " AND (a.grantee=0 OR r.rolname IN('anon','authenticated')))",
                        Boolean.class, store.schema(), table))) {
                    throw new IllegalStateException();
                }
            }
            for (String name : catalog.get("functions").propertyNames()) {
                var row = store.one("SELECT p.prosrc,p.prosecdef,p.proconfig FROM pg_proc p"
                        + " JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname=? AND p.proname=? AND p.pronargs=0",
                        store.schema(), name).orElseThrow();
                String[] config = row.get("proconfig") instanceof String[] values
                        ? values
                        : row.get("proconfig") instanceof Array array ? (String[]) array.getArray() : new String[0];
                if (Boolean.TRUE.equals(row.get("prosecdef"))
                        || Arrays.stream(config)
                                .noneMatch(value -> value.equals("search_path=" + store.schema() + ", pg_catalog"))
                        || !CareCommandCodec.hash(row.get("prosrc").toString().replace("\r\n", "\n"))
                                .equals(catalog.get("functions").get(name).asString())) {
                    throw new IllegalStateException();
                }
            }
            for (String name : catalog.get("triggers").propertyNames()) {
                var expected = catalog.get("triggers").get(name);
                if (!Boolean.TRUE.equals(store.jdbc()
                        .queryForObject("SELECT EXISTS(SELECT 1 FROM pg_trigger t"
                                + " JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace"
                                + " JOIN pg_proc f ON f.oid=t.tgfoid WHERE n.nspname=? AND c.relname=? AND t.tgname=?"
                                + " AND f.proname=? AND f.pronamespace=n.oid AND t.tgenabled='O' AND t.tgtype=?"
                                + " AND t.tgdeferrable=? AND t.tginitdeferred=?)", Boolean.class, store.schema(),
                                expected.get("table").asString(), name, expected.get("function").asString(),
                                expected.get("type").asInt(), expected.get("deferred").asBoolean(),
                                expected.get("deferred").asBoolean()))) {
                    throw new IllegalStateException();
                }
            }
            for (String index : List.of("ccp_ai_job_pkey", "ccp_ai_attempt_pkey", "ccp_ai_adoption_pkey",
                    "ccp_ai_adoption_draft_plan_id_key", "cpa_job_due", "cpa_job_budget")) {
                if (!Boolean.TRUE.equals(store.jdbc()
                        .queryForObject("SELECT EXISTS(SELECT 1 FROM pg_index i"
                                + " JOIN pg_class c ON c.oid=i.indexrelid JOIN pg_namespace n ON n.oid=c.relnamespace"
                                + " WHERE n.nspname=? AND c.relname=? AND i.indisvalid AND i.indisready"
                                + " AND (? OR i.indisunique))", Boolean.class, store.schema(), index,
                                index.startsWith("cpa_")))) {
                    throw new IllegalStateException();
                }
            }
            store.requireSchema();
        } catch (Exception unavailable) {
            throw new CareAiFailure(503, "CCPA_SCHEMA_NOT_READY");
        }
    }
}
