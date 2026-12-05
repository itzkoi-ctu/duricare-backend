package ctu.project.duricare.knowledge.publication.repository;

import ctu.project.duricare.knowledge.publication.dto.PublicationWork.Lease;

public final class PublicationStoreTestAccess {
    private PublicationStoreTestAccess() {
    }
    public static int backoff(int claim) {
        return PublicationWorkerStore.backoff(claim);
    }
    public static void event(PublicationWorkerStore store, Lease lease, String action, String previous, String next) {
        store.event(lease, action, previous, next);
    }
}
