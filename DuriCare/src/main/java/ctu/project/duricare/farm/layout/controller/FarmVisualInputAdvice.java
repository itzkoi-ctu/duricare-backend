package ctu.project.duricare.farm.layout.controller;

import java.util.List;
import java.util.Map;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@RestControllerAdvice(assignableTypes = FarmVisualController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class FarmVisualInputAdvice {
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Map<String, Object>> invalid() {
        return ResponseEntity.badRequest().header("Cache-Control", "no-store")
                .body(Map.of("error", "farm_visual_error", "code", "FV_REQUEST_INVALID", "fieldErrors", List.of()));
    }
}
