package ctu.project.DuriCare.knowledge.governance;

import java.util.UUID;

import static ctu.project.DuriCare.knowledge.governance.GovernanceDtos.*;

public interface IKnowledgeDraftService {
    CreatedResponse create(CreateRequest request);

    PageResponse<SourceResponse> list(int page, int size, RevisionStatus status);

    SourceResponse source(UUID id);

    RevisionResponse revision(UUID id);

    RevisionResponse save(UUID id, SaveRequest request);

    RevisionResponse submit(UUID revisionId, SubmitRequest request);

    RevisionResponse withdraw(UUID revisionId, WithdrawRequest request);

    RevisionResponse nextRevision(UUID sourceId, NewRevisionRequest request);

    PageResponse<RevisionSummary> revisions(UUID sourceId, int page, int size);

    PageResponse<AuditResponse> history(UUID sourceId, int page, int size);
}
