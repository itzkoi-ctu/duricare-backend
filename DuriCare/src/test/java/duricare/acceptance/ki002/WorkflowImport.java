package duricare.acceptance.ki002;

import org.springframework.context.annotation.ImportSelector;
import org.springframework.core.type.AnnotationMetadata;

/** Register the package-private production verifier without changing its visibility. */
public final class WorkflowImport implements ImportSelector {
    public String[] selectImports(AnnotationMetadata metadata) {
        return new String[]{"ctu.project.duricare.knowledge.governance.repository.GovernanceWorkflowSchema"};
    }
}
