package ctu.project.duricare.farm.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import ctu.project.duricare.farm.entity.Farm;
import ctu.project.duricare.farm.service.FarmExistenceLookup;

@Repository
public interface FarmRepository extends FarmExistenceLookup, JpaRepository<Farm, Long> {
    @Override
    boolean existsById(Long id);
}
