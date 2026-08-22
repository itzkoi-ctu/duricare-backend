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
@RequestMapping("/api/zones")
@RequiredArgsConstructor
public class ZoneController {
    private final IZoneService zoneService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ZoneResponse create(@RequestBody ZoneRequest request) {
        return zoneService.create(request);
    }

    @GetMapping("/{id}")
    public ZoneResponse getById(@PathVariable Long id) {
        return zoneService.getById(id);
    }

    @GetMapping
    public List<ZoneResponse> getAll() {
        return zoneService.getAll();
    }

    @PutMapping("/{id}")
    public ZoneResponse update(@PathVariable Long id, @RequestBody ZoneRequest request) {
        return zoneService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        zoneService.delete(id);
    }
}
