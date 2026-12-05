package ctu.project.duricare.farm.service;

/** Narrow read-only contract; the existing repository query remains unchanged. */
public interface FarmExistenceLookup {
    boolean existsById(Long id);
}
