package ctu.project.duricare.knowledge.governance.service;

import java.time.Clock;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import ctu.project.duricare.identity.entity.Role;
import ctu.project.duricare.knowledge.governance.repository.GovernanceWorkflowSchema;
import ctu.project.duricare.knowledge.importing.exception.ImportFailure;

import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.CreateRequest;
import static ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.RevisionResponse;

/** Narrow bridge to the existing governance authorization and validation rules. */
@Service
public class ImportGovernanceAccess {
    public record Actor(long id, String email, Role role) {
    }
    public record Revision(RevisionResponse value, long saveSequence) {
    }
    private final KnowledgeDraftService drafts;
    private final GovernanceWorkflowSchema workflow;
    public ImportGovernanceAccess(KnowledgeDraftService drafts, GovernanceWorkflowSchema workflow) {
        this.drafts = drafts;
        this.workflow = workflow;
    }
    @Transactional
    public Actor actor(boolean write) {
        var u = drafts.actor(write);
        return new Actor(u.getId(), u.getEmail(), u.getRole());
    }
    @Transactional(readOnly = true)
    public Revision revision(UUID id) {
        drafts.actor(false);
        var r = drafts.revision(id);
        // Fetch the requested revision, including historical revisions, without widening visibility.
        return new Revision(r, drafts.revisionSequence(id));
    }
    @Transactional(readOnly = true)
    public void requireReady() {
        drafts.importBaselineReady();
        workflow.requireReady();
    }
    public CreateRequest validate(CreateRequest input, Clock clock) {
        var valid = GovernanceValidation.draft(input.metadata(), input.chunks(), clock);
        return new CreateRequest(valid.metadata(), valid.chunks(), input.origin());
    }
}
