package ctu.project.duricare.care.service;

import java.util.Optional;

/** Narrow read-only contract; the existing repository query remains unchanged. */
public interface CareLogZoneLookup {
    Optional<String> findZoneCodeById(Long id);
}
