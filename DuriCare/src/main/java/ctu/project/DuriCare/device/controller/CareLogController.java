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
@RequestMapping("/api/care-logs")
@RequiredArgsConstructor
public class CareLogController {
    private final ICareLogService careLogService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CareLogResponse create(@RequestBody CareLogRequest request) {
        return careLogService.create(request);
    }

    @GetMapping("/{id}")
    public CareLogResponse getById(@PathVariable Long id) {
        return careLogService.getById(id);
    }

    @GetMapping
    public List<CareLogResponse> getAll() {
        return careLogService.getAll();
    }

    @PutMapping("/{id}")
    public CareLogResponse update(@PathVariable Long id, @RequestBody CareLogRequest request) {
        return careLogService.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        careLogService.delete(id);
    }
}
