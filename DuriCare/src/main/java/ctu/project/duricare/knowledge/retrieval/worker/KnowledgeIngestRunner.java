package ctu.project.duricare.knowledge.retrieval.worker;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import ctu.project.duricare.knowledge.retrieval.service.KnowledgeIngestService;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "knowledge", name = "ingest-on-startup", havingValue = "true")
public class KnowledgeIngestRunner implements CommandLineRunner {
    private final KnowledgeIngestService knowledgeIngestService;

    @Override
    public void run(String... args) {
        knowledgeIngestService.ingest();
    }
}
