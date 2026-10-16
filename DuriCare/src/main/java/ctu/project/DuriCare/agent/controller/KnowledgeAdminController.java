package ctu.project.DuriCare.agent.controller;

import ctu.project.DuriCare.agent.knowledge.*;
import ctu.project.DuriCare.device.enums.GrowthStage;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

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
