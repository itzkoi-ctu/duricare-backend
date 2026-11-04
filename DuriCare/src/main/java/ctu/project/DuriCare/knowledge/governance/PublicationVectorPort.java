package ctu.project.DuriCare.knowledge.governance;

import java.util.*;

import static ctu.project.DuriCare.knowledge.governance.PublicationWork.*;

/**
 * No create-collection/delete-all/legacy-ingest method exists on this boundary.
 */
public interface PublicationVectorPort {
    PublicationDtos.Fingerprint fingerprint();

    CollectionInfo describe();

    void upsert(UUID publicationId, UUID indexRunId, List<Point> points);

    List<Point> read(UUID publicationId, UUID indexRunId, List<UUID> exactPointIds);

    long countNamespace(UUID publicationId, UUID indexRunId);

    void deleteNamespace(UUID publicationId, UUID indexRunId);
}
