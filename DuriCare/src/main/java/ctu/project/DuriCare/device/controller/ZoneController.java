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

import ctu.project.DuriCare.device.dto.ZoneRequest;
import ctu.project.DuriCare.device.dto.ZoneResponse;
import ctu.project.DuriCare.device.service.IZoneService;
import lombok.RequiredArgsConstructor;

@RestController
@org.springframework.security.access.prepost.PreAuthorize("hasAnyRole('ADMIN', 'OWNER')")
@RequestMapping("/api/zones")
@RequiredArgsConstructor
public class ZoneController {
    private final IZoneService zoneService;
    private final ctu.project.DuriCare.auth.CurrentUserContext currentUser;

    @PostMapping
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public ZoneResponse create(@RequestBody ZoneRequest request) {
        return zoneService.create(request);
    }

    @GetMapping("/{id}")
    public ZoneResponse getById(@PathVariable Long id) {
        currentUser.assertZoneIdAccess(id);
        return zoneService.getById(id);
    }

    @GetMapping
    public List<ZoneResponse> getAll() {
        Long farmId = currentUser.listFarmId();
        if (farmId != null) currentUser.assertFarmAccess(farmId);
        return zoneService.getAll();
    }

    @GetMapping("/by-code/{zoneCode}")
    public ZoneResponse getByCode(@PathVariable String zoneCode) {
        currentUser.assertZoneAccess(zoneCode);
        return zoneService.getByCode(zoneCode);
    }

    @PutMapping("/{id}")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    public ZoneResponse update(@PathVariable Long id, @RequestBody ZoneRequest request) {
        return zoneService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        zoneService.delete(id);
    }
}
