package ctu.project.duricare.identity.expert.exception;

import java.util.Map;

import jakarta.persistence.OptimisticLockException;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import ctu.project.duricare.identity.expert.controller.AdminExpertController;

@RestControllerAdvice(basePackageClasses = AdminExpertController.class)
public class ExpertExceptionHandler {
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Map<String, String>> invalid(MethodArgumentNotValidException exception) {
        // Spring's default validation warning includes rejected values, possibly initialPassword.
        return ResponseEntity.badRequest().body(Map.of("error", "validation", "message", "Invalid expert request"));
    }

    @ExceptionHandler({ObjectOptimisticLockingFailureException.class, OptimisticLockException.class})
    public ResponseEntity<Map<String, String>> concurrent(RuntimeException exception) {
        return ResponseEntity.status(409)
                .body(Map.of("error", "conflict", "message", "Expert profile changed; reload before retrying"));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> conflict(DataIntegrityViolationException exception) {
        return ResponseEntity.status(409)
                .body(Map.of("error", "conflict", "message", "Account/profile conflicts with existing data"));
    }
}
