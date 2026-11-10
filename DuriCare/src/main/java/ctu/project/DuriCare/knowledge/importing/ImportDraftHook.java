package ctu.project.DuriCare.knowledge.importing;
import java.util.Map;
import ctu.project.DuriCare.knowledge.governance.GovernanceDtos.RevisionResponse;
/** Called inside the existing draft transaction, only when the feature bean exists. */
public interface ImportDraftHook {
    Map<String,Object> saved(RevisionResponse revision,long sequence,long actorId);
}
