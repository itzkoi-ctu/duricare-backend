package ctu.project.DuriCare.owner;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestControllerAdvice(basePackageClasses=AdminOwnerController.class)
public class OwnerExceptionHandler {
    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class})
    public ResponseEntity<Map<String,String>> invalid(Exception ignored) {
        return ResponseEntity.badRequest().body(Map.of("error","validation","message","Invalid OWNER request"));
    }
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<Map<String,String>> conflict(Exception ignored) {
        return ResponseEntity.status(409).body(Map.of("error","conflict","message","Account conflicts with existing data"));
    }
}
