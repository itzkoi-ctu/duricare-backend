package ctu.project.DuriCare.device.source;

import java.util.List;
import java.util.Map;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import ctu.project.DuriCare.device.exception.ResourceNotFoundException;

@RestControllerAdvice(assignableTypes={ZoneSourceAdminController.class,ZoneSourceStatusController.class})
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ZoneSourceHttpAdvice {
    @ExceptionHandler(ZoneSourceFailure.class) public ResponseEntity<?> failure(ZoneSourceFailure e) {
        return ResponseEntity.status(e.status()).body(Map.of("error",e.code(),"fieldErrors",e.fields()));
    }
    @ExceptionHandler(SourceIdentityException.class) public ResponseEntity<?> schema(SourceIdentityException e) {
        return failure(new ZoneSourceFailure(503,"ZS_SCHEMA_NOT_READY"));
    }
    @ExceptionHandler(ResourceNotFoundException.class) public ResponseEntity<?> missing(ResourceNotFoundException e) {
        return failure(new ZoneSourceFailure(404,"ZS_ZONE_NOT_FOUND"));
    }
    @ExceptionHandler({org.springframework.web.bind.MissingServletRequestParameterException.class,org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class})
    public ResponseEntity<?> invalid(Exception e){return failure(ZoneSourceFailure.invalid("$request"));}
}
