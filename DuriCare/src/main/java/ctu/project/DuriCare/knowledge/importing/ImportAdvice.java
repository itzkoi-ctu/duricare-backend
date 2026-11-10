package ctu.project.DuriCare.knowledge.importing;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import org.springframework.core.annotation.Order;

@RestControllerAdvice(assignableTypes=ImportController.class)
@Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
public class ImportAdvice {
    @ExceptionHandler(Exception.class) public ResponseEntity<Object> error(Exception e){
        Throwable safe=e instanceof org.springframework.web.method.annotation.MethodArgumentTypeMismatchException||e instanceof org.springframework.web.bind.MissingServletRequestParameterException?new ImportFailure(400,"invalid_request"):e;
        var result=ResponseEntity.status(ImportHttp.status(safe)).header("Cache-Control","no-store");if(ImportHttp.status(safe)==429)result.header("Retry-After","5");return result.body(ImportHttp.body(safe));}
}
