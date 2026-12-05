package ctu.project.duricare.knowledge.publication.service;

import java.util.UUID;

import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Detail;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Event;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Head;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Job;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.JobDetail;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.OperationReceipt;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Page;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.PublishRequest;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Receipt;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.RetryRequest;
import static ctu.project.duricare.knowledge.publication.dto.PublicationDtos.Summary;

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
