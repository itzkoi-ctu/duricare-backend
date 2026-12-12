package ctu.project.duricare.knowledge.publication.worker;

import java.util.concurrent.atomic.AtomicBoolean;

import ctu.project.duricare.knowledge.publication.dto.PublicationWork.Lease;

public final class PublicationWorkerTestAccess {
    private PublicationWorkerTestAccess() {
    }
    public static void reconcile(PublicationWorkerService worker) {
        worker.reconcile();
    }
    public static void execute(PublicationWorkerService worker, Lease lease) {
        worker.execute(lease);
    }
    public static void heartbeat(PublicationWorkerService worker, Lease lease, AtomicBoolean lost) {
        worker.heartbeat(lease, lost);
    }
}
