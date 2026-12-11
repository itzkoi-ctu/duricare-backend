package ctu.project.duricare.care.planning.repository;

import java.util.UUID;

/** Bounded read support for activation preview, without guessing which active plan to replace. */
public final class CareBudgetReadRepository {
    private final CarePlanRepository store;

    public CareBudgetReadRepository(CarePlanRepository store) {
        this.store = store;
    }

    public boolean hasOtherActive(UUID cycleId, UUID candidateId) {
        return Boolean.TRUE.equals(store.jdbc().queryForObject(
                "SELECT EXISTS(SELECT 1 FROM " + store.table("ccp_plan")
                        + " WHERE cycle_id=? AND state='ACTIVE' AND id<>?)",
                Boolean.class, cycleId, candidateId));
    }
}
