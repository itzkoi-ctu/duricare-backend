package ctu.project.DuriCare.knowledge.governance;

import java.util.UUID;

import static ctu.project.DuriCare.knowledge.governance.PublicationDtos.*;

public interface IPublicationService {
    Head head(UUID source);

    Receipt publish(UUID source, PublishRequest request);

    Receipt retry(UUID publication, RetryRequest request);

    Receipt revoke(UUID publication, RetryRequest request);

    Receipt retryCleanup(UUID job, RetryRequest request);

    Page<Summary> publications(int page, int size, UUID source, String status);

    Detail detail(UUID publication);

    Page<Job> jobs(UUID publication, int page, int size, String kind, String status);

    JobDetail job(UUID id, int page, int size);

    Page<Event> events(UUID publication, int page, int size);

    OperationReceipt operation(UUID request);
}
