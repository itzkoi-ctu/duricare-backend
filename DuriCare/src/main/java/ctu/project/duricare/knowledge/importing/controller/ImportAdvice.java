package ctu.project.duricare.knowledge.importing.controller;

import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import ctu.project.duricare.knowledge.importing.exception.ImportFailure;

@RestControllerAdvice(assignableTypes = ImportController.class)
@Order(Ordered.HIGHEST_PRECEDENCE)
public class ImportAdvice {
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> error(Exception e) {
        Throwable safe = e instanceof MethodArgumentTypeMismatchException
                || e instanceof MissingServletRequestParameterException ? new ImportFailure(400, "invalid_request") : e;
        var result = ResponseEntity.status(ImportHttp.status(safe)).header("Cache-Control", "no-store");
        if (ImportHttp.status(safe) == 429) {
            result.header("Retry-After", "5");
        }
        return result.body(ImportHttp.body(safe));
    }
}
