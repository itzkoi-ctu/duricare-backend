package ctu.project.DuriCare.knowledge.governance;

/**
 * A separately verified provider binding. No default provider/credentials are inferred.
 */
public interface PublicationEmbeddingPort {
    PublicationDtos.Fingerprint fingerprint();

    float[] embed(String exactContent);
}
