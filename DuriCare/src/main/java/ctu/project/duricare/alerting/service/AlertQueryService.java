package ctu.project.duricare.alerting.service;

import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.alerting.dto.AlertResponse;
import ctu.project.duricare.alerting.entity.Alert;
import ctu.project.duricare.alerting.repository.AlertRepository;
import ctu.project.duricare.farm.entity.Zone;
import ctu.project.duricare.farm.repository.ZoneRepository;
import ctu.project.duricare.identity.exception.ForbiddenException;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AlertQueryService {
    private final AlertRepository alertRepository;
    private final ZoneRepository zoneRepository;
    private final CurrentUserContext currentUser;

    public List<AlertResponse> getUnresolvedForZone(String zoneCode) {
        currentUser.assertZoneAccess(zoneCode);
        Zone zone = zoneRepository.findByCode(zoneCode)
                .orElseThrow(() -> new ResourceNotFoundException("Zone not found: " + zoneCode));
        return alertRepository.findByZoneIdAndResolvedFalseOrderByCreatedAtDesc(zone.getId()).stream()
                .map(this::toResponse).toList();
    }

    public List<AlertResponse> getUnresolved() {
        Long farmId = currentUser.listFarmId();
        return (farmId == null
                ? alertRepository.findByResolvedFalseOrderByCreatedAtDesc()
                : alertRepository.findByZone_Farm_IdAndResolvedFalseOrderByCreatedAtDesc(farmId)).stream()
                .map(this::toResponse).toList();
    }

    @Transactional
    public AlertResponse resolve(Long id) {
        Alert alert = alertRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Alert not found: " + id));
        if (alert.getZone() == null) {
            throw new ForbiddenException();
        }
        currentUser.assertZoneAccess(alert.getZone().getCode());
        alert.setResolved(true);
        Alert saved = alertRepository.save(alert);
        return toResponse(saved);
    }

    private AlertResponse toResponse(Alert alert) {
        String zoneCode = alert.getZone() == null ? null : alert.getZone().getCode();
        var evidence = AlertEvidenceProjection.from(alert.getAcquisitionEvidence(), zoneCode);
        return new AlertResponse(alert.getId(), alert.getType(), alert.getSeverity(), alert.getSource(),
                alert.getMessage(), alert.getCreatedAt(), alert.isResolved(), zoneCode,
                evidence == null ? null : evidence.dataBasis(), evidence);
    }
}
