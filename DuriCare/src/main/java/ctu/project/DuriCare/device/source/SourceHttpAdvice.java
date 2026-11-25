package ctu.project.DuriCare.device.source;

import org.springframework.web.bind.annotation.*;
import org.springframework.http.*;

import java.util.Map;

@RestControllerAdvice(assignableTypes = {SourceAdminController.class, ZoneSourceController.class, SourceDiscoveryController.class})
@org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
public class SourceHttpAdvice {
    @ExceptionHandler(ZoneSourceFailure.class)
    public ResponseEntity<Map<String,String>> controlledRouting(ZoneSourceFailure e) {
        return ResponseEntity.status(e.status()).body(Map.of("error",e.code()));
    }
    @ExceptionHandler(SourceIdentityException.class)
    public ResponseEntity<Map<String, String>> identity(SourceIdentityException e) {
        return ResponseEntity.status(e.getStatusCode()).body(Map.of("error", e.getReason() == null ? "SOURCE_ERROR" : e.getReason()));
    }

    @ExceptionHandler(org.springframework.dao.DataIntegrityViolationException.class)
    public ResponseEntity<Map<String, String>> constraint() {
        return ResponseEntity.status(409).body(Map.of("error", "SOURCE_CONSTRAINT_CONFLICT"));
    }

    @ExceptionHandler({org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
            org.springframework.web.bind.MethodArgumentNotValidException.class,
            org.springframework.web.method.annotation.HandlerMethodValidationException.class,
            org.springframework.http.converter.HttpMessageNotReadableException.class,
            org.springframework.web.bind.MissingServletRequestParameterException.class})
    public ResponseEntity<Map<String, String>> invalid() {
        return ResponseEntity.badRequest().body(Map.of("error", "SOURCE_REQUEST_INVALID"));
    }
}
