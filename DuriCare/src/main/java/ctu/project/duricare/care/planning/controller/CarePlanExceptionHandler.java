package ctu.project.duricare.care.planning.controller;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import ctu.project.duricare.care.planning.exception.CarePlanFailure;

@RestControllerAdvice
public final class CarePlanExceptionHandler {
    public record Error(String code, String field, boolean retryable, boolean readbackRequired) {
    }

    @ExceptionHandler(CarePlanFailure.class)
    public ResponseEntity<Error> failure(CarePlanFailure failure) {
        return ResponseEntity.status(failure.status()).body(
                new Error(failure.getMessage(), failure.field(), failure.status() == 503, failure.status() == 503));
    }

}
