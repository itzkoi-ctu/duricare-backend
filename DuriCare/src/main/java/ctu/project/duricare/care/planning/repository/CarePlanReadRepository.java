package ctu.project.duricare.care.planning.repository;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import ctu.project.duricare.care.planning.exception.CarePlanFailure;

/** Complete bounded read rows. The calling service supplies authorization and one transaction snapshot. */
public final class CarePlanReadRepository {
    private final CarePlanRepository store;

    public CarePlanReadRepository(CarePlanRepository store) {
        this.store = store;
    }

    public String cycleVersion(UUID cycle) {
        return store.one("SELECT version FROM " + store.table("ccp_cycle") + " WHERE id=?", cycle)
                .orElseThrow(() -> new CarePlanFailure(503, "CCP_STORE_UNAVAILABLE")).get("version").toString();
    }

    public List<Map<String, Object>> executions(long zone, UUID task) {
        var rows = store.jdbc().queryForList("SELECT * FROM " + store.table("ccp_execution")
                + " WHERE task_id=? AND zone_id=? ORDER BY created_at,id LIMIT 1001", task, zone);
        if (rows.size() > 1000) {
            throw new CarePlanFailure(503, "CCP_STORE_UNAVAILABLE");
        }
        return rows;
    }
}
