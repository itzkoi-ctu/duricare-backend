package ctu.project.duricare.knowledge.publication.client;

import java.util.UUID;

import io.qdrant.client.grpc.Common.Filter;

public final class PublicationVectorTestAccess {
    private PublicationVectorTestAccess() {
    }
    public static Filter namespace(UUID publication, UUID run) {
        return QdrantPublicationVector.namespace(publication, run);
    }
}
