package ctu.project.duricare.knowledge.importing.service;

import java.util.Map;

import ctu.project.duricare.knowledge.governance.dto.GovernanceDtos.RevisionResponse;

/** Called inside the existing draft transaction, only when the feature bean exists. */
public interface ImportDraftHook {
    Map<String, Object> saved(RevisionResponse revision, long sequence, long actorId);
}
