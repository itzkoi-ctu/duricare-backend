package ctu.project.duricare.farm.setup.controller;

import java.util.Map;

import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import ctu.project.duricare.farm.setup.exception.FarmSetupFailure;

@RestControllerAdvice
@Order(-50)
public final class FarmSetupExceptionHandler {
    @ExceptionHandler(FarmSetupFailure.class)
    public ResponseEntity<?> failure(FarmSetupFailure error) {
        return ResponseEntity.status(error.status())
                .body(Map.of("error", "farm_setup_error", "code", error.code(), "message",
                        error.code().equals("FS_VALIDATION") ? "Invalid Farm request" : error.code(), "fieldErrors",
                        error.fields()));
    }
}
