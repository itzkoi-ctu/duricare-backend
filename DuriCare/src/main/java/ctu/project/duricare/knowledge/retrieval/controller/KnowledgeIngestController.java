package ctu.project.duricare.knowledge.retrieval.controller;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeIngestResponse;
import ctu.project.duricare.knowledge.retrieval.service.KnowledgeIngestService;

@RestController
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@RequestMapping("/api/agent/knowledge")
public class KnowledgeIngestController {
    private final KnowledgeIngestService knowledgeIngestService;

    @PostMapping("/ingest")
    @Operation(summary = "Embed knowledge; mode=replace clears the collection before ingestion")
    public KnowledgeIngestResponse ingest(@RequestParam(defaultValue = "upsert") String mode) {
        if (!mode.equals("upsert") && !mode.equals("replace")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "mode must be upsert or replace");
        }
        int count = knowledgeIngestService.ingest(mode.equals("replace"));
        return new KnowledgeIngestResponse(count, knowledgeIngestService.countPoints());
    }
}
