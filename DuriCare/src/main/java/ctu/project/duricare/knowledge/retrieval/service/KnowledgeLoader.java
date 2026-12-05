package ctu.project.duricare.knowledge.retrieval.service;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;

@Component
@RequiredArgsConstructor
@Slf4j
public class KnowledgeLoader {
    private final ObjectMapper mapper;

    public List<KnowledgeEntry> load() {
        try (var stream = new ClassPathResource("knowledge/knowledge-base.json").getInputStream()) {
            return load(stream);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read knowledge/knowledge-base.json", exception);
        }
    }

    public List<KnowledgeEntry> load(InputStream stream) {
        KnowledgeEntry[] entries;
        try {
            entries = mapper.readValue(stream, KnowledgeEntry[].class);
        } catch (RuntimeException exception) {
            throw new IllegalStateException(
                    "Invalid knowledge schema (check topic, stage and tier): " + exception.getMessage(), exception);
        }
        if (entries == null || entries.length == 0) {
            throw new IllegalStateException("Knowledge base must not be empty");
        }
        Set<String> ids = new HashSet<>();
        List<String> unknown = new ArrayList<>();
        for (KnowledgeEntry entry : entries) {
            if (entry == null || entry.id() == null || !entry.id().matches("[a-z0-9]+(?:-[a-z0-9]+)*")
                    || entry.topic() == null || entry.content() == null || entry.content().isBlank()) {
                throw new IllegalStateException("Knowledge entry needs a stable slug id, topic and content");
            }
            if (!ids.add(entry.id())) {
                throw new IllegalStateException("Duplicate knowledge id: " + entry.id());
            }
            if (entry.source() == null) {
                unknown.add(entry.id());
            } else if (entry.source().tier() == null || entry.source().tier() == KnowledgeEntry.Tier.UNKNOWN
                    || entry.source().name() == null || entry.source().name().isBlank()) {
                throw new IllegalStateException("Source needs name and tier A-E: " + entry.id());
            }
        }
        if (!unknown.isEmpty()) {
            log.warn("Knowledge source missing; tier=UNKNOWN ids={}", unknown);
        }
        return List.of(entries);
    }
}
