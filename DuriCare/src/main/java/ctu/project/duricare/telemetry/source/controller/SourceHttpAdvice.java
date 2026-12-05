package ctu.project.duricare.telemetry.source.controller;

import java.util.Map;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;
import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;

@RestControllerAdvice(assignableTypes = {SourceAdminController.class, ZoneSourceController.class,
        SourceDiscoveryController.class})
@Order(Ordered.HIGHEST_PRECEDENCE)
public class SourceHttpAdvice {
    @ExceptionHandler(ZoneSourceFailure.class)
    public ResponseEntity<Map<String, String>> controlledRouting(ZoneSourceFailure e) {
        return ResponseEntity.status(e.status()).body(Map.of("error", e.code()));
    }
    @ExceptionHandler(SourceIdentityException.class)
    public ResponseEntity<Map<String, String>> identity(SourceIdentityException e) {
        return ResponseEntity.status(e.getStatusCode())
                .body(Map.of("error", e.getReason() == null ? "SOURCE_ERROR" : e.getReason()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> constraint() {
        return ResponseEntity.status(409).body(Map.of("error", "SOURCE_CONSTRAINT_CONFLICT"));
    }

    @ExceptionHandler({MethodArgumentTypeMismatchException.class, MethodArgumentNotValidException.class,
            HandlerMethodValidationException.class, HttpMessageNotReadableException.class,
            MissingServletRequestParameterException.class})
    public ResponseEntity<Map<String, String>> invalid() {
        return ResponseEntity.badRequest().body(Map.of("error", "SOURCE_REQUEST_INVALID"));
    }
}
