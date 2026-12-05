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
import ctu.project.duricare.telemetry.mqtt.exception.MqttSoilFailure;

@RestControllerAdvice(assignableTypes = {ZoneSourceAdminController.class, ZoneSourceStatusController.class})
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ZoneSourceHttpAdvice {
    @ExceptionHandler(ZoneSourceFailure.class)
    public ResponseEntity<?> failure(ZoneSourceFailure e) {
        return ResponseEntity.status(e.status()).body(Map.of("error", e.code(), "fieldErrors", e.fields()));
    }
    @ExceptionHandler(MqttSoilFailure.class)
    public ResponseEntity<?> soil(MqttSoilFailure failure) {
        return failure(new ZoneSourceFailure(failure.status(), failure.getMessage()));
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
