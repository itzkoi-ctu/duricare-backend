package ctu.project.duricare.care.planning.repository;

import java.nio.charset.StandardCharsets;
import java.util.List;

import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.service.CareCommandCodec;

public final class CarePlanCatalog {
    private CarePlanCatalog() {
    }

    public static void verify(CarePlanRepository store) {
        try (var stream = CarePlanCatalog.class.getResourceAsStream("/db/crop-care-plan-001-catalog.json")) {
            if (stream == null) {
                throw new IllegalStateException();
            }
            var functions = CareCommandCodec.JSON.readTree(new String(stream.readAllBytes(), StandardCharsets.UTF_8))
                    .get("functions");
            for (String name : functions.propertyNames()) {
                var found = store.one("SELECT p.prosrc,p.prosecdef,p.proconfig FROM pg_proc p "
                        + "JOIN pg_namespace n ON n.oid=p.pronamespace WHERE n.nspname=? AND p.proname=? "
                        + "AND p.pronargs=0", store.schema(), name);
                if (found.isEmpty() || Boolean.TRUE.equals(found.get().get("prosecdef"))
                        || found.get().get("proconfig") == null
                        || !CareCommandCodec.hash(found.get().get("prosrc").toString().replace("\r\n", "\n"))
                                .equals(functions.get(name).asString())) {
                    throw new CarePlanFailure(503, "CCP_SCHEMA_NOT_READY");
                }
            }
            var resource = CarePlanCatalog.class.getResourceAsStream("/db/crop-care-plan-001-catalog.json");
            if (resource == null) {
                throw new IllegalStateException();
            }
            tools.jackson.databind.JsonNode triggers;
            try (resource) {
                triggers = CareCommandCodec.JSON.readTree(new String(resource.readAllBytes(), StandardCharsets.UTF_8))
                        .get("triggers");
            }
            for (String name : triggers.propertyNames()) {
                var expected = triggers.get(name);
                if (!Boolean.TRUE.equals(store.jdbc()
                        .queryForObject("SELECT EXISTS(SELECT 1 FROM pg_trigger t "
                                + "JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace "
                                + "JOIN pg_proc f ON f.oid=t.tgfoid WHERE n.nspname=? AND c.relname=? AND t.tgname=? "
                                + "AND t.tgenabled='O' AND f.proname=? AND f.pronamespace=n.oid AND t.tgtype=? "
                                + "AND t.tgdeferrable=? AND t.tginitdeferred=?)", Boolean.class, store.schema(),
                                expected.get("table").asString(), name, expected.get("function").asString(),
                                expected.get("type").asInt(), expected.get("deferred").asBoolean(),
                                expected.get("deferred").asBoolean()))) {
                    throw new CarePlanFailure(503, "CCP_SCHEMA_NOT_READY");
                }
            }
            for (String index : List.of("ccp_one_open_cycle", "ccp_task_zone_due", "ccp_task_cycle_state",
                    "ccp_task_revision", "ccp_plan_zone", "ccp_one_root_execution", "ccp_execution_task",
                    "ccp_operation_scope", "ccp_audit_zone", "ccp_reminder_due")) {
                if (!Boolean.TRUE.equals(store.jdbc()
                        .queryForObject("SELECT EXISTS(SELECT 1 FROM pg_index i "
                                + "JOIN pg_class c ON c.oid=i.indexrelid JOIN pg_namespace n ON n.oid=c.relnamespace "
                                + "WHERE n.nspname=? AND c.relname=? AND i.indisvalid AND i.indisready)", Boolean.class,
                                store.schema(), index))) {
                    throw new CarePlanFailure(503, "CCP_SCHEMA_NOT_READY");
                }
            }
            for (String table : List.of("ccp_profile_revision", "ccp_cycle", "ccp_plan", "ccp_plan_revision",
                    "ccp_task", "ccp_execution", "ccp_reminder_subscription")) {
                for (String trigger : List.of(table + "_stamp", table + "_receipt_check")) {
                    if (!Boolean.TRUE.equals(store.jdbc().queryForObject("SELECT EXISTS(SELECT 1 FROM pg_trigger t "
                            + "JOIN pg_class c ON c.oid=t.tgrelid JOIN pg_namespace n ON n.oid=c.relnamespace "
                            + "WHERE n.nspname=? AND c.relname=? AND t.tgname=? AND t.tgenabled='O' "
                            + "AND (NOT t.tgname LIKE '%receipt_check' OR(t.tgdeferrable AND t.tginitdeferred)))",
                            Boolean.class, store.schema(), table, trigger))) {
                        throw new CarePlanFailure(503, "CCP_SCHEMA_NOT_READY");
                    }
                }
            }
            if (Boolean.TRUE.equals(store.jdbc().queryForObject(
                    "SELECT EXISTS(SELECT 1 FROM pg_class c " + "JOIN pg_namespace n ON n.oid=c.relnamespace,"
                            + "LATERAL aclexplode(coalesce(c.relacl,acldefault('r',c.relowner))) a "
                            + "WHERE n.nspname=? AND c.relname LIKE 'ccp_%' AND a.grantee=0)",
                    Boolean.class, store.schema()))) {
                throw new CarePlanFailure(503, "CCP_SCHEMA_NOT_READY");
            }
        } catch (CarePlanFailure failure) {
            throw failure;
        } catch (Exception invalid) {
            throw new CarePlanFailure(503, "CCP_SCHEMA_NOT_READY");
        }
    }
}
