package ctu.project.duricare.telemetry.source.controller;

import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.telemetry.source.service.IZoneSourceReader;

@RestController
@RequestMapping("/api/v2/zones/{zone}")
@PreAuthorize("hasAnyRole('ADMIN','OWNER')")
@RequiredArgsConstructor
public class ZoneSourceStatusController {
    private final IZoneSourceReader reader;
    @GetMapping("/source-status")
    public ResponseEntity<Map<String, Object>> status(@PathVariable String zone, HttpServletRequest r) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(reader.status(zone, r.getParameterMap()));
    }
    @GetMapping("/source-assignments")
    public ResponseEntity<Map<String, Object>> history(@PathVariable String zone, HttpServletRequest r) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(reader.assignments(zone, r.getParameterMap()));
    }
}
