package ctu.project.DuriCare.knowledge.governance;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestControllerAdvice
public class KnowledgeCitationAdvice {
    @ExceptionHandler(KnowledgeCitationReader.CitationUnavailable.class)
    public ResponseEntity<Map<String,String>> unavailable(KnowledgeCitationReader.CitationUnavailable failure) {
        return ResponseEntity.status(failure.status).header("Cache-Control","no-store")
                .body(Map.of("error","citation_unavailable","code",failure.code));
    }
}
