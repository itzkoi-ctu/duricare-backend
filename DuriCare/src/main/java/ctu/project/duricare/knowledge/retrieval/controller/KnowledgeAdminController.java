package ctu.project.duricare.knowledge.retrieval.controller;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;
import ctu.project.duricare.knowledge.retrieval.service.KnowledgeSearchService;

@RestController
@RequestMapping("/api/admin/knowledge")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class KnowledgeAdminController {
    private final KnowledgeSearchService search;

    @GetMapping("/search")
    public KnowledgeSearchService.Comparison search(@RequestParam String q,
            @RequestParam(required = false) GrowthStage stage,
            @RequestParam(required = false) KnowledgeEntry.Topic topic) {
        return search.compare(q, stage, topic);
    }
}
