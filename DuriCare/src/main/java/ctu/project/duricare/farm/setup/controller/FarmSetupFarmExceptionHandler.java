package ctu.project.duricare.farm.setup.controller;

import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import ctu.project.duricare.farm.controller.FarmController;
import ctu.project.duricare.farm.setup.exception.FarmSetupFailure;

/** Scope decoder/path errors to Farm requests; unrelated and legacy OWNER envelopes are unchanged. */
@RestControllerAdvice(assignableTypes = FarmController.class)
@Order(-60)
public final class FarmSetupFarmExceptionHandler {
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<?> unreadable() {
        return new FarmSetupExceptionHandler().failure(FarmSetupFailure.invalid("$request", "INVALID_JSON_UNICODE"));
    }
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<?> id() {
        return new FarmSetupExceptionHandler().failure(FarmSetupFailure.invalid("id", "POSITIVE_ID_REQUIRED"));
    }
}
