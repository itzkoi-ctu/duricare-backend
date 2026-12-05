package ctu.project.duricare.care.controller;

import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.care.dto.CareLogRequest;
import ctu.project.duricare.care.dto.CareLogResponse;
import ctu.project.duricare.care.service.CareLogZoneLookup;
import ctu.project.duricare.care.service.ICareLogService;
import ctu.project.duricare.identity.security.CurrentUserContext;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;

@RestController
@PreAuthorize("hasAnyRole('ADMIN', 'OWNER')")
@RequestMapping("/api/care-logs")
@RequiredArgsConstructor
public class CareLogController {
    private final ICareLogService careLogService;
    private final CurrentUserContext currentUser;
    private final CareLogZoneLookup careLogs;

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
    public List<CareLogResponse> getAll(@RequestParam(required = false) String zoneCode) {
        if (zoneCode != null) {
            currentUser.assertZoneAccess(zoneCode);
        } else if (currentUser.listFarmId() != null) {
            currentUser.assertFarmAccess(currentUser.listFarmId());
        }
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
        currentUser.assertZoneAccess(
                careLogs.findZoneCodeById(id).orElseThrow(() -> new ResourceNotFoundException("Care log not found")));
    }
}
