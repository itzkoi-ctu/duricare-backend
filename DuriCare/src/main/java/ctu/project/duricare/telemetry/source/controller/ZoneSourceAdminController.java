package ctu.project.duricare.telemetry.source.controller;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;
import ctu.project.duricare.telemetry.source.service.IZoneSourceReader;
import ctu.project.duricare.telemetry.source.service.IZoneSourceService;
import ctu.project.duricare.telemetry.source.service.ZoneSourceCodec;

@RestController
@RequestMapping("/api/v2/admin")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class ZoneSourceAdminController {
    private final IZoneSourceService service;
    private final IZoneSourceReader reader;
    @PostMapping("/source-operations")
    public ResponseEntity<Map<String, Object>> command(HttpServletRequest request) throws IOException {
        if (!request.getParameterMap().isEmpty()) {
            throw ZoneSourceFailure.invalid("$query");
        }
        String content = request.getContentType();
        if (content != null) {
            MediaType type;
            try {
                type = MediaType.parseMediaType(content);
            } catch (IllegalArgumentException e) {
                throw ZoneSourceFailure.invalid("$request");
            }
            if (type.getCharset() != null && !type.getCharset().equals(StandardCharsets.UTF_8)) {
                throw ZoneSourceFailure.invalid("$request");
            }
        }
        var applied = service.command(ZoneSourceCodec.parse(request.getInputStream().readNBytes(16385)));
        return ResponseEntity.status(applied.replayed() ? 200 : 201).cacheControl(CacheControl.noStore())
                .body(applied.receipt());
    }
    @GetMapping("/source-operations/{id}")
    public ResponseEntity<Map<String, Object>> operation(@PathVariable String id, HttpServletRequest request) {
        if (!request.getParameterMap().isEmpty()) {
            throw ZoneSourceFailure.invalid("$query");
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.operation(ZoneSourceCodec.operation(id)));
    }
    @GetMapping("/source-nodes")
    public ResponseEntity<Map<String, Object>> nodes(HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(reader.nodes(request.getParameterMap()));
    }
}
