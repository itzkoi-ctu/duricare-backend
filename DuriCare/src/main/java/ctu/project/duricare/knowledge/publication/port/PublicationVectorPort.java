package ctu.project.duricare.knowledge.publication.port;

import java.util.List;
import java.util.UUID;

import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;

import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.CollectionInfo;
import static ctu.project.duricare.knowledge.publication.dto.PublicationWork.Point;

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
