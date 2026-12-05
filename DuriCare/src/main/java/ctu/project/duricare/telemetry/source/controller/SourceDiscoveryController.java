package ctu.project.duricare.telemetry.source.controller;

import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.telemetry.source.service.ISourceDiscoveryService;

import static ctu.project.duricare.telemetry.source.dto.SourceDiscoveryDtos.Inventory;
import static ctu.project.duricare.telemetry.source.dto.SourceDiscoveryDtos.Provider;
import static ctu.project.duricare.telemetry.source.dto.SourceDiscoveryDtos.Stream;

@RestController
@RequestMapping("/api/v2/admin")
@PreAuthorize("hasRole('ADMIN')")
public class SourceDiscoveryController {
    private final ISourceDiscoveryService service;
    public SourceDiscoveryController(ISourceDiscoveryService service) {
        this.service = service;
    }
    @GetMapping("/source-providers")
    public ResponseEntity<Inventory<Provider>> providers(HttpServletRequest r) {
        return result(service.providers(r.getParameterMap()));
    }
    @GetMapping("/source-streams")
    public ResponseEntity<Inventory<Stream>> streams(HttpServletRequest r) {
        return result(service.streams(r.getParameterMap()));
    }
    @GetMapping("/source-streams/{id}")
    public ResponseEntity<Stream> detail(@PathVariable String id, HttpServletRequest r) {
        return result(service.detail(id, r.getParameterMap()));
    }
    @GetMapping("/source-routing-contract")
    public ResponseEntity<Map<String, Object>> contract(HttpServletRequest r) {
        return result(service.contract(r.getParameterMap()));
    }
    private static <T> ResponseEntity<T> result(T value) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(value);
    }
}
