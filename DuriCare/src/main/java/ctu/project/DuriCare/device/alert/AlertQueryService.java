package ctu.project.DuriCare.device.alert;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.DuriCare.device.entity.Alert;
import ctu.project.DuriCare.device.entity.Zone;
import ctu.project.DuriCare.device.exception.ResourceNotFoundException;
import ctu.project.DuriCare.device.repository.AlertRepository;
import ctu.project.DuriCare.device.repository.ZoneRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AlertQueryService {
    private final AlertRepository alertRepository;
    private final ZoneRepository zoneRepository;
    private final ctu.project.DuriCare.auth.CurrentUserContext currentUser;

    public List<AlertResponse> getUnresolvedForZone(String zoneCode) {
        currentUser.assertZoneAccess(zoneCode);
        Zone zone = zoneRepository.findByCode(zoneCode)
                .orElseThrow(() -> new ResourceNotFoundException("Zone not found: " + zoneCode));
        return alertRepository.findByZoneIdAndResolvedFalseOrderByCreatedAtDesc(zone.getId())
                .stream().map(this::toResponse).toList();
    }

    public List<AlertResponse> getUnresolved() {
        Long farmId = currentUser.listFarmId();
        return (farmId == null ? alertRepository.findByResolvedFalseOrderByCreatedAtDesc()
                : alertRepository.findByZone_Farm_IdAndResolvedFalseOrderByCreatedAtDesc(farmId))
                .stream().map(this::toResponse).toList();
    }

    @Transactional
    public AlertResponse resolve(Long id) {
        Alert alert = alertRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Alert not found: " + id));
        if (alert.getZone() == null) throw new ctu.project.DuriCare.auth.ForbiddenException();
        currentUser.assertZoneAccess(alert.getZone().getCode());
        alert.setResolved(true);
        Alert saved = alertRepository.save(alert);
        return toResponse(saved);
    }

    private AlertResponse toResponse(Alert alert) {
        return new AlertResponse(alert.getId(), alert.getType(), alert.getSeverity(), alert.getSource(),
                alert.getMessage(), alert.getCreatedAt(), alert.isResolved(),
                alert.getZone() == null ? null : alert.getZone().getCode());
    }
}
