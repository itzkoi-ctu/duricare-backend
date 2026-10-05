package ctu.project.DuriCare.agent.controller;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.DuriCare.agent.dto.KnowledgeIngestResponse;
import ctu.project.DuriCare.agent.knowledge.KnowledgeIngestService;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;

@RestController
@org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@RequestMapping("/api/agent/knowledge")
public class KnowledgeIngestController {
    private final KnowledgeIngestService knowledgeIngestService;

    @PostMapping("/ingest")
    @Operation(summary = "Embed knowledge; mode=replace clears the collection before ingestion")
    public KnowledgeIngestResponse ingest(@org.springframework.web.bind.annotation.RequestParam(defaultValue = "upsert") String mode) {
        if (!mode.equals("upsert") && !mode.equals("replace"))
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST, "mode must be upsert or replace");
        int count = knowledgeIngestService.ingest(mode.equals("replace"));
        return new KnowledgeIngestResponse(count, knowledgeIngestService.countPoints());
    }
}
