package ctu.project.duricare.farm.service;

import java.util.Optional;

/** Narrow read-only contract; the existing repository query remains unchanged. */
public interface TreeZoneLookup {
    Optional<String> findZoneCodeById(Long id);
}
