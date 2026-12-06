package ctu.project.duricare.notification.exception;

import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class NotificationExceptionHandler {
    @ExceptionHandler(NotificationFailure.class)
    public ResponseEntity<Map<String, Object>> handle(NotificationFailure failure) {
        return ResponseEntity.status(failure.status()).header("Cache-Control", "no-store")
                .body(Map.of("error", "notification_error", "code", failure.getMessage(), "fieldErrors", List.of()));
    }
}
