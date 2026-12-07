package ctu.project.duricare.care.planning.ai.controller;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import ctu.project.duricare.care.planning.ai.service.CareAiFailure;

@RestControllerAdvice
public class CareAiExceptionHandler {
    @ExceptionHandler(CareAiFailure.class)
    public ResponseEntity<Map<String, Object>> handle(CareAiFailure failure) {
        return ResponseEntity.status(failure.status()).header("Cache-Control", "no-store")
                .body(Map.of("code", failure.getMessage(), "retryable", false, "readbackRequired",
                        failure.status() >= 500 || failure.status() == 409));
    }
}
