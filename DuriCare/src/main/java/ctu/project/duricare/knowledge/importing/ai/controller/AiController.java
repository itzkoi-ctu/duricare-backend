package ctu.project.duricare.knowledge.importing.ai.controller;

import java.io.IOException;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.knowledge.importing.ai.dto.AiBlocks;
import ctu.project.duricare.knowledge.importing.ai.dto.AiProtocol;
import ctu.project.duricare.knowledge.importing.ai.exception.AiFailure;
import ctu.project.duricare.knowledge.importing.ai.service.IAiSuggestionService;

@RestController
@RequestMapping("/api/knowledge/imports/{importId}/ai-suggestions")
@PreAuthorize("hasAnyRole('ADMIN','EXPERT')")
public class AiController {
    private final IAiSuggestionService service;
    public AiController(IAiSuggestionService service) {
        this.service = service;
    }
    @GetMapping("/capabilities")
    public Map<String, Object> capabilities(@PathVariable String importId) {
        return service.capabilities(AiProtocol.uuid(importId));
    }
    @GetMapping("/source-map")
    public AiBlocks.SourceMap map(@PathVariable String importId) {
        return service.sourceMap(AiProtocol.uuid(importId));
    }
    @PostMapping
    public ResponseEntity<Map<String, Object>> create(@PathVariable String importId, HttpServletRequest request) {
        var result = service.create(AiProtocol.uuid(importId), () -> AiProtocol.create(read(request, 16384)));
        return ResponseEntity.status(result.replayed() ? 200 : 202).body(result.value());
    }
    @GetMapping("/{operationId}")
    public Map<String, Object> get(@PathVariable String importId, @PathVariable String operationId) {
        return service.get(AiProtocol.uuid(importId), AiProtocol.uuid(operationId));
    }
    @PostMapping("/{operationId}/cancel")
    public Map<String, Object> cancel(@PathVariable String importId, @PathVariable String operationId,
            HttpServletRequest request) {
        return service.cancel(AiProtocol.uuid(importId), AiProtocol.uuid(operationId),
                () -> AiProtocol.cancel(read(request, 1024)));
    }
    private static byte[] read(HttpServletRequest request, int max) {
        String type = request.getContentType();
        if (type == null || !type.split(";", 2)[0].strip().equalsIgnoreCase("application/json")) {
            throw new AiFailure(400, "invalid_request");
        }
        try {
            byte[] bytes = request.getInputStream().readNBytes(max + 1);
            if (bytes.length > max) {
                throw new AiFailure(413, "request_too_large");
            }
            return bytes;
        } catch (IOException e) {
            throw new AiFailure(400, "invalid_request");
        }
    }
}
