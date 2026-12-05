package ctu.project.duricare.farm.layout.controller;

import java.util.List;
import java.util.Map;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import ctu.project.duricare.farm.controller.ZoneController;
import ctu.project.duricare.farm.layout.exception.FarmVisualFailure;

@RestControllerAdvice(assignableTypes = {FarmVisualController.class, ZoneController.class})
@Order(Ordered.HIGHEST_PRECEDENCE)
public final class FarmVisualHttpAdvice {
    @ExceptionHandler(FarmVisualFailure.class)
    public ResponseEntity<Map<String, Object>> failure(FarmVisualFailure error) {
        return ResponseEntity.status(error.status()).header("Cache-Control", "no-store")
                .body(Map.of("error", "farm_visual_error", "code", error.code(), "fieldErrors", List.of()));
    }
}
