package ctu.project.duricare.knowledge.governance.service;

import java.util.List;
import java.util.UUID;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import ctu.project.duricare.knowledge.importing.service.ImportJson;
import ctu.project.duricare.knowledge.publication.service.PublicationCanonical;
import ctu.project.duricare.knowledge.publication.service.PublicationJson;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedEvidence;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedPassage;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitationSnapshot;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeCitations;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeProvenance;
import ctu.project.duricare.knowledge.retrieval.repository.GovernedKnowledgeRepository;
import ctu.project.duricare.platform.exception.ResourceNotFoundException;

/** Projects saved evidence, never answer text. Caller enforces conversation authorization. */
@Service
@Slf4j
public class KnowledgeCitationReader {
    private final GovernedKnowledgeRepository repository;
    public KnowledgeCitationReader(GovernedKnowledgeRepository repository) {
        this.repository = repository;
    }

    public List<KnowledgeCitationSnapshot> snapshots(String bundle) {
        if (bundle == null) {
            return List.of();
        }
        var tree = PublicationJson.readTree(bundle);
        if (!GovernedEvidence.GATE_VERSION.equals(tree.path("gateVersion").asString())
                || !tree.path("references").isArray() || tree.path("references").size() > 64) {
            throw new GovernedEvidence.Rejected();
        }
        var references = PublicationJson.convertValue(tree.path("references"),
                PublicationJson.collectionType(List.class, KnowledgeProvenance.class));
        @SuppressWarnings("unchecked")
        var refs = (List<KnowledgeProvenance>) references;
        if (tree.path("schemaVersion").asInt() == 1) {
            return repository.historicalSnapshots(refs);
        }
        if (tree.path("schemaVersion").asInt() != 2 || !tree.path("citationSnapshots").isArray()) {
            throw new GovernedEvidence.Rejected();
        }
        List<KnowledgeCitationSnapshot> values = PublicationJson.convertValue(tree.path("citationSnapshots"),
                PublicationJson.collectionType(List.class, KnowledgeCitationSnapshot.class));
        if (values.size() != refs.size()
                || !values.stream().map(KnowledgeCitationSnapshot::reference).toList().equals(refs)) {
            throw new GovernedEvidence.Rejected();
        }
        return List.copyOf(values);
    }

    public KnowledgeCitations.Envelope envelope(String bundle, UUID conversation, Long message) {
        try {
            return KnowledgeCitations.project(snapshots(bundle), conversation, message);
        } catch (RuntimeException invalid) {
            log.warn("Knowledge citation projection unavailable reason=invalid_or_unavailable_saved_evidence");
            return KnowledgeCitations.none();
        }
    }

    public GovernedPassage passage(String bundle, UUID citation, UUID chunk) {
        var reference = snapshots(bundle).stream().map(KnowledgeCitationSnapshot::reference)
                .filter(ref -> KnowledgeCitations.citationId(ref).equals(citation) && ref.chunkId().equals(chunk))
                .findFirst().orElseThrow(() -> new ResourceNotFoundException("Citation not found"));
        repository.lockHeads(List.of(reference));
        var passage = repository.passage(reference);
        if (passage == null) {
            throw new CitationUnavailable(410, "source_no_longer_eligible");
        }
        if (ImportJson.bytes(passage).length > 65536) {
            throw new CitationUnavailable(503, "citation_store_unavailable");
        }
        return passage;
    }

    public static final class CitationUnavailable extends RuntimeException {
        private final int status;
        private final String code;
        public int status() {
            return status;
        }
        public String code() {
            return code;
        }
        public CitationUnavailable(int status, String code) {
            super(code);
            this.status = status;
            this.code = code;
        }
    }
}
