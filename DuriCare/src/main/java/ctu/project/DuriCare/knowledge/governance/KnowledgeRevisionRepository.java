package ctu.project.DuriCare.knowledge.governance;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface KnowledgeRevisionRepository extends JpaRepository<KnowledgeSourceRevision, UUID> {}
