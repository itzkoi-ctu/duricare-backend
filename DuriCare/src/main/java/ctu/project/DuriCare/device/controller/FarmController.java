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

import ctu.project.DuriCare.device.dto.FarmRequest;
import ctu.project.DuriCare.device.dto.FarmResponse;
import ctu.project.DuriCare.device.service.IFarmService;
import lombok.RequiredArgsConstructor;

@RestController
@org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
@RequestMapping("/api/farms")
@RequiredArgsConstructor
public class FarmController {
    private final IFarmService farmService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public FarmResponse create(@RequestBody FarmRequest request) {
        return farmService.create(request);
    }

    @GetMapping("/{id}")
    public FarmResponse getById(@PathVariable Long id) {
        return farmService.getById(id);
    }

    @GetMapping
    public List<FarmResponse> getAll() {
        return farmService.getAll();
    }

    @PutMapping("/{id}")
    public FarmResponse update(@PathVariable Long id, @RequestBody FarmRequest request) {
        return farmService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        farmService.delete(id);
    }
}
