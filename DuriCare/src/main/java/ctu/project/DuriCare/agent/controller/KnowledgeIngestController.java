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
    @Operation(summary = "Manually embed and upsert the seven soil moisture knowledge chunks")
    public KnowledgeIngestResponse ingest() {
        return new KnowledgeIngestResponse(knowledgeIngestService.ingest());
    }
}
