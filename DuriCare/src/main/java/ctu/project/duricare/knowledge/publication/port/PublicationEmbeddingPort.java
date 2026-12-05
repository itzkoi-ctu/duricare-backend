package ctu.project.duricare.knowledge.publication.port;

import ctu.project.duricare.knowledge.publication.dto.PublicationDtos;

/**
 * A separately verified provider binding. No default provider/credentials are inferred.
 */
public interface PublicationEmbeddingPort {
    PublicationDtos.Fingerprint fingerprint();

    float[] embed(String exactContent);
}
