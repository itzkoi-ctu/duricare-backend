package ctu.project.duricare.care.planning.service;

import java.util.Objects;
import java.util.TreeSet;

import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;

/** Joins existing JPA transactions; no new connections or writes before scope locks. */
@Component
public final class CareMutationCoordinator {
    private final CarePlanRepository repository;
    private final CurrentUserContext users;

    public CareMutationCoordinator(CarePlanRepository repository, CurrentUserContext users) {
        this.repository = repository;
        this.users = users;
    }

    public void careLog(Long id, Long newZone) {
        prepare("care_log", id, newZone);
        if (id != null && repository.installed() && repository
                .one("SELECT id FROM " + repository.table("ccp_execution") + " WHERE care_log_id=?", id).isPresent()) {
            throw CarePlanFailure.conflict("CCP_MANAGED_LOG");
        }
    }

    public void tree(Long id, Long newZone) {
        prepare("tree", id, newZone);
    }

    public void zone(Long zone) {
        if (repository.installed()) {
            lock(null, zone);
        }
    }

    private void prepare(String table, Long id, Long newZone) {
        if (!repository.installed()) {
            return;
        }
        Long oldZone = id == null
                ? null
                : repository.one("SELECT zone_id FROM " + repository.table(table) + " WHERE id=?", id)
                        .map(row -> CarePlanRepository.number(row, "zone_id")).orElse(null);
        lock(oldZone, newZone);
        Long reread = id == null
                ? null
                : repository.one("SELECT zone_id FROM " + repository.table(table) + " WHERE id=?", id)
                        .map(row -> CarePlanRepository.number(row, "zone_id")).orElse(null);
        if (!Objects.equals(oldZone, reread)) {
            throw CarePlanFailure.conflict("CCP_STALE_CONTEXT");
        }
    }

    private void lock(Long first, Long second) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new CarePlanFailure(503, "CCP_STORE_UNAVAILABLE");
        }
        var identity = users.requireOperationalUser();
        var actor = repository.actor(identity.email(), true);
        if (!Boolean.TRUE.equals(actor.get("enabled")) || !identity.role().name().equals(actor.get("role"))) {
            throw new CarePlanFailure(403, "forbidden");
        }
        var zones = new TreeSet<Long>();
        if (first != null) {
            zones.add(first);
        }
        if (second != null) {
            zones.add(second);
        }
        for (Long zone : zones) {
            users.assertZoneIdAccess(zone);
            var row = repository.zone(zone, true);
            users.assertFarmAccess(CarePlanRepository.number(row, "farm_id"));
            repository.cycle(zone, true);
        }
    }
}
