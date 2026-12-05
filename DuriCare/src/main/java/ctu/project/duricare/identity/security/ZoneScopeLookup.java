package ctu.project.duricare.identity.security;

import java.util.Optional;

/** Minimal resource lookup needed by the shared authorization policy, after role validation. */
public interface ZoneScopeLookup {
    Optional<Long> findFarmIdByCode(String zoneCode);
    Optional<String> findCodeById(Long zoneId);
}
