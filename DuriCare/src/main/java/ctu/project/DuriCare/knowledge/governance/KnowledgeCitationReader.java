package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.agent.knowledge.*;
import org.springframework.stereotype.Service;
import java.util.*;

/** Projects saved evidence, never answer text. Caller enforces conversation authorization. */
@Service
@lombok.extern.slf4j.Slf4j
public class KnowledgeCitationReader {
    private final GovernedKnowledgeRepository repository;
    public KnowledgeCitationReader(GovernedKnowledgeRepository repository) { this.repository=repository; }

    public List<KnowledgeCitationSnapshot> snapshots(String bundle) {
        if (bundle==null) return List.of();
        var tree=PublicationCanonical.JSON.readTree(bundle);
        if (!GovernedEvidence.GATE_VERSION.equals(tree.path("gateVersion").asString())
                || !tree.path("references").isArray() || tree.path("references").size()>64) throw new GovernedEvidence.Rejected();
        var references=PublicationCanonical.JSON.convertValue(tree.path("references"),
                PublicationCanonical.JSON.getTypeFactory().constructCollectionType(List.class,KnowledgeProvenance.class));
        @SuppressWarnings("unchecked") var refs=(List<KnowledgeProvenance>) references;
        if (tree.path("schemaVersion").asInt()==1) return repository.historicalSnapshots(refs);
        if (tree.path("schemaVersion").asInt()!=2 || !tree.path("citationSnapshots").isArray()) throw new GovernedEvidence.Rejected();
        List<KnowledgeCitationSnapshot> values=PublicationCanonical.JSON.convertValue(tree.path("citationSnapshots"),
                PublicationCanonical.JSON.getTypeFactory().constructCollectionType(List.class,KnowledgeCitationSnapshot.class));
        if (values.size()!=refs.size() || !values.stream().map(KnowledgeCitationSnapshot::reference).toList().equals(refs)) throw new GovernedEvidence.Rejected();
        return List.copyOf(values);
    }

    public KnowledgeCitations.Envelope envelope(String bundle, UUID conversation, Long message) {
        try { return KnowledgeCitations.project(snapshots(bundle),conversation,message); }
        catch (RuntimeException invalid) {
            log.warn("Knowledge citation projection unavailable reason=invalid_or_unavailable_saved_evidence");
            return KnowledgeCitations.none();
        }
    }

    public GovernedKnowledgeRepository.Passage passage(String bundle, UUID citation, UUID chunk) {
        var reference=snapshots(bundle).stream().map(KnowledgeCitationSnapshot::reference)
                .filter(ref->KnowledgeCitations.citationId(ref).equals(citation) && ref.chunkId().equals(chunk))
                .findFirst().orElseThrow(()->new ctu.project.DuriCare.device.exception.ResourceNotFoundException("Citation not found"));
        repository.lockHeads(List.of(reference));
        var passage=repository.passage(reference);
        if (passage==null) throw new CitationUnavailable(410,"source_no_longer_eligible");
        if (ctu.project.DuriCare.knowledge.importing.ImportJson.bytes(passage).length>65536)
            throw new CitationUnavailable(503,"citation_store_unavailable");
        return passage;
    }

    public static final class CitationUnavailable extends RuntimeException {
        final int status; final String code;
        public CitationUnavailable(int status,String code) { super(code);this.status=status;this.code=code; }
    }
}
