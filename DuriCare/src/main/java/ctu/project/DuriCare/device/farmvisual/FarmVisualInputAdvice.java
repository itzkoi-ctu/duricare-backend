package ctu.project.DuriCare.device.farmvisual;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import java.util.Map;
import java.util.List;
@RestControllerAdvice(assignableTypes=FarmVisualController.class)
@org.springframework.core.annotation.Order(org.springframework.core.Ordered.HIGHEST_PRECEDENCE)
public class FarmVisualInputAdvice {
 @ExceptionHandler(org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class)
 public ResponseEntity<Map<String,Object>> invalid(){return ResponseEntity.badRequest().header("Cache-Control","no-store").body(Map.of("error","farm_visual_error","code","FV_REQUEST_INVALID","fieldErrors",List.of()));}
}
