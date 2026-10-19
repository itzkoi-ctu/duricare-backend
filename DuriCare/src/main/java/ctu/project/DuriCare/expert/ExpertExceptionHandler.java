package ctu.project.DuriCare.expert;

import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.dao.*;

import java.util.Map;

@RestControllerAdvice(basePackageClasses = AdminExpertController.class)
public class ExpertExceptionHandler {
    @ExceptionHandler(org.springframework.web.bind.MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> invalid(org.springframework.web.bind.MethodArgumentNotValidException exception) {
        // Spring's default validation warning includes rejected values, possibly initialPassword.
        return ResponseEntity.badRequest().body(Map.of("error", "validation", "message", "Invalid expert request"));
    }

    @ExceptionHandler({org.springframework.orm.ObjectOptimisticLockingFailureException.class, jakarta.persistence.OptimisticLockException.class})
    public ResponseEntity<Map<String, String>> concurrent(RuntimeException exception) {
        return ResponseEntity.status(409).body(Map.of("error", "conflict", "message", "Expert profile changed; reload before retrying"));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> conflict(DataIntegrityViolationException exception) {
        return ResponseEntity.status(409).body(Map.of("error", "conflict", "message", "Account/profile conflicts with existing data"));
    }
}
