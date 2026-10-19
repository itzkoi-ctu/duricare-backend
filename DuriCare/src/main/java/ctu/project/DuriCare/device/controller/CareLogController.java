package ctu.project.DuriCare.device.controller;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.DuriCare.device.dto.CareLogRequest;
import ctu.project.DuriCare.device.dto.CareLogResponse;
import ctu.project.DuriCare.device.service.ICareLogService;
import lombok.RequiredArgsConstructor;

@RestController
@org.springframework.security.access.prepost.PreAuthorize("hasAnyRole('ADMIN', 'OWNER')")
@RequestMapping("/api/care-logs")
@RequiredArgsConstructor
public class CareLogController {
    private final ICareLogService careLogService;
    private final ctu.project.DuriCare.auth.CurrentUserContext currentUser;
    private final ctu.project.DuriCare.device.repository.CareLogRepository careLogs;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CareLogResponse create(@RequestBody CareLogRequest request) {
        currentUser.assertZoneIdAccess(request.zoneId());
        return careLogService.create(request);
    }

    @GetMapping("/{id}")
    public CareLogResponse getById(@PathVariable Long id) {
        assertLogAccess(id);
        return careLogService.getById(id);
    }

    @GetMapping
    public List<CareLogResponse> getAll(@org.springframework.web.bind.annotation.RequestParam(required = false) String zoneCode) {
        if (zoneCode != null) currentUser.assertZoneAccess(zoneCode);
        else if (currentUser.listFarmId() != null) currentUser.assertFarmAccess(currentUser.listFarmId());
        return careLogService.getAll(zoneCode);
    }

    @PutMapping("/{id}")
    public CareLogResponse update(@PathVariable Long id, @RequestBody CareLogRequest request) {
        assertLogAccess(id);
        currentUser.assertZoneIdAccess(request.zoneId());
        return careLogService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        assertLogAccess(id);
        careLogService.delete(id);
    }

    private void assertLogAccess(Long id) {
        currentUser.assertZoneAccess(careLogs.findZoneCodeById(id)
                .orElseThrow(() -> new ctu.project.DuriCare.device.exception.ResourceNotFoundException("Care log not found")));
    }
}
