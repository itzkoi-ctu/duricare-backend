package ctu.project.duricare.farm.service;

import java.util.Optional;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.security.ZoneScopeLookup;

/** Farm-owned adapter; does not introduce a transaction, cache or authorization bypass. */
@Component
@RequiredArgsConstructor
public final class FarmZoneScopeLookupAdapter implements ZoneScopeLookup {
    private final ZoneRepository zones;

    @Override
    public Optional<Long> findFarmIdByCode(String zoneCode) {
        return zones.findFarmIdByCode(zoneCode);
    }

    @Override
    public Optional<String> findCodeById(Long zoneId) {
        return zones.findCodeById(zoneId);
    }
}
