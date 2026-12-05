package ctu.project.duricare.telemetry.iotlab.sample.controller;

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

import ctu.project.duricare.telemetry.iotlab.sample.exception.SampleFailure;
import ctu.project.duricare.telemetry.iotlab.sample.service.ISampleService;
import ctu.project.duricare.telemetry.iotlab.sample.service.SampleCodec;

@RestController
@RequestMapping("/api/v2/admin/iotlab/sample-operations")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class SampleController {
    private final ISampleService service;
    @PostMapping
    public ResponseEntity<Map<String, Object>> create(HttpServletRequest r) throws IOException {
        service.authorize(); // Before request/feature/catalog details, including direct invocations.
        if (r.getQueryString() != null && !r.getQueryString().isEmpty()) {
            throw SampleFailure.invalid();
        }
        try {
            var type = MediaType.parseMediaType(r.getContentType() == null ? "application/json" : r.getContentType());
            if (!MediaType.APPLICATION_JSON.isCompatibleWith(type)
                    || (type.getCharset() != null && !type.getCharset().equals(StandardCharsets.UTF_8))) {
                throw SampleFailure.invalid();
            }
        } catch (IllegalArgumentException e) {
            throw SampleFailure.invalid();
        }
        var result = service.execute(SampleCodec.parse(r.getInputStream().readNBytes(4097)));
        return ResponseEntity.status(result.status()).cacheControl(CacheControl.noStore()).body(result.body());
    }
    @GetMapping("/{operationId}")
    public ResponseEntity<Map<String, Object>> read(@PathVariable String operationId, HttpServletRequest r) {
        service.authorize();
        if (r.getQueryString() != null && !r.getQueryString().isEmpty()) {
            throw SampleFailure.invalid();
        }
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(service.read(SampleCodec.operation(operationId)));
    }
}
