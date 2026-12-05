package ctu.project.duricare.telemetry.source.controller;

import java.util.List;
import java.util.Map;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import ctu.project.duricare.platform.exception.ResourceNotFoundException;
import ctu.project.duricare.telemetry.source.exception.SourceIdentityException;
import ctu.project.duricare.telemetry.source.exception.ZoneSourceFailure;

@RestControllerAdvice(assignableTypes = {ZoneSourceAdminController.class, ZoneSourceStatusController.class})
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ZoneSourceHttpAdvice {
    @ExceptionHandler(ZoneSourceFailure.class)
    public ResponseEntity<?> failure(ZoneSourceFailure e) {
        return ResponseEntity.status(e.status()).body(Map.of("error", e.code(), "fieldErrors", e.fields()));
    }
    @ExceptionHandler(SourceIdentityException.class)
    public ResponseEntity<?> schema(SourceIdentityException e) {
        return failure(new ZoneSourceFailure(503, "ZS_SCHEMA_NOT_READY"));
    }
    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<?> missing(ResourceNotFoundException e) {
        return failure(new ZoneSourceFailure(404, "ZS_ZONE_NOT_FOUND"));
    }
    @ExceptionHandler({MissingServletRequestParameterException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<?> invalid(Exception e) {
        return failure(ZoneSourceFailure.invalid("$request"));
    }
}
