package ctu.project.duricare.knowledge.retrieval.port;

import java.util.List;

import org.springframework.ai.document.Document;

import ctu.project.duricare.farm.enums.GrowthStage;
import ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Fingerprint;
import ctu.project.duricare.knowledge.retrieval.dto.GovernedKnowledgeCandidate;
import ctu.project.duricare.knowledge.retrieval.dto.KnowledgeEntry;

/**
 * Explicit verified shared-fingerprint binding; no automatic legacy/provider bean reuse.
 */
public interface GovernedQueryPort {
    Fingerprint fingerprint();

    float[] embed(String query);

    List<Document> legacy(float[] vector, GrowthStage stage, KnowledgeEntry.Topic topic, int limit);

    List<GovernedKnowledgeCandidate> governed(float[] vector, GrowthStage stage, KnowledgeEntry.Topic topic, int limit);

    /** One slot per raw provider result, before parsing or eligibility filtering. */
    record Point(String rawIdentity, GovernedKnowledgeCandidate candidate) {
    }

    record Page(List<Point> points) {
        public Page {
            points = List.copyOf(points);
        }
    }

    /** Adapters which drop unparseable IDs must override this raw-page method. */
    default Page governedPage(float[] vector, GrowthStage stage, KnowledgeEntry.Topic topic, int limit) {
        return new Page(governed(vector, stage, topic, limit).stream()
                .map(c -> new Point(c == null || c.pointId() == null ? null : "uuid:" + c.pointId(), c)).toList());
    }
}
