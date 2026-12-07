package ctu.project.duricare.care.planning.service;

import java.util.Objects;

import ctu.project.duricare.care.planning.dto.CareActor;
import ctu.project.duricare.care.planning.exception.CarePlanFailure;
import ctu.project.duricare.care.planning.repository.CarePlanRepository;
import ctu.project.duricare.identity.security.CurrentUserContext;

public final class CarePlanAccess {
    private final CurrentUserContext users;
    private final CarePlanRepository repository;

    public CarePlanAccess(CurrentUserContext users, CarePlanRepository repository) {
        this.users = users;
        this.repository = repository;
    }

    public CareActor authorize(long farm, Long zone, boolean lock) {
        var identity = users.requireOperationalUser();
        if (identity.systemInvocation() || farm <= 0) {
            throw new CarePlanFailure(403, "forbidden");
        }
        users.assertFarmAccess(farm);
        var row = repository.actor(identity.email(), lock);
        Long persistedFarm = row.get("farm_id") == null ? null : CarePlanRepository.number(row, "farm_id");
        if (!Boolean.TRUE.equals(row.get("enabled")) || !identity.role().name().equals(row.get("role"))
                || !Objects.equals(identity.farmId(), persistedFarm)) {
            throw new CarePlanFailure(403, "forbidden");
        }
        if (zone != null) {
            users.assertZoneIdAccess(zone);
            var target = repository.zone(zone, lock);
            if (CarePlanRepository.number(target, "farm_id") != farm) {
                throw new CarePlanFailure(403, "forbidden");
            }
        }
        return new CareActor(CarePlanRepository.number(row, "id"), (String) row.get("role"), persistedFarm,
                CarePlanRepository.number(row, "owner_auth_version"), identity.email());
    }
}
