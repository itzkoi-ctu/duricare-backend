package ctu.project.duricare.knowledge.governance.service;

import java.util.UUID;

import ctu.project.duricare.knowledge.governance.entity.RevisionStatus;

import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.AuditResponse;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.CreateRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.CreatedResponse;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.NewRevisionRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.PageResponse;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.RevisionResponse;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.RevisionSummary;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.SaveRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.SourceResponse;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.SubmitRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.WithdrawRequest;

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
