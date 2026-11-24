package ctu.project.DuriCare.device.setup;

import ctu.project.DuriCare.device.controller.FarmController;
import org.springframework.core.annotation.Order;
import org.springframework.http.*;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/** Scope decoder/path errors to Farm requests; unrelated and legacy OWNER envelopes are unchanged. */
@RestControllerAdvice(assignableTypes=FarmController.class)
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
